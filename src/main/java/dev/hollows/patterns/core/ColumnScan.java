package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntFunction;

/** Compares columns of blocks with a {@link ColumnDef}. */
public final class ColumnScan {
    /**
     * A structure can contain the same column several times. All of them within this many blocks count as one find. This is
     * an estimate: larger than the waypoint offsets of the known structures.
     */
    public static final int SAME_STRUCTURE = 48;
    private static final int NEAR_MISSES = 3;
    private static final int MAX_HITS = 1000;
    private static final Comparator<Near> BEST = Comparator.comparingInt(Near::good).reversed();

    /** @param blocks the blocks that fit a step that names blocks, lowest first */
    public record Hit(Spot base, List<Spot> blocks, Map<String, Integer> histogram) {
    }

    /** @param good how many named steps fit  @param of how many are required  @param wrong the lowest one that does not */
    public record Near(Spot base, int good, int of, String wrong) {
    }

    /** What the columns of one chunk gave. @param candidates how often the rarest step was seen */
    public record Found(List<Hit> hits, List<Near> nears, int candidates) {
        public static final Found NOTHING = new Found(List.of(), List.of(), 0);
    }

    /** Collects what one chunk gives. */
    public static final class Finder {
        private final ColumnDef column;
        private final int minY;
        private final int maxY;
        private final int anchor;
        private final List<Hit> hits = new ArrayList<>();
        private final List<Near> nears = new ArrayList<>();
        private int candidates;

        /** Heights as in the pattern: no required step may be outside. */
        public Finder(ColumnDef column, int minY, int maxY) {
            this.column = column;
            this.minY = minY;
            this.maxY = maxY;
            this.anchor = column.anchor();
        }

        /**
         * Looks at the column that has its rarest step here.
         *
         * @param states the block with its properties at a height of this x and z; an empty text outside the world
         */
        public void check(int x, int y, int z, IntFunction<String> states) {
            int base = y - anchor;
            if (!column.allows(x, z) || base < minY || base + column.required() - 1 > maxY) {
                return;
            }
            candidates++;
            List<Spot> blocks = new ArrayList<>();
            Map<String, Integer> histogram = new TreeMap<>();
            int needed = 0;
            String wrong = "";
            for (int i = 0; i < column.steps().size(); i++) {
                ColumnDef.Step step = column.steps().get(i);
                if (step.any()) {
                    continue;
                }
                boolean optional = i >= column.required();
                String state = states.apply(base + i);
                needed += optional ? 0 : 1;
                if (step.fits(state)) {
                    blocks.add(new Spot(x, base + i, z));
                    histogram.merge(ColumnDef.idOf(state), 1, Integer::sum);
                } else if (optional) {
                    // Whatever is above no longer lines up.
                    break;
                } else if (wrong.isEmpty()) {
                    wrong = "step " + (i + 1) + " is " + (state.isEmpty() ? "outside the world" : BlockIds.shorten(state)) + ", not " + step.text();
                }
            }
            Spot start = new Spot(x, base, z);
            if (!wrong.isEmpty()) {
                nears.add(new Near(start, blocks.size(), needed, wrong));
                nears.sort(BEST);
                if (nears.size() > NEAR_MISSES) {
                    nears.removeLast();
                }
            } else if (hits.size() < MAX_HITS) {
                hits.add(new Hit(start, List.copyOf(blocks), histogram));
            }
        }

        public Found take() {
            return new Found(List.copyOf(hits), List.copyOf(nears), candidates);
        }
    }

    private ColumnScan() {
    }

    /** One match for each structure: of the columns that are close together, the one where most steps fit. */
    public static PatternScan.Result result(PatternDef pattern, List<Found> chunks) {
        ColumnDef column = pattern.column();
        List<Match> matches = new ArrayList<>();
        List<Spot> bases = new ArrayList<>();
        List<Hit> hits = chunks.stream().flatMap(found -> found.hits.stream()).sorted(Comparator.<Hit>comparingInt(hit -> -hit.blocks.size())
                .thenComparingInt(hit -> hit.base.x()).thenComparingInt(hit -> hit.base.z()).thenComparingInt(hit -> hit.base.y())).limit(MAX_HITS).toList();
        for (Hit hit : hits) {
            if (bases.stream().noneMatch(base -> near(base, hit.base))) {
                bases.add(hit.base);
                int x = hit.base.x() + column.offsetX();
                int y = hit.base.y() + column.offsetY();
                int z = hit.base.z() + column.offsetZ();
                matches.add(new Match(pattern, new Box(x, y, z, x, y, z), hit.blocks.size(), hit.histogram, hit.blocks));
            }
        }
        List<String> misses = chunks.stream().flatMap(found -> found.nears.stream()).sorted(BEST).limit(NEAR_MISSES)
                .map(near -> near.good + " of " + near.of + " steps fit at " + near.base.x() + " " + near.base.y() + " " + near.base.z() + "; " + near.wrong).toList();
        return new PatternScan.Result(pattern, List.copyOf(matches), new int[0], chunks.stream().mapToInt(Found::candidates).sum(), misses);
    }

    private static boolean near(Spot a, Spot b) {
        return Math.max(Math.abs(a.x() - b.x()), Math.max(Math.abs(a.y() - b.y()), Math.abs(a.z() - b.z()))) <= SAME_STRUCTURE;
    }
}
