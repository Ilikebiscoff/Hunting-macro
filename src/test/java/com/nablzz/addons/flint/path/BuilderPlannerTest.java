package com.nablzz.addons.flint.path;

import com.nablzz.addons.flint.path.sim.Kind;
import com.nablzz.addons.flint.path.sim.SimWorld;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Choices of the planner on small worlds: a floor of stone at height 4, so feet are at 5. */
class BuilderPlannerTest {
    private static final PlanRequest.Options OPTIONS = PlanRequest.Options.DEFAULT;

    static SimWorld flat(int x, int z) {
        SimWorld w = new SimWorld(0, 0, 0, x, 14, z, Kind.STONE);
        w.fill(1, 5, 1, x - 2, 9, z - 2, Kind.AIR);
        return w;
    }

    static NavPath walk(SimWorld w, Point from, Point to, Set<Pos> avoid, List<Point> others) {
        PlanResult r = Nav.planner().plan(new PlanRequest(w.snapshot(), from, List.of(), to, Set.of(), avoid, others, OPTIONS));
        assertTrue(r.complete(), r.stats());
        return r.toGoal();
    }

    private static PlanResult mine(SimWorld w, Point from, Set<Pos> keep) {
        return Nav.planner().plan(new PlanRequest(w.snapshot(), from, w.gravel(), null, keep, Set.of(), List.of(), OPTIONS));
    }

    /** Whether the middle of the player passes over this column. */
    private static boolean crosses(NavPath p, int x, int z) {
        for (int i = 1; i < p.points().size(); i++) {
            Point a = p.points().get(i - 1), b = p.points().get(i);
            for (double t = 0; t <= 1; t += 0.01)
                if (Terrain.floor(a.x() + (b.x() - a.x()) * t) == x && Terrain.floor(a.z() + (b.z() - a.z()) * t) == z) return true;
        }
        return false;
    }

    @Test
    void walksAroundLooseGravel() {
        SimWorld w = flat(20, 8);
        // a floor of gravel over a hollow, and gravel hanging from the ceiling
        w.fill(9, 4, 1, 9, 4, 5, Kind.GRAVEL);
        w.fill(9, 3, 1, 9, 3, 5, Kind.AIR);
        w.fill(13, 9, 2, 13, 9, 6, Kind.GRAVEL);
        NavPath p = walk(w, new Point(2.5, 5, 3.5), new Point(17.5, 5, 3.5), Set.of(), List.of());
        assertTrue(crosses(p, 9, 6), "walks over loose gravel: " + p);
        assertTrue(crosses(p, 13, 1), "walks under loose gravel: " + p);
    }

    @Test
    void crossesLooseGravelWhenThereIsNoOtherWay() {
        SimWorld w = flat(20, 5);
        w.fill(9, 4, 1, 9, 4, 3, Kind.GRAVEL);
        w.fill(9, 3, 1, 9, 3, 3, Kind.AIR);
        walk(w, new Point(2.5, 5, 2.5), new Point(17.5, 5, 2.5), Set.of(), List.of());
    }

    @Test
    void goesAroundPlayersButNotAtAnyPrice() {
        Point from = new Point(2.5, 5, 3.5), to = new Point(17.5, 5, 3.5), other = new Point(10.5, 5, 3.5);
        assertFalse(crosses(walk(flat(20, 9), from, to, Set.of(), List.of(other)), 10, 3));
        // in a tunnel one block wide the other one has to be passed
        walk(flat(20, 3), new Point(2.5, 5, 1.5), new Point(17.5, 5, 1.5), Set.of(), List.of(new Point(10.5, 5, 1.5)));
    }

    @Test
    void slabBesideADiagonalNeedsRoomAbove() {
        SimWorld w = flat(6, 6);
        w.fill(1, 7, 1, 4, 9, 4, Kind.STONE);
        w.put(3, 5, 2, Kind.SLAB);
        w.fill(2, 5, 3, 2, 6, 3, Kind.STONE);
        // cutting the corner over the slab would push the head into the ceiling, so it takes the long way round
        NavPath p = walk(w, new Point(3.5, 5, 3.5), new Point(2.5, 5, 2.5), Set.of(), List.of());
        assertTrue(p.points().stream().anyMatch(q -> q.block().z() == 1), "cuts the corner: " + p);
    }

    @Test
    void neverJumpsOutOfACobweb() {
        SimWorld w = flat(9, 3);
        w.fill(4, 5, 1, 7, 5, 1, Kind.STONE);
        Point from = new Point(3.5, 5, 1.5), to = new Point(6.5, 6, 1.5);
        assertTrue(walk(w, from, to, Set.of(), List.of()).moves().contains(Move.STEP_UP));
        w.put(3, 5, 1, Kind.COBWEB);
        assertFalse(Nav.planner().plan(new PlanRequest(w.snapshot(), from, List.of(), to, Set.of(), Set.of(), List.of(), OPTIONS)).complete());
    }

    @Test
    void cobwebHidesGravel() {
        SimWorld w = flat(9, 3);
        w.put(7, 6, 1, Kind.GRAVEL);
        assertFalse(mine(w, new Point(4.5, 5, 1.5), Set.of()).stands().isEmpty());
        w.fill(6, 5, 1, 6, 9, 1, Kind.COBWEB);
        w.fill(7, 7, 1, 7, 9, 1, Kind.STONE);
        w.put(7, 5, 1, Kind.STONE);
        assertTrue(mine(w, new Point(4.5, 5, 1.5), Set.of()).stands().stream().allMatch(s -> s.feet().x() == 6));
    }

    @Test
    void staysWhereItSeesGravelAlready() {
        SimWorld w = flat(9, 9);
        w.put(7, 6, 4, Kind.GRAVEL);
        Point at = new Point(4.75, 5, 4.2);
        Stand s = mine(w, at, Set.of()).stands().get(0);
        assertEquals(List.of(at), s.path().points());
    }

    @Test
    void takesTurnsWithoutCountingTwiceAndGoesOneWay() {
        SimWorld w = flat(60, 5);
        for (int x = 2; x < 58; x += 3) w.fill(x, 5, 1, x, 6, 1, Kind.GRAVEL);
        PlanResult first = mine(w, new Point(30.5, 5, 3.5), Set.of());
        // on the way to the next stand the plan goes on in the direction it had
        Stand next = first.stands().get(1);
        List<Point> way = next.path().points();
        Point between = new Point((way.get(0).x() + next.path().end().x()) / 2, 5, 3.5);
        double dir = Math.signum(next.path().end().x() - way.get(0).x());
        first.stands().get(0).targets().forEach(t -> w.put(t.x(), t.y(), t.z(), Kind.AIR));
        PlanResult r = mine(w, between, new HashSet<>(next.targets()));
        Set<Pos> seen = new HashSet<>();
        Point at = between;
        assertEquals(3, r.stands().size());
        for (Stand s : r.stands()) {
            for (Pos t : s.targets()) assertTrue(seen.add(t), "counted twice: " + t);
            assertTrue(s.path().points().get(0).distance(at) < 0.3);
            at = s.path().end();
            assertTrue((at.x() - between.x()) * dir > -0.6, "turned back: " + r.stats());
        }
    }

    @Test
    void noPathWhenAlreadyAsCloseAsPossible() {
        SimWorld w = flat(12, 5);
        w.fill(6, 5, 1, 6, 9, 3, Kind.STONE);
        PlanResult far = Nav.planner().plan(new PlanRequest(w.snapshot(), new Point(2.5, 5, 2.5), List.of(), new Point(9.5, 5, 2.5), Set.of(), Set.of(), List.of(), OPTIONS));
        assertFalse(far.complete());
        assertEquals(5, far.toGoal().end().block().x());
        PlanResult there = Nav.planner().plan(new PlanRequest(w.snapshot(), far.toGoal().end(), List.of(), new Point(9.5, 5, 2.5), Set.of(), Set.of(), List.of(), OPTIONS));
        assertNull(there.toGoal());
    }

    @Test
    void headsForUnknownLandAndNotIntoAPocket() {
        // the way on is at the left; the pocket points straight at the goal
        SimWorld w = new SimWorld(0, 0, 0, 20, 14, 12, Kind.STONE);
        w.fill(4, 5, 5, 15, 7, 5, Kind.AIR);
        w.fill(4, 5, 5, 4, 7, 11, Kind.AIR);
        w.fill(4, 5, 11, 16, 7, 11, Kind.AIR);
        w.fill(16, 5, 11, 16, 7, 11, Kind.AIR);
        PlanResult r = Nav.planner().plan(new PlanRequest(w.snapshot(), new Point(8.5, 5, 5.5), List.of(), new Point(60.5, 5, 5.5), Set.of(), Set.of(), List.of(), OPTIONS));
        assertEquals(11, r.toGoal().end().block().z(), r.stats());
    }

    @Test
    void freshPlannerSaysTheSameAsAUsedOne() {
        SimWorld w = new SimWorld(0, 0, 0, 90, 40, 90, Kind.STONE);
        Random r = new Random(5);
        w.fill(1, 5, 1, 88, 36, 88, Kind.AIR);
        for (int i = 0; i < 400; i++) w.put(1 + r.nextInt(88), 5 + r.nextInt(4), 1 + r.nextInt(88), Kind.GRAVEL);
        List<Pos> gravel = new ArrayList<>(w.gravel());
        Collections.shuffle(gravel, r);
        PathPlanner used = Nav.planner();
        for (int i = 0; i < 160; i++) {
            // the memory of a fresh planner grows while it works, with each amount of gravel at another moment
            Point at = new Point(2.5 + r.nextInt(85), 5, 2.5 + r.nextInt(85));
            PlanRequest q = new PlanRequest(w.snapshot(), at, gravel.subList(0, 1 + i / 2), null, Set.of(), Set.of(), List.of(), OPTIONS);
            assertEquals(used.plan(q).stands(), Nav.planner().plan(q).stands(), "from " + at);
        }
    }
}
