package dev.hollows.patterns.core;

import java.util.List;

/**
 * One required set of block ids.
 *
 * @param minCount how many of these blocks a cluster needs
 * @param grows    true: these blocks extend the cluster. false: they count only where they touch it, which keeps
 *                 terrain such as leaves or a lake from chaining everything into one huge cluster
 */
public record BlockGroup(List<String> blocks, int minCount, boolean grows) {
    public static final int MAX_COUNT = 1_000_000;

    public BlockGroup {
        blocks = List.copyOf(blocks);
        minCount = Math.clamp(minCount, 1, MAX_COUNT);
    }

    /** Short text for reports, such as "granite +6". */
    public String describe() {
        if (blocks.isEmpty()) {
            return "(empty)";
        }
        String first = BlockIds.shorten(blocks.getFirst());
        return blocks.size() == 1 ? first : first + " +" + (blocks.size() - 1);
    }
}
