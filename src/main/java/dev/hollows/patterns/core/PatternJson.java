package dev.hollows.patterns.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Reads and writes patterns.json. Reading never throws: bad parts are skipped or replaced, and reported. */
public final class PatternJson {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final int VERSION = 1;

    /**
     * @param problems   what was wrong with the file, in plain words; empty if everything was read as written
     * @param hasTargets false if the file is from before there were targets
     */
    public record Loaded(Settings settings, List<TargetDef> targets, List<PatternDef> patterns, List<String> problems, boolean hasTargets) {
        private static Loaded starters(Settings settings, List<String> problems) {
            return new Loaded(settings, StarterPatterns.targets(), StarterPatterns.all(), List.copyOf(problems), true);
        }
    }

    private PatternJson() {
    }

    public static Loaded read(String text) {
        List<String> problems = new ArrayList<>();
        JsonElement root;
        try {
            root = JsonParser.parseString(text);
        } catch (JsonParseException | StackOverflowError e) {
            root = null;
        }
        if (root == null || !root.isJsonObject()) {
            return Loaded.starters(Settings.DEFAULT, List.of("The file is not a JSON object; using the starter patterns"));
        }
        JsonObject file = root.getAsJsonObject();
        if (integer(file, "version", VERSION, problems, "file") > VERSION) {
            problems.add("file: written by a newer version; unknown fields are ignored");
        }
        Settings settings = readSettings(file, problems);
        JsonElement list = file.get("patterns");
        if (list == null || !list.isJsonArray()) {
            problems.add("\"patterns\" is missing or not a list; using the starter patterns");
            return Loaded.starters(settings, problems);
        }
        List<TargetDef> targets = readTargets(array(file, "targets", problems, "file"), problems);
        List<PatternDef> patterns = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int index = 0;
        for (JsonElement element : list.getAsJsonArray()) {
            index++;
            if (!element.isJsonObject()) {
                problems.add("pattern " + index + ": not an object, skipped");
                continue;
            }
            readPattern(element.getAsJsonObject(), "pattern " + index, problems).ifPresent(pattern -> {
                if (names.add(pattern.fullName().toLowerCase(Locale.ROOT))) {
                    patterns.add(pattern);
                } else {
                    problems.add("\"" + pattern.fullName() + "\": duplicate name, skipped");
                }
            });
        }
        List<TargetDef> all = TargetDef.complete(targets, patterns);
        return new Loaded(settings, all, patterns.stream().map(pattern -> TargetDef.dress(pattern, all)).toList(), List.copyOf(problems),
                file.has("targets"));
    }

    static List<TargetDef> readTargets(JsonArray list, List<String> problems) {
        List<TargetDef> targets = new ArrayList<>();
        for (JsonElement element : list) {
            if (!element.isJsonObject()) {
                problems.add("a target is not an object, skipped");
                continue;
            }
            JsonObject json = element.getAsJsonObject();
            String name = string(json, "name", "", problems, "target").strip();
            if (name.isEmpty() || targets.stream().anyMatch(target -> target.name().equalsIgnoreCase(name))) {
                problems.add("a target has no name or a repeated one, skipped");
                continue;
            }
            String at = "target \"" + name + "\"";
            targets.add(new TargetDef(name, color(json, 0xFFAA00, problems, at), bool(json, "enabled", true, problems, at),
                    string(json, "area", "", problems, at)));
        }
        return targets;
    }

    private static int color(JsonObject json, int fallback, List<String> problems, String where) {
        String color = string(json, "color", formatColor(fallback), problems, where);
        return parseColor(color).orElseGet(() -> {
            problems.add(where + ": bad color \"" + color + "\"");
            return fallback;
        });
    }

    static Settings readSettings(JsonObject file, List<String> problems) {
        JsonElement element = file.get("settings");
        if (element == null) {
            return Settings.DEFAULT;
        }
        if (!element.isJsonObject()) {
            problems.add("\"settings\" is not an object; using defaults");
            return Settings.DEFAULT;
        }
        JsonObject json = element.getAsJsonObject();
        Settings d = Settings.DEFAULT;
        return new Settings(bool(json, "enabled", d.enabled(), problems, "settings"),
                bool(json, "throughWalls", d.throughWalls(), problems, "settings"),
                integer(json, "distance", d.distance(), problems, "settings"),
                integer(json, "maxPerPattern", d.maxPerPattern(), problems, "settings"),
                integer(json, "rescanSeconds", d.rescanSeconds(), problems, "settings"),
                integer(json, "roles", d.roles(), problems, "settings"),
                bool(json, "showOrder", d.showOrder(), problems, "settings"),
                integer(json, "orderDistance", d.orderDistance(), problems, "settings"),
                integer(json, "maxOrderBlocks", d.maxOrderBlocks(), problems, "settings"));
    }

    static Optional<PatternDef> readPattern(JsonObject json, String where, List<String> problems) {
        String name = string(json, "name", "", problems, where).strip();
        if (name.isEmpty()) {
            problems.add(where + ": has no name, skipped");
            return Optional.empty();
        }
        String at = "\"" + name + "\"";
        List<BlockGroup> groups = new ArrayList<>();
        for (JsonElement element : array(json, "groups", problems, at)) {
            if (!element.isJsonObject()) {
                problems.add(at + ": a group is not an object, skipped");
                continue;
            }
            JsonObject group = element.getAsJsonObject();
            groups.add(new BlockGroup(ids(group, "blocks", problems, at), integer(group, "minCount", 1, problems, at),
                    bool(group, "grows", true, problems, at)));
        }
        ColumnDef column = json.has("column") ? readColumn(json.get("column"), problems, at) : ColumnDef.NONE;
        if (groups.isEmpty() && !column.isPresent()) {
            problems.add(at + ": has no groups, skipped");
            return Optional.empty();
        }
        PatternDef d = PatternDef.blank(name);
        PatternDef pattern = new PatternDef(name, string(json, "label", name, problems, at), color(json, d.color(), problems, at),
                bool(json, "enabled", false, problems, at), groups, integer(json, "gap", d.gap(), problems, at),
                ids(json, "mustNot", problems, at), integer(json, "minBlocks", d.minBlocks(), problems, at),
                integer(json, "maxBlocks", d.maxBlocks(), problems, at), integer(json, "maxExtent", d.maxExtent(), problems, at),
                integer(json, "minY", d.minY(), problems, at), integer(json, "maxY", d.maxY(), problems, at),
                string(json, "area", "", problems, at), sequence(json, groups.size(), problems, at),
                steps(json, problems, at), bool(json, "showOrder", true, problems, at), string(json, "target", "", problems, at)).withColumn(column);
        // An empty structure of a target is one that the player has not recorded yet.
        if (!pattern.isComplete() && pattern.target().isEmpty()) {
            problems.add(at + ": a group or a step of its order has no usable blocks, so it cannot match");
        }
        return Optional.of(pattern);
    }

    private static ColumnDef readColumn(JsonElement element, List<String> problems, String where) {
        if (!element.isJsonObject()) {
            problems.add(where + ": \"column\" is not an object");
            return ColumnDef.NONE;
        }
        JsonObject json = element.getAsJsonObject();
        List<ColumnDef.Step> steps = new ArrayList<>();
        for (JsonElement step : array(json, "steps", problems, where)) {
            if (steps.size() == ColumnDef.MAX_STEPS) {
                problems.add(where + ": a column can have at most " + ColumnDef.MAX_STEPS + " steps; the others are ignored");
                break;
            }
            // What cannot be read becomes an empty step, which keeps the column from matching more than was meant.
            steps.add(ColumnDef.Step.parse(step instanceof JsonPrimitive text && text.isString() ? text.getAsString() : "", List.of(), problems));
        }
        ColumnDef d = ColumnDef.NONE;
        return new ColumnDef(steps, integer(json, "required", steps.size(), problems, where), integer(json, "offsetX", 0, problems, where),
                integer(json, "offsetY", 0, problems, where), integer(json, "offsetZ", 0, problems, where), integer(json, "minX", d.minX(), problems, where),
                integer(json, "maxX", d.maxX(), problems, where), integer(json, "minZ", d.minZ(), problems, where),
                integer(json, "maxZ", d.maxZ(), problems, where), string(json, "note", "", problems, where));
    }

    public static String write(Settings settings, List<TargetDef> targets, List<PatternDef> patterns) {
        JsonObject file = new JsonObject();
        file.addProperty("version", VERSION);
        file.add("settings", GSON.toJsonTree(settings));
        file.add("targets", toJson(targets));
        JsonArray list = new JsonArray();
        for (PatternDef pattern : patterns) {
            list.add(toJson(pattern));
        }
        file.add("patterns", list);
        return GSON.toJson(file);
    }

    static JsonArray toJson(List<TargetDef> targets) {
        JsonArray list = new JsonArray();
        for (TargetDef target : targets) {
            JsonObject json = GSON.toJsonTree(target).getAsJsonObject();
            json.addProperty("color", formatColor(target.color()));
            list.add(json);
        }
        return list;
    }

    static JsonObject toJson(PatternDef pattern) {
        JsonObject json = GSON.toJsonTree(pattern).getAsJsonObject();
        json.addProperty("color", formatColor(pattern.color()));
        json.remove("column");
        if (pattern.isColumn()) {
            JsonObject column = GSON.toJsonTree(pattern.column()).getAsJsonObject();
            JsonArray steps = new JsonArray();
            pattern.column().steps().forEach(step -> steps.add(step.text()));
            column.add("steps", steps);
            json.add("column", column);
        }
        return json;
    }

    public static String formatColor(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    /** Accepts RRGGBB with or without a leading #. */
    public static Optional<Integer> parseColor(String text) {
        String hex = text.strip().replaceFirst("^#", "");
        return hex.matches("[0-9a-fA-F]{6}") ? Optional.of(Integer.parseInt(hex, 16)) : Optional.empty();
    }

    private static List<String> ids(JsonObject json, String key, List<String> problems, String where) {
        return ids(array(json, key, problems, where), problems, where);
    }

    private static List<String> ids(JsonArray array, List<String> problems, String where) {
        Set<String> ids = new LinkedHashSet<>();
        for (JsonElement element : array) {
            Optional<String> id = element.isJsonPrimitive() ? BlockIds.normalize(element.getAsString()) : Optional.empty();
            if (id.isEmpty()) {
                problems.add(where + ": bad block id " + element + ", skipped");
            } else {
                ids.add(id.get());
            }
        }
        return List.copyOf(ids);
    }

    private static List<Integer> sequence(JsonObject json, int groupCount, List<String> problems, String where) {
        List<Integer> sequence = new ArrayList<>();
        for (JsonElement element : array(json, "sequence", problems, where)) {
            int number = element instanceof JsonPrimitive primitive && primitive.isNumber() ? (int) primitive.getAsDouble() : 0;
            if (number < 1 || number > Math.min(groupCount, PatternDef.MAX_GROUPS) || sequence.size() == PatternDef.MAX_SEQUENCE) {
                problems.add(where + ": bad \"sequence\", ignored");
                return List.of();
            }
            sequence.add(number);
        }
        return sequence;
    }

    /** Which blocks fit each entry of the sequence. PatternDef drops the list if its length is not the sequence's. */
    private static List<List<String>> steps(JsonObject json, List<String> problems, String where) {
        List<List<String>> steps = new ArrayList<>();
        for (JsonElement element : array(json, "steps", problems, where)) {
            if (!element.isJsonArray() || steps.size() == PatternDef.MAX_SEQUENCE) {
                problems.add(where + ": bad \"steps\", ignored");
                return List.of();
            }
            steps.add(ids(element.getAsJsonArray(), problems, where));
        }
        return steps;
    }

    private static JsonArray array(JsonObject json, String key, List<String> problems, String where) {
        JsonElement element = json.get(key);
        if (element != null && !element.isJsonArray()) {
            problems.add(where + ": \"" + key + "\" is not a list");
        }
        return element != null && element.isJsonArray() ? element.getAsJsonArray() : new JsonArray();
    }

    private static String string(JsonObject json, String key, String fallback, List<String> problems, String where) {
        JsonElement element = json.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isString()) {
            return primitive.getAsString();
        }
        return fallback(element, key, fallback, problems, where);
    }

    private static int integer(JsonObject json, String key, int fallback, List<String> problems, String where) {
        JsonElement element = json.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isNumber()) {
            double value = primitive.getAsDouble();
            if (Double.isFinite(value)) {
                return (int) value;
            }
        }
        return fallback(element, key, fallback, problems, where);
    }

    private static boolean bool(JsonObject json, String key, boolean fallback, List<String> problems, String where) {
        JsonElement element = json.get(key);
        if (element instanceof JsonPrimitive primitive && primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        return fallback(element, key, fallback, problems, where);
    }

    private static <T> T fallback(JsonElement element, String key, T fallback, List<String> problems, String where) {
        if (element != null) {
            problems.add(where + ": bad \"" + key + "\", using " + fallback);
        }
        return fallback;
    }
}
