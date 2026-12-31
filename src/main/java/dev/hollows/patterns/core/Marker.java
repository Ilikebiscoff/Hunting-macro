package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.List;
import java.util.Objects;

/**
 * A waypoint left by a match.
 *
 * @param pattern full name of the pattern that made it
 * @param target  the pattern's target, or empty
 * @param order   see {@link Match#order}
 * @param reach   finds of the same pattern up to this many blocks away are the same structure
 */
public record Marker(String pattern, String target, String label, int color, Box box, int blocks, List<Spot> order, int reach) {
    /** Gson fills missing fields with null; older files have no target and no order. */
    public Marker {
        target = target == null ? "" : target;
        order = order == null ? List.of() : order.stream().filter(Objects::nonNull).limit(ColumnDef.MAX_STEPS).toList();
        reach = Math.clamp(reach, 0, ColumnScan.SAME_STRUCTURE);
    }

    Marker(String pattern, String target, String label, int color, Box box, int blocks, List<Spot> order) {
        this(pattern, target, label, color, box, blocks, order, 0);
    }

    static Marker of(Match match) {
        PatternDef pattern = match.pattern();
        return new Marker(pattern.fullName(), pattern.target(), pattern.label(), pattern.color(), match.box(), match.blocks(), match.order(),
                pattern.isColumn() ? ColumnScan.SAME_STRUCTURE : 0);
    }

    Marker withOrder(List<Spot> spots) {
        return new Marker(pattern, target, label, color, box, blocks, spots, reach);
    }

    /** Found by the same pattern in the same place. */
    boolean sameFind(Marker other) {
        return pattern.equals(other.pattern) && box.grow(Math.max(reach, other.reach)).intersects(other.box);
    }

    /** The same physical structure for the player: also if another variant of the target found it. */
    boolean sameStructure(Marker other) {
        return sameFind(other) || !target.isEmpty() && target.equals(other.target)
                && (box.intersects(other.box) || order.stream().anyMatch(other.order::contains));
    }

    boolean isUsable() {
        return pattern != null && label != null && box != null;
    }
}
