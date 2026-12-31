package dev.hollows.patterns.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Turns a share into JSON or a code and back. A code is "HPAT1:" and then the Base64 (with - and _, no padding) of the
 * gzipped compact JSON. The input comes from strangers: reading never throws, has limits for everything, and gives
 * plain data only.
 */
public final class ShareCodec {
    public static final int VERSION = 1;
    public static final String PREFIX = "HPAT" + VERSION + ":";
    public static final int MAX_CODE = 400_000;
    /** Of the JSON, whether it comes from a file or out of a code. */
    public static final int MAX_JSON_BYTES = 2 * 1024 * 1024;
    public static final int MAX_PATTERNS = 200;
    public static final int MAX_BLOCKS = 5000;
    public static final int MAX_IDS = 1500;
    private static final int MAX_STEP_TEXT = 8_000;
    public static final int MAX_NAME = 80;
    public static final int MAX_AREA = 200;
    public static final int MAX_PROBLEMS = 50;
    private static final int MAX_TAGS = 50;
    private static final int MAX_PROBLEM = 160;

    private static final String FORMAT = "hollows-patterns-share";
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();
    private static final Gson PRETTY = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Pattern ANY_PREFIX = Pattern.compile("HPAT(\\d{1,9}):");

    /**
     * @param bundle   empty if nothing could be read; then error says why
     * @param problems what was dropped or changed while reading, in plain words
     * @param damaged  the input is broken, as opposed to made by another version
     */
    public record Decoded(Optional<ShareBundle> bundle, String error, List<String> problems, boolean damaged) {
        private static Decoded failed(String error, boolean damaged) {
            return new Decoded(Optional.empty(), error, List.of(), damaged);
        }
    }

    /** Stops growing at a limit, so that a hostile file cannot fill the memory with complaints. */
    private static final class Problems extends ArrayList<String> {
        private int more;

        @Override
        public boolean add(String problem) {
            if (size() == MAX_PROBLEMS) {
                more++;
                return false;
            }
            return super.add(ShareText.clean(problem, MAX_PROBLEM));
        }

        private List<String> finish() {
            List<String> all = new ArrayList<>(this);
            if (more > 0) {
                all.add("... and " + more + " more problems");
            }
            return List.copyOf(all);
        }
    }

    private ShareCodec() {
    }

    // ---- writing ----

    /** Why this cannot be shared, if so. */
    public static Optional<String> refusal(ShareBundle bundle) {
        if (bundle.isEmpty()) {
            return Optional.of("Nothing to share: tick something first");
        }
        if (bundle.patterns().size() > MAX_PATTERNS) {
            return Optional.of("A share can hold " + MAX_PATTERNS + " patterns; choose fewer");
        }
        if (toJson(bundle).getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            return Optional.of("This is too large to share; choose less");
        }
        return Optional.empty();
    }

    /** Readable JSON, for a file. */
    public static String toJson(ShareBundle bundle) {
        return PRETTY.toJson(tree(bundle));
    }

    public static String toCode(ShareBundle bundle) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(bytes)) {
            zip.write(COMPACT.toJson(tree(bundle)).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("Writing to memory cannot fail", e);
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    private static JsonObject tree(ShareBundle bundle) {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("version", VERSION);
        if (!bundle.patterns().isEmpty()) {
            JsonArray patterns = new JsonArray();
            for (PatternDef pattern : bundle.patterns()) {
                JsonObject json = PatternJson.toJson(pattern);
                json.remove("enabled");
                patterns.add(json);
            }
            root.add("patterns", patterns);
            if (!bundle.targets().isEmpty()) {
                JsonArray targets = PatternJson.toJson(bundle.targets());
                targets.forEach(target -> target.getAsJsonObject().remove("enabled"));
                root.add("targets", targets);
            }
        }
        if (!bundle.blocks().isEmpty()) {
            root.add("blocks", COMPACT.toJsonTree(bundle.blocks()));
        }
        bundle.settings().ifPresent(settings -> {
            JsonObject json = COMPACT.toJsonTree(settings).getAsJsonObject();
            json.remove("enabled");
            root.add("settings", json);
        });
        return root;
    }

    // ---- reading ----

    /** @param known all block ids of this game version */
    public static Decoded readCode(String text, Set<String> known) {
        if (text.length() > MAX_CODE) {
            return Decoded.failed("Too long for a share code (limit " + MAX_CODE + " characters)", true);
        }
        // Chat programs wrap lines, and people put codes in code blocks.
        String code = text.replaceAll("[\\s`]+", "");
        Matcher prefix = ANY_PREFIX.matcher(code);
        if (!prefix.lookingAt()) {
            return Decoded.failed("That is not a share code; it must start with " + PREFIX, true);
        }
        int version = Integer.parseInt(prefix.group(1));
        if (version != VERSION) {
            return wrongVersion(Integer.toString(version));
        }
        byte[] json;
        try (GZIPInputStream zip = new GZIPInputStream(new ByteArrayInputStream(Base64.getUrlDecoder().decode(code.substring(prefix.end()))))) {
            json = zip.readNBytes(MAX_JSON_BYTES + 1);
        } catch (IOException | IllegalArgumentException e) {
            return Decoded.failed("The share code is damaged or incomplete; copy all of it again", true);
        }
        return readJson(json, known);
    }

    /** Reads a shared file: JSON, or a share code saved as text. */
    public static Decoded readFile(byte[] content, Set<String> known) {
        if (content.length <= MAX_JSON_BYTES) {
            String text = new String(content, StandardCharsets.UTF_8).strip();
            if (ANY_PREFIX.matcher(text).lookingAt()) {
                return readCode(text, known);
            }
        }
        return readJson(content, known);
    }

    private static Decoded readJson(byte[] json, Set<String> known) {
        if (json.length > MAX_JSON_BYTES) {
            return Decoded.failed("Too large (limit " + MAX_JSON_BYTES / 1024 + " KiB unpacked)", true);
        }
        try {
            JsonElement root = JsonParser.parseString(new String(json, StandardCharsets.UTF_8));
            return root.isJsonObject() ? readRoot(root.getAsJsonObject(), known) : Decoded.failed("This is not a share: no JSON object", true);
        } catch (RuntimeException | StackOverflowError e) {
            return Decoded.failed("This is damaged or not JSON", true);
        }
    }

    /** Also accepts a patterns.json or identified-blocks.json as it is: they have the same fields but no "format". */
    private static Decoded readRoot(JsonObject root, Set<String> known) {
        JsonElement format = root.get("format");
        if (format != null && !format.equals(new JsonPrimitive(FORMAT))) {
            return Decoded.failed("This is not a Hollows Patterns share", true);
        }
        JsonElement version = root.get("version");
        if (!(version instanceof JsonPrimitive primitive && primitive.isNumber())) {
            return Decoded.failed("This is not a Hollows Patterns share: it has no version number", true);
        }
        if (primitive.getAsDouble() != VERSION) {
            return wrongVersion(primitive.getAsString());
        }
        Problems problems = new Problems();
        ShareBundle bundle = new ShareBundle(readPatterns(root, known, problems), readBlocks(root, known, problems),
                root.has("settings") ? Optional.of(PatternJson.readSettings(root, problems)) : Optional.empty(), readTargets(root, problems));
        if (bundle.isEmpty()) {
            return new Decoded(Optional.empty(), "There is nothing usable in it", problems.finish(), !problems.isEmpty());
        }
        return new Decoded(Optional.of(bundle), "", problems.finish(), false);
    }

    private static Decoded wrongVersion(String version) {
        return Decoded.failed("Made with share format " + ShareText.clean(version, 12) + ", but this mod reads format " + VERSION
                + ". You both need the same version of the mod", false);
    }

    private static List<TargetDef> readTargets(JsonObject root, List<String> problems) {
        JsonArray list = limited(root, "targets", MAX_PATTERNS, "targets", problems);
        for (JsonElement element : list) {
            if (element.isJsonObject()) {
                cleanText(element.getAsJsonObject(), "name", MAX_NAME, "A target", problems);
                cleanText(element.getAsJsonObject(), "area", MAX_AREA, "A target", problems);
            }
        }
        return PatternJson.readTargets(list, problems);
    }

    private static List<PatternDef> readPatterns(JsonObject root, Set<String> known, List<String> problems) {
        List<PatternDef> patterns = new ArrayList<>();
        int number = 0;
        for (JsonElement element : limited(root, "patterns", MAX_PATTERNS, "patterns", problems)) {
            String where = "Pattern " + ++number;
            if (!element.isJsonObject()) {
                problems.add(where + ": not an object, skipped");
                continue;
            }
            JsonObject json = element.getAsJsonObject();
            // Shorten everything before the shared reader sees it, because its messages repeat the name.
            cleanText(json, "name", MAX_NAME, where, problems);
            cleanText(json, "label", MAX_NAME, where, problems);
            cleanText(json, "area", MAX_AREA, where, problems);
            cleanText(json, "target", MAX_NAME, where, problems);
            json.add("mustNot", limited(json, "mustNot", MAX_IDS, where + " \"mustNot\"", problems));
            json.add("groups", limited(json, "groups", PatternDef.MAX_GROUPS, where + " \"groups\"", problems));
            for (JsonElement group : json.getAsJsonArray("groups")) {
                if (group.isJsonObject()) {
                    group.getAsJsonObject().add("blocks", limited(group.getAsJsonObject(), "blocks", MAX_IDS, where + " \"blocks\"", problems));
                }
            }
            JsonArray steps = limited(json, "steps", PatternDef.MAX_SEQUENCE, where + " \"steps\"", problems);
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i) instanceof JsonArray ids && ids.size() > MAX_IDS) {
                    problems.add(where + " \"steps\": too many blocks, ignored");
                    steps = new JsonArray();
                }
            }
            json.add("steps", steps);
            if (json.get("column") instanceof JsonObject column) {
                cleanText(column, "note", ColumnDef.MAX_NOTE, where, problems);
                JsonArray columnSteps = limited(column, "steps", ColumnDef.MAX_STEPS, where + " \"column\"", problems);
                for (int i = 0; i < columnSteps.size(); i++) {
                    if (columnSteps.get(i) instanceof JsonPrimitive text && text.getAsString().length() > MAX_STEP_TEXT) {
                        problems.add(where + ": step " + (i + 1) + " of its column is too long, ignored");
                        columnSteps.set(i, new JsonPrimitive(""));
                    }
                }
                column.add("steps", columnSteps);
            }
            PatternJson.readPattern(json, where, problems).ifPresent(pattern -> patterns.add(withKnownBlocks(pattern, known, problems)));
        }
        return patterns;
    }

    /** A group that loses all its blocks stays, empty: without it the pattern would match more than its author meant. */
    private static PatternDef withKnownBlocks(PatternDef pattern, Set<String> known, List<String> problems) {
        List<String> unknown = pattern.allBlocks().stream().filter(id -> !known.contains(id)).toList();
        if (unknown.isEmpty()) {
            return pattern;
        }
        problems.add("\"" + pattern.name() + "\": dropped " + unknown.size() + " unknown blocks: " + BlockIds.join(unknown.stream().limit(10).toList()));
        PatternDef kept = new PatternDef(pattern.name(), pattern.label(), pattern.color(), false,
                pattern.groups().stream().map(group -> new BlockGroup(keep(group.blocks(), known), group.minCount(), group.grows())).toList(),
                pattern.gap(), keep(pattern.mustNot(), known), pattern.minBlocks(), pattern.maxBlocks(), pattern.maxExtent(),
                pattern.minY(), pattern.maxY(), pattern.area(), pattern.sequence(),
                // The constructor limits each step to what is left of its group.
                pattern.steps(), pattern.showOrder(), pattern.target()).withColumn(pattern.column().keep(known));
        if (pattern.isComplete() && !kept.isComplete()) {
            problems.add("\"" + pattern.name() + "\": a " + (kept.groups().stream().anyMatch(group -> group.blocks().isEmpty()) ? "group" : "step")
                    + " has no blocks left, so it cannot match until you edit it");
        }
        return kept;
    }

    private static List<String> keep(List<String> ids, Set<String> known) {
        return ids.stream().filter(known::contains).toList();
    }

    private static List<SharedBlock> readBlocks(JsonObject root, Set<String> known, List<String> problems) {
        Map<String, SharedBlock> blocks = new LinkedHashMap<>();
        for (JsonElement element : limited(root, "blocks", MAX_BLOCKS, "blocks", problems)) {
            if (!(element instanceof JsonObject json) || !(json.get("block") instanceof JsonPrimitive text)) {
                problems.add("Skipped a bad identified block");
                continue;
            }
            String id = BlockIds.normalize(text.getAsString()).orElse("");
            if (!known.contains(id)) {
                problems.add("Dropped the unknown identified block " + ShareText.clean(text.getAsString(), MAX_NAME));
                continue;
            }
            int count = json.get("count") instanceof JsonPrimitive number && number.isNumber() ? (int) number.getAsDouble() : 1;
            blocks.putIfAbsent(id, new SharedBlock(id, count, tags(json, "patterns", problems), tags(json, "areas", problems)));
        }
        return List.copyOf(blocks.values());
    }

    private static List<String> tags(JsonObject json, String key, List<String> problems) {
        List<String> tags = new ArrayList<>();
        for (JsonElement element : limited(json, key, MAX_TAGS, "a block's \"" + key + "\"", problems)) {
            String tag = element.isJsonPrimitive() ? ShareText.clean(element.getAsString(), MAX_NAME) : "";
            if (!tag.isEmpty() && !tags.contains(tag)) {
                tags.add(tag);
            }
        }
        return tags;
    }

    private static void cleanText(JsonObject json, String key, int max, String where, List<String> problems) {
        if (json.get(key) instanceof JsonPrimitive primitive && primitive.isString()) {
            String before = primitive.getAsString();
            String after = ShareText.clean(before, max);
            if (!after.equals(before.strip())) {
                problems.add(where + ": cleaned up the " + key);
            }
            json.addProperty(key, after.isEmpty() && key.equals("name") ? "Unnamed" : after);
        }
    }

    /** The list, cut to its limit; an empty one if it is missing or not a list. */
    private static JsonArray limited(JsonObject json, String key, int max, String what, List<String> problems) {
        JsonElement element = json.get(key);
        if (!(element instanceof JsonArray array)) {
            if (element != null) {
                problems.add(what + ": not a list, ignored");
            }
            return new JsonArray();
        }
        if (array.size() <= max) {
            return array;
        }
        problems.add(what + ": " + array.size() + " entries, kept the first " + max);
        JsonArray first = new JsonArray();
        for (int i = 0; i < max; i++) {
            first.add(array.get(i));
        }
        return first;
    }
}
