package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.List;
import java.util.Map;

/**
 * A cluster that satisfies every rule of its pattern.
 *
 * @param box       bounds of the growing blocks
 * @param blocks    size of the cluster, including the blocks that only touch it
 * @param histogram how often each block id occurs in the cluster
 * @param order     one block for each step of the pattern's order; empty if it has none
 */
public record Match(PatternDef pattern, Box box, int blocks, Map<String, Integer> histogram, List<Spot> order) {
    /** A match of a pattern without an order. */
    public Match(PatternDef pattern, Box box, int blocks, Map<String, Integer> histogram) {
        this(pattern, box, blocks, histogram, List.of());
    }
}
