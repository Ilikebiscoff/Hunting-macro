package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * The changing world: blocks can be set and mined, and gravel falls. {@link #snapshot()} gives what the mod would hand
 * to the planner: a copy that never changes.
 */
public final class SimWorld extends SimBlocks {
    /** A gravel block on its way down. Like in the game nothing collides with it until it lands. */
    private static final class Falling {
        final int x, z;
        double y, vy;

        Falling(int x, double y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private record Pending(Pos pos, long at) {}

    private final List<Falling> falling = new ArrayList<>();
    private final List<Pending> pending = new ArrayList<>();
    private long time;
    private SimBlocks last;
    /** Marked with S and E in the ASCII map, feet in the middle of the cell. */
    public Point start, goal;

    public SimWorld(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, Kind fill) {
        super(minX, minY, minZ, sizeX, sizeY, sizeZ, new byte[sizeX * sizeY * sizeZ]);
        java.util.Arrays.fill(cells, (byte) fill.ordinal());
    }

    /**
     * Builds a world from layers, the lowest first. In a layer each line is one z (growing downwards) and each
     * character one x (growing to the right), see {@link Kind#symbol}. S marks the start and E the goal.
     */
    public static SimWorld ascii(String... layers) {
        int w = 0, d = 0;
        for (String l : layers) {
            String[] rows = l.split("\n");
            d = Math.max(d, rows.length);
            for (String r : rows) w = Math.max(w, r.length());
        }
        SimWorld s = new SimWorld(0, 0, 0, w, layers.length, d, Kind.AIR);
        for (int y = 0; y < layers.length; y++) {
            String[] rows = layers[y].split("\n");
            for (int z = 0; z < rows.length; z++)
                for (int x = 0; x < rows[z].length(); x++) {
                    char c = rows[z].charAt(x);
                    s.cells[s.index(x, y, z)] = (byte) Kind.of(c).ordinal();
                    if (c == 'S') s.start = new Point(x + 0.5, y, z + 0.5);
                    if (c == 'E') s.goal = new Point(x + 0.5, y, z + 0.5);
                }
        }
        return s;
    }

    public SimWorld copy() {
        SimWorld w = new SimWorld(minX, minY, minZ, sizeX, sizeY, sizeZ, Kind.AIR);
        System.arraycopy(cells, 0, w.cells, 0, cells.length);
        w.start = start;
        w.goal = goal;
        return w;
    }

    public SimBlocks snapshot() {
        if (last == null) last = new SimBlocks(minX, minY, minZ, sizeX, sizeY, sizeZ, cells.clone());
        return last;
    }

    /** Only the blocks up to {@code rx} (sideways) and {@code ry} (up and down) away; the rest is unknown. */
    public SimBlocks snapshot(Pos c, int rx, int ry) {
        int x0 = Math.max(minX, c.x() - rx), x1 = Math.min(minX + sizeX, c.x() + rx + 1);
        int y0 = Math.max(minY, c.y() - ry), y1 = Math.min(minY + sizeY, c.y() + ry + 1);
        int z0 = Math.max(minZ, c.z() - rx), z1 = Math.min(minZ + sizeZ, c.z() + rx + 1);
        SimBlocks s = new SimBlocks(x0, y0, z0, x1 - x0, y1 - y0, z1 - z0, new byte[(x1 - x0) * (y1 - y0) * (z1 - z0)]);
        for (int y = y0; y < y1; y++)
            for (int z = z0; z < z1; z++)
                for (int x = x0; x < x1; x++) s.cells[s.index(x, y, z)] = cells[index(x, y, z)];
        return s;
    }

    /** Sets a block as the game would: gravel here or just above gets a fall check two ticks later. */
    public void set(int x, int y, int z, Kind k) {
        put(x, y, z, k);
        schedule(x, y, z);
        schedule(x, y + 1, z);
    }

    /** Sets a block with no consequences, for building maps. */
    public void put(int x, int y, int z, Kind k) {
        int i = index(x, y, z);
        if (i < 0) return;
        cells[i] = (byte) k.ordinal();
        last = null;
    }

    public void fill(int x0, int y0, int z0, int x1, int y1, int z1, Kind k) {
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) put(x, y, z, k);
    }

    private void schedule(int x, int y, int z) {
        if (kind(x, y, z) == Kind.GRAVEL) pending.add(new Pending(new Pos(x, y, z), time + 2));
    }

    public void tick() {
        time++;
        List<Pos> due = new ArrayList<>();
        pending.removeIf(p -> p.at <= time && due.add(p.pos));
        for (Pos p : due) {
            if (kind(p) == Kind.GRAVEL && inside(p.x(), p.y() - 1, p.z()) && kind(p.x(), p.y() - 1, p.z()).replaceable()) {
                set(p.x(), p.y(), p.z(), Kind.AIR);
                falling.add(new Falling(p.x(), p.y(), p.z()));
            }
        }
        for (Iterator<Falling> it = falling.iterator(); it.hasNext(); ) {
            Falling f = it.next();
            f.vy -= 0.04;
            double to = f.y + f.vy;
            int cell = floor(f.y - 1e-6);
            boolean landed = false;
            while (cell >= floor(to)) {
                double[][] s = shape(f.x, cell, f.z);
                if (s.length > 0) {
                    double top = 0;
                    for (double[] b : s) top = Math.max(top, b[4]);
                    if (cell + top <= f.y + 1e-6 && cell + top >= to) {
                        to = cell + top;
                        landed = true;
                        break;
                    }
                }
                cell--;
            }
            f.y = to;
            f.vy *= 0.98;
            if (landed) {
                it.remove();
                int y = floor(f.y + 1e-6);
                // On a slab or fence it breaks instead of turning back into a block.
                if (kind(f.x, y, f.z).replaceable()) set(f.x, y, f.z, Kind.GRAVEL);
            }
        }
    }

    public boolean settled() {
        return falling.isEmpty() && pending.isEmpty();
    }

    /** Lets every loose gravel block drop right away, for building maps. */
    public void settle() {
        for (int x = minX; x < minX + sizeX; x++)
            for (int z = minZ; z < minZ + sizeZ; z++) {
                int to = minY;
                for (int y = minY; y < minY + sizeY; y++) {
                    Kind k = kind(x, y, z);
                    if (k == Kind.GRAVEL) {
                        if (to < y) {
                            put(x, y, z, Kind.AIR);
                            if (kind(x, to - 1, z).top == 1.0 || to == minY) put(x, to, z, Kind.GRAVEL);
                            else to--;
                        }
                        to++;
                    } else if (!k.replaceable()) to = y + 1;
                }
            }
    }

    public List<Pos> gravel() {
        List<Pos> l = new ArrayList<>();
        byte g = (byte) Kind.GRAVEL.ordinal();
        for (int i = 0; i < cells.length; i++)
            if (cells[i] == g) l.add(new Pos(minX + i % sizeX, minY + i / (sizeX * sizeZ), minZ + i / sizeX % sizeZ));
        return l;
    }
}
