package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;

/** The editor's fields as typed. Turns them into a pattern, or into a list of what is wrong with them. */
public final class PatternForm {
    /** One block group as typed. */
    public static final class GroupForm {
        public String blocks;
        public String minCount;
        public boolean grows;

        private GroupForm(BlockGroup group) {
            blocks = BlockIds.join(group.blocks());
            minCount = Integer.toString(group.minCount());
            grows = group.grows();
        }

        /** Adds an id at the end unless it is already listed. */
        private void append(String id) {
            for (String part : blocks.split("[,\\s]+")) {
                if (BlockIds.normalize(part).filter(id::equals).isPresent()) {
                    return;
                }
            }
            String text = blocks.strip().replaceFirst(",$", "");
            blocks = text.isEmpty() ? BlockIds.shorten(id) : text + ", " + BlockIds.shorten(id);
        }
    }

    /** @param pattern empty if there are problems */
    public record Checked(Optional<PatternDef> pattern, List<String> problems) {
    }

    public String name;
    public String label;
    public String color;
    public String area;
    public String gap;
    public String minBlocks;
    public String maxBlocks;
    public String maxExtent;
    public String minY;
    public String maxY;
    public String mustNot;
    public String sequence;
    public boolean enabled;
    public final List<GroupForm> groups = new ArrayList<>();
    /** The column's fields as typed, or null for a pattern that looks for clusters. */
    public ColumnForm column;

    /** A column as typed. */
    public static final class ColumnForm {
        /** Lowest first, as in {@link ColumnDef.Step#text}. */
        public final List<String> steps = new ArrayList<>();
        public String required;
        public String offset;
        public String minX;
        public String maxX;
        public String minZ;
        public String maxZ;
        private final ColumnDef start;

        private ColumnForm(ColumnDef column) {
            start = column;
            column.steps().forEach(step -> steps.add(step.text()));
            required = Integer.toString(column.required());
            offset = column.offsetX() + " " + column.offsetY() + " " + column.offsetZ();
            minX = Integer.toString(column.minX());
            maxX = Integer.toString(column.maxX());
            minZ = Integer.toString(column.minZ());
            maxZ = Integer.toString(column.maxZ());
        }

        private ColumnDef check(Collection<String> known, List<String> problems) {
            List<ColumnDef.Step> parsed = new ArrayList<>();
            for (int i = 0; i < steps.size(); i++) {
                String where = "Step " + (i + 1);
                List<String> bad = new ArrayList<>();
                ColumnDef.Step step = ColumnDef.Step.parse(steps.get(i), known, bad);
                bad.forEach(problem -> problems.add(where + ": " + problem));
                if (bad.isEmpty() && !step.any() && step.blocks().isEmpty()) {
                    problems.add(where + " has no blocks. Write \"any\" if anything may stand there");
                }
                parsed.add(step);
            }
            int needed = number("Required steps", required, 1, steps.size(), problems);
            if (parsed.subList(0, needed).stream().allMatch(ColumnDef.Step::any)) {
                problems.add("At least one required step must name a block");
            }
            String[] parts = offset.strip().split("[,\\s]+");
            List<Integer> xyz = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                xyz.add(number("Waypoint: three numbers x y z; each", parts.length == 3 ? parts[i] : "", -ColumnDef.MAX_OFFSET, ColumnDef.MAX_OFFSET, problems));
            }
            ColumnDef checked = new ColumnDef(parsed, needed, xyz.get(0), xyz.get(1), xyz.get(2), world("X from", minX, problems),
                    world("X to", maxX, problems), world("Z from", minZ, problems), world("Z to", maxZ, problems), "");
            // Once the player has changed it, it is no longer what the note says.
            return checked.sameRules(start) ? start : checked;
        }

        private static int world(String field, String text, List<String> problems) {
            return number(field, text, -ColumnDef.WORLD, ColumnDef.WORLD, problems);
        }
    }

    /** @param wholeGroup every block of the group, also those added to it later; otherwise only these ids */
    private record Step(boolean wholeGroup, List<String> ids) {
    }

    /** The recorded blocks of the order, as long as {@link #sequence} still says {@link #stepsFor}. */
    private List<Step> steps;
    private List<Integer> stepsFor;
    public boolean showOrder;
    /** Name of the target, or empty. With one, label, colour and area are the target's. */
    public String target;
    /** Ids that a button put in; they are already in the block library, or came from it. */
    private final Set<String> inserted = new HashSet<>();

    public PatternForm(PatternDef pattern) {
        name = pattern.name();
        label = pattern.label();
        color = PatternJson.formatColor(pattern.color());
        area = pattern.area();
        gap = Integer.toString(pattern.gap());
        minBlocks = Integer.toString(pattern.minBlocks());
        maxBlocks = Integer.toString(pattern.maxBlocks());
        maxExtent = Integer.toString(pattern.maxExtent());
        minY = Integer.toString(pattern.minY());
        maxY = Integer.toString(pattern.maxY());
        mustNot = BlockIds.join(pattern.mustNot());
        sequence = String.join(", ", pattern.sequence().stream().map(String::valueOf).toList());
        enabled = pattern.enabled();
        showOrder = pattern.showOrder();
        target = pattern.target();
        pattern.groups().forEach(group -> groups.add(new GroupForm(group)));
        column = pattern.isColumn() ? new ColumnForm(pattern.column()) : null;
        stepsFor = pattern.sequence();
        steps = IntStream.range(0, pattern.steps().size()).mapToObj(i -> new Step(
                Set.copyOf(pattern.steps().get(i)).equals(Set.copyOf(pattern.groups().get(stepsFor.get(i) - 1).blocks())), pattern.steps().get(i))).toList();
    }

    /** @return false if the limit is reached */
    public boolean addGroup() {
        return groups.size() < PatternDef.MAX_GROUPS && groups.add(new GroupForm(new BlockGroup(List.of(), 1, true)));
    }

    /** How many groups there are, or steps of a column. */
    public int parts() {
        return column == null ? groups.size() : column.steps.size();
    }

    /** @param part number of the group or step, counted from 0 */
    public void insert(int part, Collection<String> ids) {
        if (column != null) {
            for (String id : ids) {
                String old = column.steps.get(part).strip();
                column.steps.set(part, old.isEmpty() || old.equalsIgnoreCase("any") ? BlockIds.shorten(id) : old + ", " + BlockIds.shorten(id));
            }
            return;
        }
        ids.forEach(groups.get(part)::append);
        inserted.addAll(ids);
    }

    public String fullName() {
        return PatternDef.fullName(target, name);
    }

    /**
     * Makes a recording the order of this pattern. Equal steps share a group of their own. The groups of the order before,
     * and empty ones, make way; the others stay as they are. An UNCALIBRATED guess is replaced as a whole and loses that mark.
     *
     * @return false, and nothing changes, if there is no room for a group
     */
    public boolean applyOrder(List<OrderRecorder.Step> recorded) {
        if (column != null) {
            if (applyColumn(recorded)) {
                return true;
            }
            column = null;
        }
        Set<Integer> before = new HashSet<>();
        for (String part : sequence.split("[,\\s]+")) {
            before.add(numberOr(part, 0));
        }
        String calibrated = name.replaceFirst("(?i)\\s*\\((guess, )?uncalibrated\\)", "").strip();
        boolean guess = !calibrated.equals(name.strip());
        List<GroupForm> others = IntStream.range(0, groups.size())
                .filter(g -> !guess && !before.contains(g + 1) && !groups.get(g).blocks.isBlank()).mapToObj(groups::get).toList();
        if (others.size() == PatternDef.MAX_GROUPS) {
            return false;
        }
        name = calibrated;
        groups.clear();
        groups.addAll(others);
        Map<Set<String>, Integer> numbers = new HashMap<>();
        Map<Integer, Integer> counts = new HashMap<>();
        List<Integer> order = new ArrayList<>();
        for (OrderRecorder.Step step : recorded) {
            int number = numbers.computeIfAbsent(Set.copyOf(step.blocks()), ids -> {
                if (groups.size() < PatternDef.MAX_GROUPS) {
                    groups.add(new GroupForm(new BlockGroup(List.of(), 1, true)));
                }
                // Without room the last group takes the rest; the steps still tell its blocks apart.
                step.blocks().forEach(groups.getLast()::append);
                return groups.size();
            });
            order.add(number);
            groups.get(number - 1).minCount = Integer.toString(counts.merge(number, 1, Integer::sum));
            inserted.addAll(step.blocks());
        }
        sequence = String.join(", ", order.stream().map(String::valueOf).toList());
        stepsFor = List.copyOf(order);
        steps = IntStream.range(0, recorded.size()).mapToObj(i -> {
            List<String> ids = recorded.get(i).blocks();
            int listed = groups.get(order.get(i) - 1).blocks.split(",").length;
            return new Step(ids.size() == listed, ids);
        }).toList();

        List<Spot> spots = recorded.stream().map(OrderRecorder.Step::spot).toList();
        int apart = IntStream.range(1, spots.size()).map(i -> spots.get(i).steps(spots.get(i - 1)) - 1).max().orElse(0);
        gap = Integer.toString(Math.min(PatternDef.MAX_GAP, others.isEmpty() ? apart : Math.max(apart, numberOr(gap, 0))));
        if (others.isEmpty()) {
            minBlocks = Integer.toString(recorded.size());
        }
        Box box = new Box(spots.stream().mapToInt(Spot::x).min().orElse(0), spots.stream().mapToInt(Spot::y).min().orElse(0),
                spots.stream().mapToInt(Spot::z).min().orElse(0), spots.stream().mapToInt(Spot::x).max().orElse(0),
                spots.stream().mapToInt(Spot::y).max().orElse(0), spots.stream().mapToInt(Spot::z).max().orElse(0));
        minY = Integer.toString(Math.min(box.minY(), numberOr(minY, box.minY())));
        maxY = Integer.toString(Math.max(box.maxY(), numberOr(maxY, box.maxY())));
        maxExtent = Integer.toString(Math.clamp(numberOr(maxExtent, 1), Math.min(box.longestSide(), PatternDef.MAX_EXTENT), PatternDef.MAX_EXTENT));
        return true;
    }

    /**
     * Replaces the column with a recorded one: blocks straight above each other, from either end. Heights that were left out
     * become "any". The waypoint moves to the lowest block, because the old distance belongs to the old column.
     */
    private boolean applyColumn(List<OrderRecorder.Step> recorded) {
        List<OrderRecorder.Step> upward = new ArrayList<>(recorded);
        if (upward.getFirst().spot().y() > upward.getLast().spot().y()) {
            Collections.reverse(upward);
        }
        Spot base = upward.getFirst().spot();
        List<String> steps = new ArrayList<>();
        for (OrderRecorder.Step step : upward) {
            Spot spot = step.spot();
            int height = spot.y() - base.y();
            if (spot.x() != base.x() || spot.z() != base.z() || height < steps.size() || height >= ColumnDef.MAX_STEPS) {
                return false;
            }
            while (steps.size() < height) {
                steps.add("any");
            }
            steps.add(BlockIds.join(step.blocks()));
        }
        column.steps.clear();
        column.steps.addAll(steps);
        column.required = Integer.toString(steps.size());
        column.offset = "0 0 0";
        column.minX = Integer.toString(Math.min(base.x(), numberOr(column.minX, base.x())));
        column.maxX = Integer.toString(Math.max(base.x(), numberOr(column.maxX, base.x())));
        column.minZ = Integer.toString(Math.min(base.z(), numberOr(column.minZ, base.z())));
        column.maxZ = Integer.toString(Math.max(base.z(), numberOr(column.maxZ, base.z())));
        minY = Integer.toString(Math.min(base.y(), numberOr(minY, base.y())));
        maxY = Integer.toString(Math.max(base.y() + steps.size() - 1, numberOr(maxY, base.y())));
        return true;
    }

    private static int numberOr(String text, int fallback) {
        try {
            return Integer.parseInt(text.strip());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** The block ids in the pattern's groups that the player typed, as opposed to those from before or from a button. */
    public List<String> typedIds(PatternDef before, PatternDef after) {
        Set<String> typed = new LinkedHashSet<>();
        after.groups().forEach(group -> typed.addAll(group.blocks()));
        before.groups().forEach(group -> group.blocks().forEach(typed::remove));
        typed.removeAll(inserted);
        return List.copyOf(typed);
    }

    /**
     * @param known      all block ids of the registry
     * @param otherNames full names of the other patterns, which this one must not repeat
     */
    public Checked check(Collection<String> known, Collection<String> otherNames) {
        List<String> problems = new ArrayList<>();
        if (name.isBlank()) {
            problems.add("The pattern needs a name");
        } else if (otherNames.stream().anyMatch(fullName()::equalsIgnoreCase)) {
            problems.add("Another pattern already has this name");
        }
        int rgb = PatternJson.parseColor(color).orElseGet(() -> {
            problems.add("Colour must look like #55FF55");
            return 0;
        });
        int gapValue = number("Gap", gap, 0, PatternDef.MAX_GAP, problems);
        int min = number("Min size", minBlocks, 1, BlockGroup.MAX_COUNT, problems);
        int max = number("Max size", maxBlocks, 0, BlockGroup.MAX_COUNT, problems);
        if (max > 0 && max < min) {
            problems.add("Max size is below min size (0 = no limit)");
        }
        int extent = number("Max length", maxExtent, 1, PatternDef.MAX_EXTENT, problems);
        int low = number("Y from", minY, -PatternDef.Y_LIMIT, PatternDef.Y_LIMIT, problems);
        int high = number("Y to", maxY, -PatternDef.Y_LIMIT, PatternDef.Y_LIMIT, problems);
        if (low > high) {
            problems.add("Y from is above Y to");
        }
        List<BlockGroup> parsed = new ArrayList<>();
        for (int g = 0; g < groups.size(); g++) {
            GroupForm group = groups.get(g);
            String where = "Group " + (g + 1);
            BlockIds.Parsed ids = BlockIds.parse(group.blocks, known);
            ids.problems().forEach(problem -> problems.add(where + ": " + problem));
            if (ids.ids().isEmpty() && ids.problems().isEmpty()) {
                problems.add(where + " has no blocks");
            }
            parsed.add(new BlockGroup(ids.ids(), number(where + " min count", group.minCount, 1, BlockGroup.MAX_COUNT, problems), group.grows));
        }
        ColumnDef columnDef = column == null ? ColumnDef.NONE : column.check(known, problems);
        if (column == null && groups.isEmpty()) {
            problems.add("The pattern needs a group");
        } else if (column == null && groups.stream().noneMatch(group -> group.grows)) {
            problems.add("At least one group must be set to Grows");
        }
        BlockIds.Parsed forbidden = BlockIds.parse(mustNot, known);
        forbidden.problems().forEach(problem -> problems.add("Must not: " + problem));
        List<Integer> order = parseSequence(problems);
        List<List<String>> stepIds = order.equals(stepsFor) ? stepIds(parsed, problems) : List.of();
        if (!problems.isEmpty()) {
            return new Checked(Optional.empty(), List.copyOf(problems));
        }
        return new Checked(Optional.of(new PatternDef(name, label, rgb, enabled, parsed, gapValue, forbidden.ids(), min, max,
                extent, low, high, area, order, stepIds, showOrder, target, columnDef)), List.of());
    }

    private List<List<String>> stepIds(List<BlockGroup> parsed, List<String> problems) {
        List<List<String>> result = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            int number = stepsFor.get(i);
            if (number > parsed.size()) {
                // Reported by parseSequence.
                return List.of();
            }
            List<String> group = parsed.get(number - 1).blocks();
            List<String> ids = steps.get(i).wholeGroup ? group : steps.get(i).ids.stream().filter(group::contains).toList();
            if (ids.isEmpty() && !group.isEmpty()) {
                problems.add("Order step " + (i + 1) + ": its blocks are no longer in group " + number + ". Record the order again or change Order");
            }
            result.add(ids);
        }
        return result;
    }

    private List<Integer> parseSequence(List<String> problems) {
        List<Integer> order = new ArrayList<>();
        for (String part : sequence.split("[,\\s]+")) {
            if (!part.isEmpty()) {
                order.add(number("Order: each entry", part, 1, groups.size(), problems));
            }
        }
        if (order.size() > PatternDef.MAX_SEQUENCE) {
            problems.add("Order can have at most " + PatternDef.MAX_SEQUENCE + " entries");
        }
        if (order.stream().anyMatch(number -> number <= groups.size() && !groups.get(number - 1).grows)) {
            problems.add("Groups named in Order must be set to Grows");
        }
        return order;
    }

    private static int number(String field, String text, int min, int max, List<String> problems) {
        try {
            int value = Integer.parseInt(text.strip());
            if (value >= min && value <= max) {
                return value;
            }
        } catch (NumberFormatException e) {
            // Reported below.
        }
        problems.add(field + " must be a number from " + min + " to " + max);
        return min;
    }
}
