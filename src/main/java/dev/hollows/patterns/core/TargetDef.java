package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Something to find, such as a boss, that may be in any of several structures. Each structure is a pattern whose
 * {@code target} is this name. The target decides about colour, area and label; switched off, none of them is searched.
 */
public record TargetDef(String name, int color, boolean enabled, String area) {
    public TargetDef {
        name = name.strip();
        color &= 0xFFFFFF;
        area = area.strip();
    }

    public TargetDef withEnabled(boolean on) {
        return new TargetDef(name, color, on, area);
    }

    public boolean owns(PatternDef pattern) {
        return pattern.target().equalsIgnoreCase(name);
    }

    public static Optional<TargetDef> of(PatternDef pattern, Collection<TargetDef> targets) {
        return targets.stream().filter(target -> target.owns(pattern)).findFirst();
    }

    /** The pattern with the shared parts of its target, or as it is if it has none. */
    public static PatternDef dress(PatternDef pattern, Collection<TargetDef> targets) {
        return of(pattern, targets).map(target -> pattern.withTarget(target.name, target.color, target.area)).orElse(pattern);
    }

    /** The targets, and one made from the pattern itself for each pattern whose target is not among them. */
    public static List<TargetDef> complete(Collection<TargetDef> targets, Collection<PatternDef> patterns) {
        List<TargetDef> all = new ArrayList<>(targets);
        for (PatternDef pattern : patterns) {
            if (!pattern.target().isEmpty() && of(pattern, all).isEmpty()) {
                all.add(new TargetDef(pattern.target(), pattern.color(), true, pattern.area()));
            }
        }
        return List.copyOf(all);
    }
}
