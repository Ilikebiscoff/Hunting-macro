package com.nablzz.addons.flint.path.sim;

/** What can go wrong. Every fault the harness reports is one of these, so self tests can ask for the exact one. */
public enum Fault {
    // plans
    PATH_INVALID, PATH_BROKEN_UP, PATH_TOO_LONG, TARGET_UNSEEN, TARGET_UNKNOWN, MISSED_STAND, IMPOSSIBLE_STAND, MISSED_GOAL, WRONG_COMPLETE, NOT_REPEATABLE, SLOW_PLAN, EXCEPTION,
    // walking
    FELL, HURT, FLUID, STUCK, CIRCLING, NOT_THERE, FLICKER, YAW_JUMP, SPRINT_KEY, BACKWARDS, BLIND_ARRIVAL, REPLAN_STORM;

    /** Ugly but not dangerous: tolerated in a few of many random caves. */
    public boolean style() {
        return this == FLICKER || this == YAW_JUMP || this == BACKWARDS || this == BLIND_ARRIVAL;
    }

    public record Found(Fault fault, int tick, String text) {
        @Override
        public String toString() {
            return fault + (tick >= 0 ? " at tick " + tick : "") + ": " + text;
        }
    }
}
