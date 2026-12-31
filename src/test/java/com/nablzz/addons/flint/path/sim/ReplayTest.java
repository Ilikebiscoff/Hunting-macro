package com.nablzz.addons.flint.path.sim;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * One cave again, with a picture of the way walked. The reports print the settings to copy, for example:
 * <pre>NAV_SEED=17 NAV_SPEED=0.4 NAV_CAMERA=busy gradle test --tests '*ReplayTest' --rerun</pre>
 * NAV_WHO=reference runs the harness's own planner and steering, NAV_TRACE=1 adds a line for every tick.
 */
@EnabledIfEnvironmentVariable(named = "NAV_SEED", matches = "\\d+")
class ReplayTest {
    @Test
    void replay() throws Exception {
        long seed = Long.parseLong(System.getenv("NAV_SEED"));
        double speed = Double.parseDouble(env("NAV_SPEED", "0.1"));
        boolean busy = env("NAV_CAMERA", "free").equals("busy");
        SimNav nav = env("NAV_WHO", "nav").equals("reference") ? SimNav.reference() : SimNav.real();
        SimRun.Setup s = Caves.setup(Caves.make(seed), seed, speed, busy);
        s.oracle = speed == CaveRuns.SPEEDS[(int) (seed % 3)];
        s.trace = System.getenv("NAV_TRACE") != null;
        SimRun r = SimRun.run(nav, s);
        String text = CaveRuns.name(seed, speed, busy) + (s.mine ? ", mining\n" : ", walking to the goal\n") + r.faults + "\n" + r.numbers() + "\n" + r.picture() + r.traced;
        Path f = Path.of("build", "nav-report", "replay.txt");
        Files.createDirectories(f.getParent());
        Files.writeString(f, text);
        System.out.println(text);
        assertTrue(r.ok(), text);
    }

    private static String env(String name, String or) {
        String v = System.getenv(name);
        return v == null || v.isEmpty() ? or : v;
    }
}
