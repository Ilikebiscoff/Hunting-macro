package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An exact vertical column: what must stand at each height above its lowest block. Unlike a cluster it has fixed
 * positions, and steps where anything may stand.
 *
 * @param steps    lowest first
 * @param required how many steps, from the lowest, a match needs. Later ones are only shown if they fit
 * @param offsetX  from the lowest step to the waypoint, like offsetY and offsetZ
 * @param minX     where the column may stand, like maxX, minZ and maxZ, inclusive
 * @param note     where the column comes from, shown to the player; may be empty
 */
public record ColumnDef(List<Step> steps, int required, int offsetX, int offsetY, int offsetZ, int minX, int maxX, int minZ, int maxZ, String note) {
    public static final int MAX_STEPS = 64;
    public static final int MAX_OFFSET = 256;
    public static final int WORLD = 30_000_000;
    static final int MAX_NOTE = 80;
    public static final ColumnDef NONE = new ColumnDef(List.of(), 0, 0, 0, 0, -WORLD, WORLD, -WORLD, WORLD, "");
    /** These hardly occur outside structures, so looking for them first is quick. */
    private static final Set<String> RARE = Set.of("minecraft:glowstone", "minecraft:fire", "minecraft:light_gray_terracotta", "minecraft:polished_granite");
    private static final Pattern COMMON = Pattern.compile("stone|deepslate|dirt|air|water|granite|andesite|diorite|brick|plank|slab|stair|log|leaves");
    /** Commas inside brackets separate properties, not blocks. */
    private static final Pattern SEPARATOR = Pattern.compile("[,\\s]+(?![^\\[]*])");
    private static final Pattern SPEC = Pattern.compile("([^\\[]+)(\\[[a-z0-9_]+=[a-z0-9_]+(,[a-z0-9_]+=[a-z0-9_]+)*])?");
    private static final int MAX_BLOCKS = 256;

    /**
     * What may stand at one height.
     *
     * @param any    anything, also air or a part of the world that is not loaded
     * @param blocks otherwise one of these ids, each with the properties it must have: minecraft:jungle_slab[type=top]
     */
    public record Step(boolean any, List<String> blocks) {
        public static final Step ANY = new Step(true, List.of());

        public Step {
            blocks = any ? List.of() : blocks.stream().distinct().limit(MAX_BLOCKS).toList();
        }

        /** @param state a block id with all its properties, or an empty text outside the world */
        public boolean fits(String state) {
            return any || blocks.stream().anyMatch(block -> fits(block, state));
        }

        private static boolean fits(String block, String state) {
            if (!idOf(block).equals(idOf(state))) {
                return false;
            }
            return block.indexOf('[') < 0 || propertiesOf(state).containsAll(propertiesOf(block));
        }

        private static List<String> propertiesOf(String state) {
            int start = state.indexOf('[');
            return start < 0 ? List.of() : Arrays.asList(state.substring(start + 1, state.length() - 1).split(","));
        }

        /** As the editor shows it and the file stores it. */
        public String text() {
            return any ? "any" : BlockIds.join(blocks);
        }

        /** @param known all block ids, or empty to accept every well-formed one */
        public static Step parse(String text, Collection<String> known, List<String> problems) {
            if (text.strip().equalsIgnoreCase("any")) {
                return ANY;
            }
            List<String> blocks = new ArrayList<>();
            for (String part : SEPARATOR.split(text.strip().toLowerCase(Locale.ROOT))) {
                if (part.isEmpty()) {
                    continue;
                }
                Matcher matcher = SPEC.matcher(part);
                Optional<String> id = matcher.matches() ? BlockIds.normalize(matcher.group(1)) : Optional.empty();
                if (id.isEmpty()) {
                    problems.add("\"" + ShareText.clean(part, MAX_NOTE) + "\" is not a block. Write jungle_slab or jungle_slab[type=top]");
                } else if (!known.isEmpty() && !known.contains(id.get())) {
                    problems.addAll(BlockIds.parse(matcher.group(1), known).problems());
                } else {
                    blocks.add(id.get() + (matcher.group(2) == null ? "" : matcher.group(2)));
                }
            }
            return new Step(false, blocks);
        }
    }

    public ColumnDef {
        steps = List.copyOf(steps.subList(0, Math.min(steps.size(), MAX_STEPS)));
        required = required < 1 || required > steps.size() ? steps.size() : required;
        offsetX = Math.clamp(offsetX, -MAX_OFFSET, MAX_OFFSET);
        offsetY = Math.clamp(offsetY, -MAX_OFFSET, MAX_OFFSET);
        offsetZ = Math.clamp(offsetZ, -MAX_OFFSET, MAX_OFFSET);
        int x = Math.clamp(Math.min(minX, maxX), -WORLD, WORLD);
        maxX = Math.clamp(Math.max(minX, maxX), -WORLD, WORLD);
        minX = x;
        int z = Math.clamp(Math.min(minZ, maxZ), -WORLD, WORLD);
        maxZ = Math.clamp(Math.max(minZ, maxZ), -WORLD, WORLD);
        minZ = z;
        note = ShareText.clean(note, MAX_NOTE);
    }

    /** Without the properties. */
    static String idOf(String state) {
        int end = state.indexOf('[');
        return end < 0 ? state : state.substring(0, end);
    }

    /** False for {@link #NONE}, that is, for a pattern that looks for clusters. */
    public boolean isPresent() {
        return !steps.isEmpty();
    }

    /** False while a step is empty, or if no step says anything: it could never match, or would match everywhere. */
    public boolean isComplete() {
        return steps.stream().allMatch(step -> step.any || !step.blocks.isEmpty()) && steps.subList(0, required).stream().anyMatch(step -> !step.any);
    }

    public boolean sameRules(ColumnDef other) {
        return withNote("").equals(other.withNote(""));
    }

    public ColumnDef withNote(String text) {
        return new ColumnDef(steps, required, offsetX, offsetY, offsetZ, minX, maxX, minZ, maxZ, text);
    }

    /** Only the blocks that this game version has. A step that loses all of them stays, empty, and keeps the column from matching. */
    ColumnDef keep(Collection<String> known) {
        return new ColumnDef(steps.stream().map(step -> new Step(step.any, step.blocks.stream().filter(block -> known.contains(idOf(block))).toList())).toList(),
                required, offsetX, offsetY, offsetZ, minX, maxX, minZ, maxZ, note);
    }

    /** Every block id in it. */
    List<String> ids() {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        steps.forEach(step -> step.blocks.forEach(block -> ids.add(idOf(block))));
        return List.copyOf(ids);
    }

    boolean allows(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    /** The required step whose blocks are rarest: the search looks for this one, and only then at the rest of the column. */
    public int anchor() {
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < required; i++) {
            Step step = steps.get(i);
            int score = step.any ? Integer.MAX_VALUE : step.blocks.stream().mapToInt(ColumnDef::commonness).sum();
            if (score < bestScore) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    private static int commonness(String block) {
        String id = idOf(block);
        return RARE.contains(id) ? 1 : COMMON.matcher(id).find() ? 100 : 10;
    }

    /** One line for each step or run of equal steps: "Steps 5-24: any". */
    public List<String> describe() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < steps.size();) {
            int first = i;
            boolean optional = first >= required;
            while (i < steps.size() && steps.get(i).equals(steps.get(first)) && i >= required == optional) {
                i++;
            }
            lines.add((i == first + 1 ? "Step " + i : "Steps " + (first + 1) + "-" + i) + (optional ? " (optional)" : "") + ": " + steps.get(first).text());
        }
        return lines;
    }
}
