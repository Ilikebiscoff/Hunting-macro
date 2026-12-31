package com.nablzz.addons.flint.path.sim;

import org.junit.jupiter.api.Test;

/** The mod's own planner and steering in caves 501 to 1000, at three speeds, camera free and busy. */
class NavCaves2Test {
    @Test
    void caves() throws Exception {
        Batch.run("nav caves 501 to 1000", CaveRuns.cases(SimNav.real(), 501, 1001, 1)).check();
    }
}
