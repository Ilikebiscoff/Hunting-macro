package com.nablzz.addons.flint.path;

/** Entry point to the pathfinding. */
public final class Nav {
    private Nav() {}

    /** Safe to share between threads. */
    public static PathPlanner planner() {
        return new GridPlanner();
    }

    /** One per player; keeps state between ticks. */
    public static Steering steering() {
        return new PathWalker();
    }
}
