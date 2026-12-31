package dev.hollows.patterns.core;

import java.util.List;

/**
 * An identified block as other players get it.
 *
 * @param patterns names of the patterns it was used for
 * @param areas    scoreboard areas it was identified in
 */
public record SharedBlock(String block, int count, List<String> patterns, List<String> areas) {
    public SharedBlock {
        count = Math.clamp(count, 1, BlockGroup.MAX_COUNT);
        patterns = List.copyOf(patterns);
        areas = List.copyOf(areas);
    }
}
