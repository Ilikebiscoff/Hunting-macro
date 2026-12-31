package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.PathPlanner;
import com.nablzz.addons.flint.path.Steering;
import org.junit.jupiter.api.Assumptions;

import java.util.function.Supplier;

/** A planner and the matching steering under test. The real ones are found by name, so this compiles without them. */
public record SimNav(String name, PathPlanner planner, Supplier<Steering> steering) {
    private static final String REAL = "com.nablzz.addons.flint.path.Nav";

    /** The mod's own. Skips the calling test when it is not there yet. */
    public static SimNav real() {
        Class<?> c;
        try {
            c = Class.forName(REAL);
        } catch (ClassNotFoundException e) {
            Assumptions.abort(REAL + " does not exist yet, so there is nothing to test. Merge the planner into this branch.");
            return null;
        }
        try {
            var planner = c.getMethod("planner");
            var steering = c.getMethod("steering");
            // The mod plans on one thread; here every thread gets its own planner, if planner() makes new ones.
            ThreadLocal<PathPlanner> own = ThreadLocal.withInitial(() -> {
                try {
                    return (PathPlanner) planner.invoke(null);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(REAL + ".planner() failed", e);
                }
            });
            return new SimNav("nav", q -> own.get().plan(q), () -> {
                try {
                    return (Steering) steering.invoke(null);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(REAL + ".steering() failed", e);
                }
            });
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(REAL + " needs public static planner() and steering()", e);
        }
    }

    /** The simple one of this harness, to prove that the maps can be solved and the limits are fair. */
    public static SimNav reference() {
        return new SimNav("reference", new RefPlanner(), RefSteering::new);
    }

    public SimNav with(PathPlanner p) {
        return new SimNav(p.getClass().getSimpleName(), p, steering);
    }

    public SimNav with(Supplier<Steering> s) {
        return new SimNav(s.get().getClass().getSimpleName(), planner, s);
    }
}
