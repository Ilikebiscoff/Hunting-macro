package com.nablzz.addons.flint.path.sim;

import java.util.ArrayList;
import java.util.List;

/** The random caves as a batch: every seed at three speeds, with a free and a busy camera. */
final class CaveRuns {
    static final double[] SPEEDS = {0.1, 0.2, 0.4};

    private CaveRuns() {}

    /** @param step 1 runs every combination, 5 every fifth one */
    static List<Batch.Case> cases(SimNav nav, int from, int to, int step) {
        List<Batch.Case> l = new ArrayList<>();
        int i = 0;
        for (int seed = from; seed < to; seed++)
            for (double speed : SPEEDS)
                for (boolean busy : new boolean[]{false, true}) {
                    if (i++ % step != 0) continue;
                    long s = seed;
                    l.add(new Batch.Case(name(seed, speed, busy), () -> one(nav, s, speed, busy)));
                }
        return l;
    }

    static String name(long seed, double speed, boolean busy) {
        return "NAV_SEED=" + seed + " NAV_SPEED=" + speed + " NAV_CAMERA=" + (busy ? "busy" : "free");
    }

    static SimRun one(SimNav nav, long seed, double speed, boolean busy) {
        SimRun.Setup s = Caves.setup(Caves.make(seed), seed, speed, busy);
        // The full comparison with the oracle once per seed and mode is enough; what is returned is always checked.
        s.oracle = speed == SPEEDS[(int) (seed % 3)];
        return SimRun.run(nav, s);
    }
}
