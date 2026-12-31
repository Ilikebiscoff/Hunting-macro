package com.nablzz.addons.flint.path;

import java.util.List;
import java.util.Set;

/**
 * One planning job.
 *
 * @param start     player's feet
 * @param gravel    gravel worth mining. May be empty (then only {@code goal} matters)
 * @param goal      somewhere to walk to when there is no gravel to pick, or null. It may be unreachable or outside the
 *                  snapshot: then plan to the reachable cell that brings us closest
 * @param keep      targets of the stand we are heading to now, so the plan does not flip between equal choices
 * @param avoid     cells to stay away from for now
 * @param obstacles players and mobs in the way (feet positions, 0.6 wide)
 */
public record PlanRequest(NavGrid grid, Point start, List<Pos> gravel, Point goal, Set<Pos> keep, Set<Pos> avoid,
                          List<Point> obstacles, Options options) {
    /**
     * @param reach     longest eye-to-block distance that counts as reachable
     * @param spread    Mining Spread stat: 100 = one more block per block mined
     * @param gapJumps  allow sprint jumps over one-block gaps
     * @param maxDrop   deepest drop in blocks
     * @param lookahead how many stands to plan one after the other (1..4)
     */
    public record Options(double reach, double spread, boolean gapJumps, int maxDrop, int lookahead) {
        public static final Options DEFAULT = new Options(4.2, 0, false, 3, 3);
    }
}
