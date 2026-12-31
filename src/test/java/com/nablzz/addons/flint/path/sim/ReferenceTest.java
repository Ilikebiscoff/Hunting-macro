package com.nablzz.addons.flint.path.sim;

import org.junit.jupiter.api.Test;

/** The harness's own planner and steering have to pass, else the limits or the caves are unfair. */
class ReferenceTest extends ContractChecks {
    @Override
    SimNav nav() {
        return SimNav.reference();
    }

    @Test
    void maps() throws Exception {
        Batch.run("reference maps", Maps.cases(SimNav.reference())).check();
    }

    @Test
    void caves() throws Exception {
        Batch.run("reference caves", CaveRuns.cases(SimNav.reference(), 1, 1001, 11)).check();
    }
}
