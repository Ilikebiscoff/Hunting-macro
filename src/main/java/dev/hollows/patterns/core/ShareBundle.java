package dev.hollows.patterns.core;

import java.util.List;
import java.util.Optional;

/**
 * What one share holds; parts that were not chosen are empty. Patterns in it are always switched off.
 *
 * @param targets exactly the targets of the patterns, switched on
 */
public record ShareBundle(List<PatternDef> patterns, List<SharedBlock> blocks, Optional<Settings> settings, List<TargetDef> targets) {
    public ShareBundle {
        List<PatternDef> given = patterns;
        List<TargetDef> used = TargetDef.complete(targets, given).stream().filter(target -> given.stream().anyMatch(target::owns))
                .map(target -> target.withEnabled(true)).toList();
        targets = used;
        patterns = given.stream().map(pattern -> TargetDef.dress(pattern, used).withEnabled(false)).toList();
        blocks = List.copyOf(blocks);
    }

    public ShareBundle(List<PatternDef> patterns, List<SharedBlock> blocks, Optional<Settings> settings) {
        this(patterns, blocks, settings, List.of());
    }

    public boolean isEmpty() {
        return patterns.isEmpty() && blocks.isEmpty() && settings.isEmpty();
    }

    /** Such as "2 patterns, 14 blocks, settings". */
    public String describe() {
        return patterns.size() + (patterns.size() == 1 ? " pattern, " : " patterns, ") + blocks.size()
                + (blocks.size() == 1 ? " block" : " blocks") + (settings.isPresent() ? ", settings" : "");
    }
}
