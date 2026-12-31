package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A named block pattern. The constructor clamps every number, so an instance is always safe to scan with.
 *
 * @param gap       how many blocks may lie between two blocks that still count as touching; 0 = face to face
 * @param maxBlocks 0 = no upper limit
 * @param maxExtent longest allowed side of the cluster's bounding box
 * @param sequence  group numbers, starting at 1: the cluster must contain a run of different blocks from these groups, each
 *                  touching the next. Only blocks on such runs count. Empty = no order needed
 * @param steps     narrows the sequence: one list of block ids for each of its entries, taken from that entry's group. Empty =
 *                  any block of the group will do. Kept only if it is as long as the sequence
 * @param showOrder whether to number the blocks that satisfy the sequence
 * @param target    name of the {@link TargetDef} that this is a structure of; empty = none
 * @param column    if present, the pattern looks for this column instead of for clusters, and of the other rules only the heights
 *                  and the area matter
 * @param area      comma-separated texts, one of which the scoreboard area must contain; blank = anywhere
 */
public record PatternDef(String name, String label, int color, boolean enabled, List<BlockGroup> groups, int gap,
                         List<String> mustNot, int minBlocks, int maxBlocks, int maxExtent, int minY, int maxY,
                         String area, List<Integer> sequence, List<List<String>> steps, boolean showOrder, String target,
                         ColumnDef column) {
    public static final int MAX_GROUPS = 16;
    public static final int MAX_GAP = 3;
    public static final int MAX_EXTENT = 256;
    public static final int Y_LIMIT = 2047;
    public static final int MAX_SEQUENCE = 32;

    public PatternDef {
        name = name.strip();
        target = target.strip();
        label = label.isBlank() ? fullName(target, name) : label.strip();
        color &= 0xFFFFFF;
        int groupCount = Math.min(groups.size(), MAX_GROUPS);
        sequence = sequence.size() <= MAX_SEQUENCE && sequence.stream().allMatch(number -> number >= 1 && number <= groupCount)
                ? List.copyOf(sequence) : List.of();
        groups = withGrowing(groups.subList(0, groupCount), sequence);
        steps = steps.size() == sequence.size() ? withinGroups(steps, sequence, groups) : List.of();
        gap = Math.clamp(gap, 0, MAX_GAP);
        mustNot = List.copyOf(new LinkedHashSet<>(mustNot));
        minBlocks = Math.clamp(minBlocks, 1, BlockGroup.MAX_COUNT);
        maxBlocks = Math.clamp(maxBlocks, 0, BlockGroup.MAX_COUNT);
        maxExtent = Math.clamp(maxExtent, 1, MAX_EXTENT);
        int low = Math.clamp(Math.min(minY, maxY), -Y_LIMIT, Y_LIMIT);
        maxY = Math.clamp(Math.max(minY, maxY), -Y_LIMIT, Y_LIMIT);
        minY = low;
        area = area.strip();
    }

    /** A pattern that looks for clusters. */
    public PatternDef(String name, String label, int color, boolean enabled, List<BlockGroup> groups, int gap, List<String> mustNot,
                      int minBlocks, int maxBlocks, int maxExtent, int minY, int maxY, String area, List<Integer> sequence,
                      List<List<String>> steps, boolean showOrder, String target) {
        this(name, label, color, enabled, groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY, maxY, area, sequence, steps, showOrder, target,
                ColumnDef.NONE);
    }

    /** A pattern without a target whose sequence, if any, takes every block of its groups. */
    public PatternDef(String name, String label, int color, boolean enabled, List<BlockGroup> groups, int gap, List<String> mustNot,
                      int minBlocks, int maxBlocks, int maxExtent, int minY, int maxY, String area, List<Integer> sequence) {
        this(name, label, color, enabled, groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY, maxY, area, sequence, List.of(), true, "");
    }

    /** A pattern without a sequence. */
    public PatternDef(String name, String label, int color, boolean enabled, List<BlockGroup> groups, int gap, List<String> mustNot,
                      int minBlocks, int maxBlocks, int maxExtent, int minY, int maxY, String area) {
        this(name, label, color, enabled, groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY, maxY, area, List.of());
    }

    /** A starting point for the Add button. */
    public static PatternDef blank(String name) {
        return new PatternDef(name, name, 0xFFAA00, false, List.of(new BlockGroup(List.of(), 10, true)), 1, List.of(),
                20, 0, 48, 31, 188, "");
    }

    /** A cluster has to start somewhere, so at least one group must grow; and so must every group of the sequence. */
    private static List<BlockGroup> withGrowing(List<BlockGroup> groups, List<Integer> sequence) {
        List<BlockGroup> copy = new ArrayList<>(groups);
        for (int i = 0; i < copy.size(); i++) {
            if (sequence.contains(i + 1) || i == 0 && groups.stream().noneMatch(BlockGroup::grows)) {
                copy.set(i, new BlockGroup(copy.get(i).blocks(), copy.get(i).minCount(), true));
            }
        }
        return List.copyOf(copy);
    }

    /** A step that loses all its blocks stays, empty, so that the pattern does not match more than was meant. */
    private static List<List<String>> withinGroups(List<List<String>> steps, List<Integer> sequence, List<BlockGroup> groups) {
        List<List<String>> result = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            Set<String> group = new HashSet<>(groups.get(sequence.get(i) - 1).blocks());
            result.add(steps.get(i).stream().distinct().filter(group::contains).toList());
        }
        return List.copyOf(result);
    }

    /** The block ids that may stand at a place in the sequence, counted from 0. */
    public List<String> stepBlocks(int index) {
        return steps.isEmpty() ? groups.get(sequence.get(index) - 1).blocks() : steps.get(index);
    }

    /** Unique among all patterns, ignoring case: "Corleone - Hideout", or just the name if there is no target. */
    public String fullName() {
        return fullName(target, name);
    }

    static String fullName(String target, String name) {
        return target.isBlank() ? name.strip() : target.strip() + " - " + name.strip();
    }

    /** As a structure of a target, with the target's look and area. */
    public PatternDef withTarget(String newTarget, int newColor, String newArea) {
        return new PatternDef(name, fullName(newTarget, name), newColor, enabled, groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY, maxY,
                newArea, sequence, steps, showOrder, newTarget, column);
    }

    public PatternDef withEnabled(boolean on) {
        return new PatternDef(name, label, color, on, groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY, maxY, area, sequence,
                steps, showOrder, target, column);
    }

    /** Looks for a column instead of for clusters, or the other way round. */
    public PatternDef withColumn(ColumnDef newColumn) {
        return new PatternDef(name, label, color, enabled, newColumn.isPresent() ? List.of() : groups, gap, mustNot, minBlocks, maxBlocks, maxExtent, minY,
                maxY, area, sequence, steps, showOrder, target, newColumn);
    }

    public boolean isColumn() {
        return column.isPresent();
    }

    public PatternDef withName(String newName) {
        return new PatternDef(newName, target.isEmpty() ? label : fullName(target, newName), color, enabled, groups, gap, mustNot, minBlocks,
                maxBlocks, maxExtent, minY, maxY, area, sequence, steps, showOrder, target, column);
    }

    /** True if the author marked it as a guess that nobody has compared with the real structure. */
    public boolean isUncalibrated() {
        return (name + " " + label).toLowerCase(Locale.ROOT).contains("uncalibrated");
    }

    /** False while a group or a step is still empty: such a pattern can never match. */
    public boolean isComplete() {
        return isColumn() ? column.isComplete()
                : !groups.isEmpty() && groups.stream().noneMatch(group -> group.blocks().isEmpty()) && steps.stream().noneMatch(List::isEmpty);
    }

    /** True if both would find the same clusters; name, target, look, area and toggles do not matter. */
    public boolean sameRules(PatternDef other) {
        return groups.equals(other.groups) && gap == other.gap && mustNot.equals(other.mustNot)
                && minBlocks == other.minBlocks && maxBlocks == other.maxBlocks && maxExtent == other.maxExtent
                && minY == other.minY && maxY == other.maxY && sequence.equals(other.sequence) && steps.equals(other.steps) && column.sameRules(other.column);
    }

    /** Every block id the scanner has to look for, including the forbidden ones. */
    public List<String> allBlocks() {
        if (isColumn()) {
            return column.ids();
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>(mustNot);
        groups.forEach(group -> ids.addAll(group.blocks()));
        return List.copyOf(ids);
    }

    /** @param areaLines the area texts currently on the scoreboard */
    public boolean isAreaOpen(List<String> areaLines) {
        if (area.isBlank()) {
            return true;
        }
        for (String wanted : area.split(",")) {
            String text = wanted.strip().toLowerCase(Locale.ROOT);
            if (!text.isEmpty() && areaLines.stream().anyMatch(line -> line.toLowerCase(Locale.ROOT).contains(text))) {
                return true;
            }
        }
        return false;
    }
}
