package com.nablzz.addons.flint.path;

/** Finds where to mine and how to walk there. Called on a background thread; must not keep state between calls that depends on timing. */
public interface PathPlanner {
    PlanResult plan(PlanRequest request);
}
