package com.nablzz.addons.flint.path;

import java.util.List;

/**
 * @param stands   stands to visit in order, each path starting where the one before ended. Empty when no gravel is reachable
 * @param toGoal   way to the goal, or null when there was no goal, no way at all, or stands were found
 * @param complete true when {@code toGoal} really ends at the goal
 * @param stats    one line for the dev report
 */
public record PlanResult(List<Stand> stands, NavPath toGoal, boolean complete, String stats) {}
