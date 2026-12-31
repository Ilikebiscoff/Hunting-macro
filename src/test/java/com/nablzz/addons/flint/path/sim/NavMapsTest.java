package com.nablzz.addons.flint.path.sim;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mod's own planner and steering on every hand-made map; one test per map, speed and camera. */
class NavMapsTest {
    @TestFactory
    List<DynamicTest> maps() {
        SimNav nav = SimNav.real();
        List<DynamicTest> l = new ArrayList<>();
        for (Batch.Case c : Maps.cases(nav)) l.add(DynamicTest.dynamicTest(c.name(), () -> {
            SimRun r = c.run().call();
            assertTrue(r.ok(), r.faults + "\n" + r.numbers() + "\n" + r.picture());
        }));
        return l;
    }

    /** Never fails, only writes the numbers of all maps to build/nav-report/nav-maps.txt. */
    @Test
    void numbers() throws Exception {
        Batch.run("nav maps", Maps.cases(SimNav.real()));
    }
}
