package com.nablzz.addons.flint.logic;

import com.nablzz.addons.flint.path.Pos;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Mining Spread: every 100 breaks one more block next to the mined one, the rest is a chance of another. Blocks touching
 * the mined one go first, then blocks touching those. Blocks below the feet are left alone unless we look down.
 */
public final class Spread {
    private Spread() {}

    private static final int[][] SIDES = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};

    /** Average number of blocks one mined block removes. */
    public static double blocksPerBreak(double spread) {
        return 1 + Math.max(0, spread) / 100;
    }

    /** Gravel blocks touching {@code p}. */
    public static int neighbours(Pos p, Predicate<Pos> gravel) {
        int n = 0;
        for (int[] d : SIDES) if (gravel.test(p.offset(d[0], d[1], d[2]))) n++;
        return n;
    }

    /** The blocks that are sure to go together with {@code mined} (which is not in the result). */
    public static Set<Pos> expected(Pos mined, double spread, Predicate<Pos> gravel, int feetY, boolean lookingDown) {
        int left = (int) (Math.max(0, spread) / 100);
        Set<Pos> out = new LinkedHashSet<>();
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        queue.add(mined);
        while (!queue.isEmpty() && out.size() < left) {
            Pos p = queue.poll();
            for (int[] d : SIDES) {
                Pos q = p.offset(d[0], d[1], d[2]);
                if (q.equals(mined) || out.contains(q) || !gravel.test(q)) continue;
                if (q.y() < feetY && !lookingDown) continue;
                out.add(q);
                queue.add(q);
                if (out.size() >= left) break;
            }
        }
        return out;
    }
}
