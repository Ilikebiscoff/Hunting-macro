package com.nablzz.addons.flint.path;

import java.util.List;

/** {@link PathPlanner} for block worlds. All work memory is per thread; the result depends on the request only. */
final class GridPlanner implements PathPlanner {
    private final ThreadLocal<Search> search = ThreadLocal.withInitial(Search::new);

    @Override
    public PlanResult plan(PlanRequest q) {
        long t0 = System.nanoTime();
        Search s = search.get();
        s.begin(q);
        int start = s.locate(q.start());
        if (start < 0) return new PlanResult(List.of(), null, false, "no floor near the start");

        List<Stand> stands = new StandFinder(s, q).find(start);
        NavPath toGoal = null;
        boolean complete = false;
        if (stands.isEmpty() && q.goal() != null) {
            int goal = s.locateGoal(q.goal());
            int end = s.towards(start, goal, q.goal());
            complete = end == goal;
            // already as close as one can get: a path to here would only be asked for again and again
            toGoal = end == start && !complete ? null : s.path(start, end, q.start());
        }
        return new PlanResult(stands, toGoal, complete, stats(s, q, stands, toGoal, complete, t0));
    }

    private static String stats(Search s, PlanRequest q, List<Stand> stands, NavPath toGoal, boolean complete, long t0) {
        var b = new StringBuilder();
        b.append(String.format("%.1f ms, %d nodes, %d looks, %d gravel", (System.nanoTime() - t0) / 1e6, s.expanded,
                s.looks, q.gravel().size()));
        for (Stand t : stands) {
            b.append(String.format(" | %d at %d %d %d, cost %.1f, score %.2f", t.targets().size(), t.feet().x(),
                    t.feet().y(), t.feet().z(), t.path().cost(), t.score()));
        }
        if (toGoal != null) b.append(String.format(" | goal%s, cost %.1f", complete ? "" : " (partly)", toGoal.cost()));
        return b.toString();
    }
}
