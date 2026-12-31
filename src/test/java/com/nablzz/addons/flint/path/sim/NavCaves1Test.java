package com.nablzz.addons.flint.path.sim;

import org.junit.jupiter.api.Test;

/** The mod's own planner and steering in caves 1 to 500, at three speeds, camera free and busy. */
class NavCaves1Test {
    @Test
    void caves() throws Exception {
        Batch.run("nav caves 1 to 500", CaveRuns.cases(SimNav.real(), 1, 501, 1)).check();
    }
}
