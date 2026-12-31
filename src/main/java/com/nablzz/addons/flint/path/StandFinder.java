package com.nablzz.addons.flint.path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Chooses the cells to mine from. A stand is worth the gravel seen from it per time spent, where time is the walking
 * cost plus the blocks that really have to be broken (Mining Spread breaks part of a clump by itself). A few good first
 * stands are each followed up, and the chain with the best rate overall wins, which keeps the player going one way.
 */
final class StandFinder {
    /** Cost of settling at a stand, and of breaking one block, in blocks walked. */
    private static final double SETTLE = 3, BREAK = 0.7;
    /** Cost of turning right round between two stands. */
    private static final double TURN = 6;
    private static final double KEEP = 0.3;
    /** A stand lists only its nearest gravel; when that is gone, the next plan may well stay for the rest. */
    private static final int MOST_TARGETS = 32;
    private static final int FIRST_CHOICES = 3;
    private static final double FIRST_APART = 3.5, FIRST_WORTH = 0.6;
    /** Points of a face to look at, well inside it: gravel of which only a sliver shows is hard to aim at. */
    private static final double[][] SAMPLES = {{0, 0}, {-0.25, -0.25}, {0.25, 0.25}, {-0.25, 0.25}, {0.25, -0.25}};
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private record Spot(int cell, float cost, double score) {}

    /** A chain of stands and the gravel and time it adds up to. */
    private record Chain(List<Stand> stands, double gravel, double time, double bonus) {
        double rate() {
            return gravel / time * bonus;
        }
    }

    private final Search search;
    private final Cells cells;
    private final Terrain terrain;
    private final PlanRequest q;
    private final double perBreak;
    private final List<Pos> gravel = new ArrayList<>();
    /** Connected clump each gravel block belongs to, and a scratch count per clump. */
    private int[] clump, clumpCount;
    private boolean[] taken, kept;
    /** Columns {x, z, lowest y, highest y} of the foot cells whose eye may be in reach of a gravel block at 0, 0, 0. */
    private final int[][] around;
    private int maxNear, keptCount;
    /** The cell the player is in and what is seen from the exact spot there; -1 when nothing is, or the player is in the air. */
    private int here = -1;
    private int[] seenHere;

    StandFinder(Search search, PlanRequest q) {
        this.search = search;
        this.cells = search.cells;
        this.terrain = search.terrain;
        this.q = q;
        perBreak = 1 + Math.max(0, q.options().spread()) / 100;
        around = columns(q.options().reach());
    }

    /** Reach counts to the nearest side of the block, and the eye is 1.5 to 2.22 above the bottom of its cell. */
    private static int[][] columns(double reach) {
        List<int[]> out = new ArrayList<>();
        int r = (int) Math.ceil(reach);
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                double left = reach * reach - square(Math.max(0, Math.abs(x) - 0.5), 0, Math.max(0, Math.abs(z) - 0.5));
                if (left < 0) continue;
                double dy = Math.sqrt(left);
                out.add(new int[]{x, z, (int) Math.ceil(-dy - 2.22), (int) Math.floor(dy - 0.45)});
            }
        return out.toArray(int[][]::new);
    }

    List<Stand> find(int start) {
        register();
        if (gravel.isEmpty() || maxNear == 0) return List.of();
        lookFromHere(start);
        List<Spot> firsts = bestSpots(start, towardsKept(start), FIRST_CHOICES);
        Chain best = null;
        // the search tree is reused, so take all first paths before following any of them up
        List<Chain> begun = new ArrayList<>();
        for (Spot s : firsts) begun.add(extend(new Chain(List.of(), 0, 0, 1 + KEEP * keptShare(s.cell)), start, s, q.start()));
        for (Chain c : begun) {
            Chain full = followUp(c, start);
            if (best == null || full.rate() > best.rate()) best = full;
        }
        return best == null ? List.of() : best.stands;
    }

    /**
     * The middle of the cell may see gravel that is hidden from where the player stands in it. Standing still for that
     * would never get it, so what the player sees counts first, and the middle only when that is nothing.
     */
    private void lookFromHere(int start) {
        Point p = q.start(), middle = search.point(start);
        if (Math.abs(p.y() - middle.y()) > 0.05 || Math.max(Math.abs(p.x() - middle.x()), Math.abs(p.z() - middle.z())) > 0.5) return;
        int[] seen = look(start, p);
        if (seen.length == 0) return;
        here = start;
        seenHere = seen;
    }

    /** The way we were going, as far as the kept targets tell; null without them or when they are right here. */
    private Point towardsKept(int start) {
        double x = 0, z = 0;
        for (int i = 0; i < kept.length; i++) if (kept[i]) {
            x += gravel.get(i).x() + 0.5;
            z += gravel.get(i).z() + 0.5;
        }
        Point p = search.point(start);
        Point way = keptCount == 0 ? null : new Point(x / keptCount - p.x(), 0, z / keptCount - p.z());
        return way == null || Math.hypot(way.x(), way.z()) < 2 ? null : way;
    }

    private Chain followUp(Chain c, int start) {
        int from = start;
        for (int n = 1; ; n++) {
            Stand last = c.stands.get(c.stands.size() - 1);
            mark(last, 1);
            if (n >= q.options().lookahead()) break;
            int at = cells.index(last.feet().x(), last.feet().y(), last.feet().z());
            Point a = search.point(from), b = search.point(at);
            List<Spot> next = bestSpots(at, a.flatDistance(b) > 1 ? new Point(b.x() - a.x(), 0, b.z() - a.z()) : null, 1);
            if (next.isEmpty()) break;
            c = extend(c, at, next.get(0), last.path().end());
            from = at;
        }
        for (Stand s : c.stands) mark(s, -1);
        return c;
    }

    private Chain extend(Chain c, int from, Spot s, Point exact) {
        List<Pos> targets = new ArrayList<>();
        boolean first = c.stands.isEmpty(), stay = first && s.cell == here;
        for (int g : seen(s.cell, first)) if (!taken[g]) targets.add(gravel.get(g));
        Point p = stay ? exact : search.point(s.cell);
        Point eye = new Point(p.x(), p.y() + Terrain.EYE, p.z());
        targets.sort(Comparator.comparingDouble(t -> t.center().distance(eye)));
        if (targets.size() > MOST_TARGETS) targets.subList(MOST_TARGETS, targets.size()).clear();
        Pos feet = new Pos(cells.x(s.cell), cells.y(s.cell), cells.z(s.cell));
        List<Stand> stands = new ArrayList<>(c.stands);
        NavPath path = stay ? new NavPath(List.of(exact), List.of(Move.WALK), 0) : search.path(from, s.cell, exact);
        stands.add(new Stand(feet, List.copyOf(targets), path, s.score));
        return new Chain(List.copyOf(stands), c.gravel + targets.size(), c.time + targets.size() / s.score, c.bonus);
    }

    /** Takes the targets of a stand out of play (+1) or puts them back (-1). */
    private void mark(Stand s, int sign) {
        for (Pos t : s.targets()) {
            taken[cells.gravel[cells.index(t.x(), t.y(), t.z())] - 1] = sign > 0;
            count(t, -sign);
        }
    }

    // ---- gravel --------------------------------------------------------------------------------

    private void register() {
        List<Integer> index = new ArrayList<>();
        for (Pos g : q.gravel()) {
            if (terrain.box(g.x(), g.y(), g.z()) == 0 || !exposed(g)) continue;
            int i = cells.index(g.x(), g.y(), g.z());
            if (i < 0 || cells.gravel[i] != 0) continue;
            gravel.add(g);
            index.add(i);
            cells.gravel[i] = gravel.size();
            count(g, 1);
        }
        int n = gravel.size();
        taken = new boolean[n];
        kept = new boolean[n];
        clump = new int[n];
        clumpCount = new int[n];
        for (Pos k : q.keep()) {
            int i = cells.index(k.x(), k.y(), k.z());
            if (i >= 0 && cells.gravel[i] > 0) {
                kept[cells.gravel[i] - 1] = true;
                keptCount++;
            }
        }
        int[] stack = new int[n];
        Arrays.fill(clump, -1);
        for (int i = 0; i < n; i++) {
            if (clump[i] >= 0) continue;
            int size = 0;
            stack[size++] = i;
            clump[i] = i;
            while (size > 0) {
                Pos p = gravel.get(stack[--size]);
                for (int[] f : FACES) {
                    int c = cells.index(p.x() + f[0], p.y() + f[1], p.z() + f[2]);
                    int other = c < 0 ? -1 : cells.gravel[c] - 1;
                    if (other >= 0 && clump[other] < 0) {
                        clump[other] = i;
                        stack[size++] = other;
                    }
                }
            }
        }
    }

    private boolean exposed(Pos g) {
        for (int[] f : FACES) if (terrain.box(g.x() + f[0], g.y() + f[1], g.z() + f[2]) < 1) return true;
        return false;
    }

    private void count(Pos g, int by) {
        for (int[] c : around) {
            int y = g.y() + c[2], top = g.y() + c[3];
            while (y <= top) {
                // cells above each other are neighbours in memory within a section
                int run = Math.min(cells.leftAbove(y), top - y + 1), i = cells.index(g.x() + c[0], y, g.z() + c[1]);
                for (int k = 0; i >= 0 && k < run; k++) maxNear = Math.max(maxNear, cells.near[i + k] += by);
                y += run;
            }
        }
    }

    /** Gravel seen and in reach from a foot cell; the first stand may also be right where the player is. */
    private int[] seen(int cell, boolean first) {
        if (first && cell == here) return seenHere;
        int[] seen = cells.seen[cell];
        if (seen != null) return seen;
        // looking may grow the memory and replace the array, so it has to come first
        seen = look(cell, search.point(cell));
        return cells.seen[cell] = seen;
    }

    private int[] look(int cell, Point feet) {
        search.looks++;
        int x = cells.x(cell), y = cells.y(cell), z = cells.z(cell);
        double ey = feet.y() + Terrain.EYE;
        int floor = Terrain.floor(feet.y() - 0.01);
        int[] out = new int[cells.near[cell] + 16];
        int n = 0;
        for (int[] c : around) {
            int gx = x - c[0], gz = z - c[1];
            for (int gy = y - c[3]; gy <= y - c[2]; gy++) {
                int i = cells.index(gx, gy, gz);
                int g = i < 0 ? 0 : cells.gravel[i];
                if (g == 0 || gx == x && gz == z && gy == floor || !visible(feet.x(), ey, feet.z(), gx, gy, gz)) continue;
                if (n == out.length) out = Arrays.copyOf(out, n * 2);
                out[n++] = g - 1;
            }
        }
        return Arrays.copyOf(out, n);
    }

    private boolean visible(double ex, double ey, double ez, int gx, int gy, int gz) {
        double cx = gx + 0.5, cy = gy + 0.5, cz = gz + 0.5, reach = q.options().reach();
        double r2 = reach * reach;
        for (int[] f : FACES) {
            double fx = cx + f[0] * 0.49, fy = cy + f[1] * 0.49, fz = cz + f[2] * 0.49;
            boolean facing = (ex - fx) * f[0] + (ey - fy) * f[1] + (ez - fz) * f[2] > 0.02;
            if (!facing || terrain.box(gx + f[0], gy + f[1], gz + f[2]) >= 1) continue;
            for (double[] s : SAMPLES) {
                double px = fx + (f[0] == 0 ? s[0] : 0), pz = fz + (f[2] == 0 ? s[f[0] == 0 ? 1 : 0] : 0);
                double py = fy + (f[1] == 0 ? s[1] : 0);
                if (square(px - ex, py - ey, pz - ez) <= r2 && terrain.sees(ex, ey, ez, px, py, pz, gx, gy, gz)) return true;
            }
        }
        return false;
    }

    private static double square(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    // ---- choice --------------------------------------------------------------------------------

    /**
     * The best cell to mine from, and up to {@code max - 1} good ones elsewhere. Cells come in order of cost, so the
     * search ends as soon as no cell further away can win even if it saw everything around it.
     *
     * @param heading direction walked so far, or null
     */
    private List<Spot> bestSpots(int start, Point heading, int max) {
        List<Spot> spots = new ArrayList<>();
        double[] best = {0};
        double worth = max > 1 ? FIRST_WORTH : 1;
        double bonus = max > 1 && keptCount > 0 ? 1 + KEEP : 1;
        Point from = search.point(start);
        search.explore(start, (i, cost) -> {
            if (rate(maxNear, maxNear / perBreak, cost) * bonus < best[0] * worth) return false;
            double price = cost + search.price(i);
            if (cells.near[i] <= 0 || rate(cells.near[i], cells.near[i] / perBreak, price) * bonus <= best[0] * worth) return true;
            double turn = heading == null ? 0 : turn(heading, from, search.point(i));
            double score = score(seen(i, max > 1), price + turn);
            if (score > 0) {
                spots.add(new Spot(i, cost, score));
                best[0] = Math.max(best[0], score);
            }
            return true;
        });
        boolean first = max > 1;
        spots.sort(Comparator.comparingDouble((Spot s) -> -s.score * (first ? 1 + KEEP * keptShare(s.cell) : 1))
                .thenComparingInt(Spot::cell));
        List<Spot> out = new ArrayList<>();
        for (Spot s : spots) {
            Point p = search.point(s.cell);
            if (out.stream().allMatch(o -> search.point(o.cell).distance(p) > FIRST_APART)) out.add(s);
            if (out.size() == max) break;
        }
        return out;
    }

    private static double turn(Point heading, Point from, Point to) {
        double dx = to.x() - from.x(), dz = to.z() - from.z(), d = Math.hypot(dx, dz);
        if (d < 0.5) return 0;
        double cos = (dx * heading.x() + dz * heading.z()) / d / Math.hypot(heading.x(), heading.z());
        return TURN * (1 - cos) / 2 * Math.min(1, d / 3);
    }

    private static double rate(double count, double breaks, double cost) {
        return count / (cost + SETTLE + BREAK * breaks);
    }

    private double score(int[] seen, double cost) {
        int count = 0;
        for (int g : seen) if (!taken[g]) {
            count++;
            clumpCount[clump[g]]++;
        }
        double breaks = 0;
        for (int g : seen) {
            int c = clump[g];
            if (clumpCount[c] > 0) breaks += Math.max(1, clumpCount[c] / perBreak);
            clumpCount[c] = 0;
        }
        return count == 0 ? 0 : rate(count, breaks, cost);
    }

    /** Part of the targets we are heading to now that is seen from a cell. */
    private double keptShare(int cell) {
        if (keptCount == 0) return 0;
        int n = 0;
        for (int g : seen(cell, true)) if (kept[g]) n++;
        return (double) n / keptCount;
    }
}
