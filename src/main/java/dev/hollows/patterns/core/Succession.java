package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** An ordered list of picked blocks, each with a role such as X or Y, that can be turned into a pattern. */
public final class Succession {
    private static final String ROLE_NAMES = "XYZWVUTSR";
    public static final int MIN_ROLES = 2;
    public static final int MAX_ROLES = ROLE_NAMES.length();
    public static final int MAX_PICKS = PatternDef.MAX_SEQUENCE;
    private static final int[] ROLE_COLORS = {0x55FFFF, 0xFFAA00, 0xFF55FF, 0xFFFF55, 0x55FF55, 0xFF5555, 0x5555FF, 0xAAAAAA, 0xFFFFFF};

    /** Where a block was picked. */
    public record Spot(int x, int y, int z) {
        /** Distance along the axes; 1 = face to face. */
        int steps(Spot other) {
            return Math.abs(x - other.x) + Math.abs(y - other.y) + Math.abs(z - other.z);
        }
    }

    /**
     * One position in the succession.
     *
     * @param blocks ids that this position could be; any one of them is enough
     * @param spots  where they were picked
     */
    public record Pick(int role, List<String> blocks, List<Spot> spots) {
        private Pick with(Pick other) {
            return new Pick(role, union(blocks, other.blocks), union(spots, other.spots));
        }

        private static <T> List<T> union(List<T> a, List<T> b) {
            Set<T> all = new LinkedHashSet<>(a);
            all.addAll(b);
            return List.copyOf(all);
        }
    }

    private final List<Pick> picks = new ArrayList<>();

    public static String roleName(int role) {
        return ROLE_NAMES.substring(role, role + 1);
    }

    public static int roleColor(int role) {
        return ROLE_COLORS[role];
    }

    public List<Pick> picks() {
        return List.copyOf(picks);
    }

    /** @return false if the succession is full */
    public boolean add(int role, String block, Spot spot) {
        return picks.size() < MAX_PICKS && picks.add(new Pick(role, List.of(block), List.of(spot)));
    }

    /** Lets the last pick also be this block. @return false if there is no pick yet */
    public boolean addAlternative(String block, Spot spot) {
        if (picks.isEmpty()) {
            return false;
        }
        Pick last = picks.getLast();
        picks.set(picks.size() - 1, last.with(new Pick(last.role(), List.of(block), List.of(spot))));
        return true;
    }

    public void setRole(int index, int role) {
        Pick pick = picks.get(index);
        picks.set(index, new Pick(role, pick.blocks(), pick.spots()));
    }

    /** Swaps a pick with the one before it. */
    public void moveUp(int index) {
        if (index > 0) {
            picks.add(index - 1, picks.remove(index));
        }
    }

    public void remove(int index) {
        picks.remove(index);
    }

    /** Makes a pick's blocks alternatives of the pick before it, which keeps its role and place. */
    public void mergeUp(int index) {
        if (index > 0) {
            picks.set(index - 1, picks.get(index - 1).with(picks.remove(index)));
        }
    }

    /** Merges all picks of a role into the first of them. */
    public void mergeRole(int role) {
        int first = -1;
        for (int i = 0; i < picks.size(); i++) {
            if (picks.get(i).role() != role) {
                continue;
            }
            if (first < 0) {
                first = i;
            } else {
                picks.set(first, picks.get(first).with(picks.remove(i)));
                i--;
            }
        }
    }

    public void clear() {
        picks.clear();
    }

    /** The roles in order, such as "X Y X". */
    public String order() {
        return String.join(" ", picks.stream().map(pick -> roleName(pick.role())).toList());
    }

    /**
     * Turns the picks into a pattern. Picks that share a role become one group, which holds all their blocks and needs
     * as many of them as there are picks. The order of the picks becomes the pattern's sequence.
     *
     * @param takenNames names of the existing patterns
     * @return empty if there are no picks
     */
    public Optional<PatternDef> toPattern(Collection<String> takenNames) {
        if (picks.isEmpty()) {
            return Optional.empty();
        }
        Map<Integer, List<Pick>> byRole = new LinkedHashMap<>();
        picks.forEach(pick -> byRole.computeIfAbsent(pick.role(), role -> new ArrayList<>()).add(pick));
        List<BlockGroup> groups = byRole.values().stream().map(same -> new BlockGroup(
                same.stream().flatMap(pick -> pick.blocks().stream()).distinct().toList(), same.size(), true)).toList();
        List<Integer> roles = List.copyOf(byRole.keySet());
        List<Integer> sequence = picks.stream().map(pick -> roles.indexOf(pick.role()) + 1).toList();
        String name = freeName("Succession", takenNames);
        PatternDef d = PatternDef.blank(name);
        int minY = picks.stream().flatMap(pick -> pick.spots().stream()).mapToInt(Spot::y).min().orElse(d.minY());
        int maxY = picks.stream().flatMap(pick -> pick.spots().stream()).mapToInt(Spot::y).max().orElse(d.maxY());
        return Optional.of(new PatternDef(name, name, roleColor(picks.getFirst().role()), false, groups, gap(), List.of(), picks.size(), 0,
                d.maxExtent(), Math.min(minY, d.minY()), Math.max(maxY, d.maxY()), "", sequence));
    }

    /** The prefix with the first number that is not taken. */
    public static String freeName(String prefix, Collection<String> takenNames) {
        int number = 1;
        while (takenNames.stream().anyMatch((prefix + " " + number)::equalsIgnoreCase)) {
            number++;
        }
        return prefix + " " + number;
    }

    /** The smallest gap with which every pick touches the next one, as far as the limit allows. */
    private int gap() {
        int gap = 0;
        for (int i = 1; i < picks.size(); i++) {
            List<Spot> before = picks.get(i - 1).spots();
            int steps = picks.get(i).spots().stream().flatMapToInt(spot -> before.stream().mapToInt(spot::steps)).min().orElse(1);
            gap = Math.max(gap, steps - 1);
        }
        return Math.min(gap, PatternDef.MAX_GAP);
    }
}
