package com.nablzz.addons.flint.path;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Dijkstra over foot cells, with the move rules, the cost of cells and the smoothing of the found path. */
final class Search {
    private static final float AVOID = 30, NEAR_BODY = 12, BESIDE_BODY = 2;
    private static final float JUMP_COST = 2, GAP_COST = 4, DROP_COST = 0.4f, SLAB_COST = 0.1f, JUMP_FROM_SLOW = 8, BURNT_HEAD = 15;
    private static final float WALL = 0.15f, CORNER = 0.05f, FENCE = 0.3f, LEDGE = 1.5f, LOW_LEDGE = 0.2f, WATER = 1.5f;
    private static final float HARM = 3, SLOW = 3, WEB = 10, WEB_BESIDE = 1, WEB_LEVEL = 40, GRAVEL_FLOOR = 0.3f, LOOSE_FLOOR = 15, LOOSE_CEILING = 4;
    /** A closest cell further from a walled-off goal than this is taken for a dead end; then we try to look around it. */
    private static final double DEAD_END = 6;
    private static final double LONGER_WAY = 1.3;
    private static final int MAX_NODES = 200_000, CEILING_SCAN = 12;
    private static final double R = Terrain.HALF, SMOOTH_R = 0.4;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1}, DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    /** Called for each cell in order of rising cost; returns false to stop. */
    @FunctionalInterface
    interface Visitor {
        boolean visit(int cell, float cost);
    }

    final Cells cells = new Cells();
    Terrain terrain;
    int expanded, looks;
    private int maxDrop, run;
    private boolean gaps;
    /** Binary heap of cost bits and cell number in one long, so equal costs are ordered by cell. */
    private long[] heap = new long[4096];
    private int heapSize;
    /** Moves out of all cells expanded so far, kept for the later searches of the same request. */
    private int[] edgeTo = new int[4096];
    private float[] edgeCost = new float[4096];
    private Move[] edgeMove = new Move[4096];
    private int edges;
    /** What the search heads for, or null to spread evenly. */
    private Point aim;

    void begin(PlanRequest q) {
        terrain = new Terrain(q.grid());
        cells.reset(terrain, q.start().block());
        maxDrop = q.options().maxDrop();
        gaps = q.options().gapJumps();
        run = expanded = looks = edges = 0;
        aim = null;
        for (Pos p : q.avoid()) {
            int i = cells.index(p.x(), p.y(), p.z());
            if (i >= 0) cells.extra[i] = AVOID;
        }
        for (Point o : q.obstacles()) blockAround(o);
    }

    private void blockAround(Point o) {
        Pos c = o.block();
        for (int x = c.x() - 2; x <= c.x() + 2; x++)
            for (int z = c.z() - 2; z <= c.z() + 2; z++) {
                double d = Math.max(Math.abs(x + 0.5 - o.x()), Math.abs(z + 0.5 - o.z()));
                float cost = d < 2 * R + 0.1 ? NEAR_BODY : d < 1.2 ? BESIDE_BODY : 0;
                if (cost == 0) continue;
                for (int y = c.y() - 1; y <= c.y() + 1; y++) {
                    int i = cells.index(x, y, z);
                    if (i >= 0) cells.extra[i] = Math.max(cells.extra[i], cost);
                }
            }
    }

    // ---- where the player is ---------------------------------------------------------------

    /** The foot cell a body at this point stands on or falls to; the nearest one when there is none below it. */
    int locate(Point p) {
        int best = -1;
        double bestCost = Double.POSITIVE_INFINITY;
        int y = Terrain.floor(p.y() + 0.01), cx = Terrain.floor(p.x()), cz = Terrain.floor(p.z());
        for (int x = cx - 1; x <= cx + 1; x++)
            for (int z = cz - 1; z <= cz + 1; z++) {
                double away = gapTo(p, x, z);
                if (away >= R) continue;
                for (int cy = y + 1; cy >= y - 48; cy--) {
                    double h = cells.height(x, cy, z);
                    if (Double.isNaN(h) || h > p.y() + Terrain.STEP) continue;
                    double cost = Math.abs(p.y() - h) + away * 1.5;
                    if (cost < bestCost) {
                        bestCost = cost;
                        best = cells.index(x, cy, z);
                    }
                    break;
                }
            }
        if (best >= 0) return best;
        for (int x = cx - 4; x <= cx + 4; x++)
            for (int z = cz - 4; z <= cz + 4; z++)
                for (int cy = y - 5; cy <= y + 4; cy++) {
                    double h = cells.height(x, cy, z);
                    if (Double.isNaN(h)) continue;
                    double cost = gapTo(p, x, z) + 1.5 * Math.abs(h - p.y());
                    if (cost < bestCost) {
                        bestCost = cost;
                        best = cells.index(x, cy, z);
                    }
                }
        return best;
    }

    private static double gapTo(Point p, int x, int z) {
        double dx = Math.max(0, Math.max(x - p.x(), p.x() - x - 1)), dz = Math.max(0, Math.max(z - p.z(), p.z() - z - 1));
        return Math.max(dx, dz);
    }

    /** The foot cell meant by a goal point (it may float a little or be inside the floor), or -1. */
    int locateGoal(Point p) {
        Pos c = new Point(p.x(), p.y() + 0.01, p.z()).block();
        for (int dy : new int[]{0, 1, -1, -2, -3}) {
            if (!Float.isNaN(cells.height(c.x(), c.y() + dy, c.z()))) return cells.index(c.x(), c.y() + dy, c.z());
        }
        return -1;
    }

    // ---- search ----------------------------------------------------------------------------

    void explore(int start, Visitor visitor) {
        run++;
        heapSize = 0;
        reach(start, -1, 0, Move.WALK);
        for (int n = 0; heapSize > 0 && n < MAX_NODES; n++) {
            long top = pop();
            int i = (int) top;
            float cost = cells.dist[i];
            if (Float.intBitsToFloat((int) (top >>> 32)) > cost + left(i)) continue;
            expanded++;
            if (!visitor.visit(i, cost)) return;
            if (cells.firstEdge[i] < 0) {
                cells.firstEdge[i] = edges;
                expand(i);
                cells.lastEdge[i] = edges;
            }
            for (int e = cells.firstEdge[i]; e < cells.lastEdge[i]; e++) reach(edgeTo[e], i, cost + edgeCost[e], edgeMove[e]);
        }
    }

    /** Least possible cost from a cell to the aim, which steers the search there first. */
    private float left(int i) {
        return aim == null ? 0 : (float) Math.hypot(cells.x(i) + 0.5 - aim.x(), cells.z(i) + 0.5 - aim.z());
    }

    private void expand(int i) {
        int x = cells.x(i), y = cells.y(i), z = cells.z(i);
        float h = cells.height(i, x, y, z);
        for (int d = 0; d < 8; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            if (d < 4) straight(x, y, z, h, nx, nz);
            else diagonal(x, y, z, h, nx, nz);
        }
    }

    private void edge(int to, float cost, Move move) {
        if (edges == edgeTo.length) {
            edgeTo = Arrays.copyOf(edgeTo, edges * 2);
            edgeCost = Arrays.copyOf(edgeCost, edges * 2);
            edgeMove = Arrays.copyOf(edgeMove, edges * 2);
        }
        edgeTo[edges] = to;
        edgeCost[edges] = cost + price(to);
        edgeMove[edges++] = move;
    }

    private void straight(int x, int y, int z, float h, int nx, int nz) {
        for (int cy = y + 1; cy >= y - maxDrop - 1; cy--) {
            int n = cells.index(nx, cy, nz);
            if (n < 0) return;
            float to = cells.height(n, nx, cy, nz);
            if (Float.isNaN(to)) {
                if (cy <= y && !open(nx, cy, nz)) return;
                continue;
            }
            float rise = to - h;
            if (rise > Terrain.JUMP) continue;
            if (-rise > maxDrop + 0.01f || !terrain.free(nx, nz, to, Math.max(h, to) + Terrain.TALL)) return;
            if (rise > 0 && !terrain.free(x, z, h, to + Terrain.TALL)) return;
            if (rise > Terrain.STEP + 1e-3) {
                // no jump gets out of a cobweb, and one into it hangs there for seconds
                if (webs(x, y, z) || webs(nx, cy, nz)) return;
                // the head goes higher than it will stand, so a harmful block there makes the jump a delicate one
                int head = Terrain.floor(h + Terrain.TALL + 1.25);
                boolean burns = terrain.grid.hazard(x, head, z) || terrain.grid.hazard(nx, head, nz);
                edge(n, 1 + JUMP_COST + (slow(x, y, z) ? JUMP_FROM_SLOW : 0) + (burns ? BURNT_HEAD : 0), Move.STEP_UP);
            } else if (rise < -Terrain.STEP - 1e-3) {
                float slow = webs(nx, cy, nz) ? WEB_LEVEL : 0;
                edge(n, 1 - rise * DROP_COST + slow, Move.DROP);
                if (gaps) gap(x, y, z, h, nx, nz);
            } else {
                edge(n, 1 + (Math.abs(rise) > 0.01 ? SLAB_COST : 0), Move.WALK);
            }
            return;
        }
        if (gaps) gap(x, y, z, h, nx, nz);
    }

    private void diagonal(int x, int y, int z, float h, int nx, int nz) {
        for (int cy = y + 1; cy >= y - 1; cy--) {
            int n = cells.index(nx, cy, nz);
            if (n < 0) return;
            float to = cells.height(n, nx, cy, nz);
            if (Float.isNaN(to) || Math.abs(to - h) > Terrain.STEP + 1e-3) continue;
            double low = Math.min(h, to), high = Math.max(h, to);
            if (!terrain.free(nx, nz, to, high + Terrain.TALL) || !terrain.free(x, z, h, high + Terrain.TALL)) return;
            // the body passes over the corner of both side columns: a low slab there lifts it, so all four need the room
            double top = Math.max(sideFloor(nx, z, low, high), sideFloor(x, nz, low, high));
            if (!sideOpen(nx, z, low, top) || !sideOpen(x, nz, low, top) || !roof(nx, nz, high, top) || !roof(x, z, high, top)) return;
            // half a body in a cobweb is held as fast as a whole one
            if (webs(nx, y, z) || webs(x, y, nz)) return;
            if (Double.isInfinite(terrain.fall(nx, z, high, maxDrop)) && Double.isInfinite(terrain.fall(x, nz, high, maxDrop))) return;
            float beside = 0.5f * Math.max(extra(nx, y, z), extra(x, y, nz));
            edge(n, 1.4142f + (high - low > 0.01 ? SLAB_COST : 0) + beside, Move.WALK);
            return;
        }
    }

    private boolean webs(int x, int y, int z) {
        return terrain.web(x, y, z) || terrain.web(x, y + 1, z);
    }

    private float extra(int x, int y, int z) {
        int i = cells.index(x, y, z);
        return i < 0 ? 0 : cells.extra[i];
    }

    private double sideFloor(int x, int z, double low, double high) {
        double floor = terrain.standBetween(x, z, low - 0.01, low + Terrain.STEP);
        return Double.isNaN(floor) ? high : Math.max(floor, high);
    }

    private boolean roof(int x, int z, double high, double top) {
        return top == high || terrain.free(x, z, high, top + Terrain.TALL);
    }

    private boolean sideOpen(int x, int z, double low, double high) {
        double floor = terrain.standBetween(x, z, low - 0.01, low + Terrain.STEP);
        return terrain.free(x, z, Double.isNaN(floor) ? low : floor, high + Terrain.TALL)
                && !terrain.grid.hazard(x, Terrain.floor(low - 0.01), z);
    }

    /** Sprint jump over the open column (mx, mz), landing level or one lower. */
    private void gap(int x, int y, int z, float h, int mx, int mz) {
        double top = h + Terrain.TALL + 1.2;
        int lx = 2 * mx - x, lz = 2 * mz - z;
        if (slow(x, y, z) || !terrain.free(x, z, h, top) || !terrain.free(mx, mz, h, top)) return;
        for (int cy = y; cy >= y - 1; cy--) {
            int n = cells.index(lx, cy, lz);
            if (n < 0) return;
            float to = cells.height(n, lx, cy, lz);
            if (Float.isNaN(to) || to > h + 0.01f) continue;
            if (terrain.free(lx, lz, to, top)) edge(n, 2 + GAP_COST, Move.GAP);
            return;
        }
    }

    private boolean open(int x, int y, int z) {
        return terrain.grid.type(x, y, z) == NavGrid.AIR && !terrain.grid.hazard(x, y, z);
    }

    private boolean slow(int x, int y, int z) {
        return terrain.grid.slow(x, y, z) || terrain.grid.slow(x, y - 1, z);
    }

    private void reach(int i, int from, float cost, Move move) {
        if (cells.run[i] == run && cost >= cells.dist[i]) return;
        cells.run[i] = run;
        cells.dist[i] = cost;
        cells.parent[i] = from;
        cells.move[i] = move;
        push((long) Float.floatToIntBits(cost + left(i)) << 32 | i);
    }

    private void push(long v) {
        if (heapSize == heap.length) heap = Arrays.copyOf(heap, heapSize * 2);
        int i = heapSize++;
        while (i > 0) {
            int up = (i - 1) >> 1;
            if (heap[up] <= v) break;
            heap[i] = heap[up];
            i = up;
        }
        heap[i] = v;
    }

    private long pop() {
        long top = heap[0], v = heap[--heapSize];
        int i = 0;
        while (true) {
            int c = 2 * i + 1;
            if (c >= heapSize) break;
            if (c + 1 < heapSize && heap[c + 1] < heap[c]) c++;
            if (heap[c] >= v) break;
            heap[i] = heap[c];
            i = c;
        }
        heap[i] = v;
        return top;
    }

    // ---- cost of being in a cell --------------------------------------------------------------

    /** Extra cost of a standable cell, on top of the distance walked. */
    float price(int i) {
        if (!cells.priced[i]) {
            cells.priced[i] = true;
            cells.price[i] = cells.extra[i] + look(i);
        }
        return cells.price[i];
    }

    private float look(int i) {
        NavGrid g = terrain.grid;
        int x = cells.x(i), y = cells.y(i), z = cells.z(i);
        double h = cells.height(i, x, y, z);
        float cost = webs(x, y, z) ? WEB : slow(x, y, z) ? SLOW : 0;
        boolean ledge = false, lowLedge = false, water = false, harm = false, frontier = false;
        for (int d = 0; d < 8; d++) {
            int nx = x + DX[d], nz = z + DZ[d];
            if (g.hazard(nx, y, nz) || g.hazard(nx, y + 1, nz) || g.hazard(nx, y - 1, nz)) harm = true;
            byte at = g.type(nx, y, nz), below = g.type(nx, y - 1, nz);
            if (at == NavGrid.FLUID || below == NavGrid.FLUID) water = true;
            if (webs(nx, y, nz)) cost += WEB_BESIDE;
            if (at == NavGrid.TALL || below == NavGrid.TALL) cost += FENCE;
            if (at == NavGrid.UNKNOWN || g.type(nx, y + 1, nz) == NavGrid.UNKNOWN) {
                if (d < 4) frontier = true;
            } else if (!terrain.free(nx, nz, h + Terrain.STEP, h + Terrain.TALL)) {
                cost += d < 4 ? WALL : CORNER;
            } else if (d < 4) {
                double fall = terrain.fall(nx, nz, h, maxDrop);
                if (Double.isInfinite(fall)) ledge = true;
                else if (fall > 1.2) lowLedge = true;
            }
        }
        cells.frontier[i] = frontier;
        if (ledge) cost += LEDGE;
        else if (lowLedge) cost += LOW_LEDGE;
        if (water) cost += WATER;
        if (harm) cost += HARM;
        int floor = g.type(x, y, z) == NavGrid.LOW ? y : y - 1;
        if (g.gravel(x, floor, z)) cost += loose(x, floor, z) ? LOOSE_FLOOR : GRAVEL_FLOOR;
        for (int cy = y + 2; cy < y + CEILING_SCAN; cy++) {
            byte t = g.type(x, cy, z);
            if (t == NavGrid.AIR) continue;
            if (g.gravel(x, cy, z)) cost += LOOSE_CEILING;
            break;
        }
        return cost;
    }

    /** Gravel that would fall if it were touched: nothing solid under the gravel column. */
    private boolean loose(int x, int y, int z) {
        while (terrain.grid.gravel(x, y, z)) y--;
        byte t = terrain.grid.type(x, y, z);
        return t == NavGrid.AIR || t == NavGrid.FLUID;
    }

    // ---- walking to a goal ------------------------------------------------------------------

    /**
     * The cell to walk to for a goal: the goal cell when it can be reached, else the closest cell. For a goal in
     * unknown land it is a cell at the edge of the known land, so dead ends that merely point at the goal are left out:
     * the closest one of those with hardly more than the shortest expected total way. Leaves the search tree for
     * {@link #path}.
     */
    int towards(int start, int goal, Point to) {
        Pos g = to.block();
        boolean known = terrain.grid.type(g.x(), g.y(), g.z()) != NavGrid.UNKNOWN;
        int[] closest = {start}, edge = {-1};
        double[] least = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY}, limit = {Double.POSITIVE_INFINITY};
        aim = to;
        explore(start, (i, cost) -> {
            if (i == goal) {
                closest[0] = i;
                return false;
            }
            double value = point(i).distance(to) + 0.02 * cost;
            if (value < least[0]) {
                least[0] = value;
                closest[0] = i;
            }
            // cells come in order of cost plus distance left, so the first one at the edge has the shortest way
            double way = cost + left(i);
            if (!known && way > limit[0]) return false;
            price(i);
            if (i != start && cells.frontier[i] && value < least[1]) {
                least[1] = value;
                edge[0] = i;
                limit[0] = Math.min(limit[0], way * LONGER_WAY + 4);
            }
            return true;
        });
        aim = null;
        boolean near = known && point(closest[0]).distance(to) <= DEAD_END;
        return edge[0] < 0 || near ? closest[0] : edge[0];
    }

    // ---- path ---------------------------------------------------------------------------------

    Point point(int i) {
        int x = cells.x(i), y = cells.y(i), z = cells.z(i);
        return new Point(x + 0.5, cells.height(i, x, y, z), z + 0.5);
    }

    /** The way found by the last {@link #explore} from its start to a cell, beginning exactly at {@code exact}. */
    NavPath path(int start, int end, Point exact) {
        int n = 1;
        for (int i = end; i != start; i = cells.parent[i]) n++;
        int[] way = new int[n];
        for (int i = end, k = n - 1; k >= 0; i = cells.parent[i], k--) way[k] = i;

        List<Point> points = new ArrayList<>();
        List<Move> moves = new ArrayList<>();
        Point first = point(start);
        // far from any floor there is no way to draw from the exact point, so begin at the floor found
        Point at = gapTo(exact, cells.x(start), cells.z(start)) > 1 ? first : new Point(exact.x(), first.y(), exact.z());
        points.add(at);
        moves.add(Move.WALK);
        int i = 0;
        if (at.flatDistance(first) > 1e-6) {
            // leave out the middle of the start cell when the way on is open from here
            int j = n > 1 ? farthest(way, 0, at, R) : 0;
            // hanging over the edge towards the next cell already: going back to the middle first would be silly
            if (j == 0 && n > 1 && cells.move[way[1]] != Move.STEP_UP && gapTo(at, cells.x(way[1]), cells.z(way[1])) == 0) j = 1;
            boolean aligned = n > 1 && cells.move[way[1]] != Move.WALK && offAxis(at, first, point(way[1])) < 0.2;
            if (j == 0 && !aligned) {
                // a fence is thinner than its cell, so one can stand partly in it: leave it straight, not along it
                Point side = new Point(first.x(), at.y(), at.z()), ahead = new Point(at.x(), at.y(), first.z());
                if (!fits(at) && fits(side) != fits(ahead)) {
                    points.add(fits(side) ? side : ahead);
                    moves.add(Move.WALK);
                }
                points.add(first);
                moves.add(Move.WALK);
            } else if (j > 0) {
                points.add(point(way[j]));
                moves.add(cells.move[way[j]]);
                i = j;
            }
        }
        while (i < n - 1) {
            int j = cells.move[way[i + 1]] == Move.WALK ? Math.max(i + 1, farthest(way, i, point(way[i]), SMOOTH_R)) : i + 1;
            points.add(point(way[j]));
            moves.add(cells.move[way[j]]);
            i = j;
        }
        return new NavPath(List.copyOf(points), List.copyOf(moves), cells.dist[end]);
    }

    private boolean fits(Point p) {
        return Terrain.sweep(p.x(), p.z(), p.x(), p.z(), R, (x, z) -> terrain.free(x, z, p.y(), p.y() + Terrain.TALL));
    }

    private static double offAxis(Point p, Point a, Point b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z(), len = Math.hypot(dx, dz);
        return Math.abs((p.x() - a.x()) * dz - (p.z() - a.z()) * dx) / len;
    }

    /** The last cell of the way that can be walked to in a straight line on level floor at no extra cost; i if none. */
    private int farthest(int[] way, int i, Point from, double r) {
        int end = i;
        float cost = 0, worst = 0;
        int best = i;
        while (end + 1 < way.length && cells.move[way[end + 1]] == Move.WALK && end - i < 64) {
            end++;
            float p = price(way[end]);
            cost += p;
            worst = Math.max(worst, p);
            Point to = point(way[end]);
            if (Math.abs(to.y() - from.y()) > 1e-3) break;
            if (level(from, to, cells.y(way[i]), r, cost + 0.3f, worst + 0.35f)) best = end;
        }
        return best;
    }

    private boolean level(Point a, Point b, int y, double r, float budget, float worst) {
        boolean open = Terrain.sweep(a.x(), a.z(), b.x(), b.z(), r, (x, z) -> {
            int i = cells.index(x, y, z);
            return i >= 0 && Math.abs(cells.height(i, x, y, z) - a.y()) < 1e-3 && price(i) <= worst;
        });
        if (!open) return false;
        double len = a.flatDistance(b);
        int steps = Math.max(1, (int) Math.round(len));
        float sum = 0;
        for (int s = 1; s <= steps; s++) {
            double t = (double) s / steps;
            sum += price(cells.index(Terrain.floor(a.x() + (b.x() - a.x()) * t), y, Terrain.floor(a.z() + (b.z() - a.z()) * t)));
        }
        return sum <= budget + 0.05 * len;
    }
}
