package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.Move;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Steering;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The judge has to be right itself: its steps are walked with the real physics, its sight is compared with fine rays. */
class OracleTest {
    /** Every move MUST counts on, taken from random caves, can really be made from a standstill. */
    @Test
    void stepsCanBeWalked() {
        Random r = new Random(3);
        int walked = 0;
        for (int seed = 2000; seed < 2060; seed++) {
            SimWorld w = Caves.make(seed);
            SimBlocks g = w.snapshot();
            Oracle o = new Oracle(g, PlanRequest.Options.DEFAULT, Set.of());
            Oracle.Field f = o.must(w.start);
            for (int n = 0; n < 40; n++) {
                int to = f.order.get(r.nextInt(f.order.size())), from = f.from[to];
                if (from < 0) continue;
                Point a = o.center(from), b = o.center(to);
                double up = b.y() - a.y();
                NavPath p = new NavPath(List.of(a, b), List.of(Move.WALK, up > 0.6 ? Move.STEP_UP : up < -0.6 ? Move.DROP : Move.WALK), 1);
                assertNull(PathCheck.check(g, p, 3), "seed " + seed);
                RefSteering s = new RefSteering();
                s.follow(p);
                SimPlayer me = new SimPlayer(a, Camera.yaw(b.x() - a.x(), b.z() - a.z()));
                me.onGround = true;
                int t = 0;
                while (s.status() == Steering.Status.MOVING && t++ < 60) {
                    Controls c = s.tick(me.state(), g, List.of(), false, 1);
                    me.tick(g, c);
                    assertNull(me.hurtBy(g), "seed " + seed + " " + a + " -> " + b);
                }
                assertEquals(Steering.Status.ARRIVED, s.status(), "seed " + seed + " " + a + " -> " + b + " got to " + me.feet());
                walked++;
            }
        }
        assertTrue(walked > 2000);
    }

    /**
     * Long straight pieces in any direction, as a smoothed path has them: the path check and a player holding W
     * straight at the end have to agree in both directions.
     */
    @Test
    void straightPiecesAgreeWithThePhysics() {
        Random r = new Random(5);
        int good = 0, bad = 0, strict = 0, lax = 0;
        StringBuilder wrong = new StringBuilder();
        for (int seed = 4000; seed < 4060; seed++) {
            SimWorld w = Caves.make(seed);
            SimBlocks g = w.snapshot();
            Oracle o = new Oracle(g, PlanRequest.Options.DEFAULT, Set.of());
            Oracle.Field f = o.must(w.start);
            for (int n = 0; n < 400; n++) {
                Point a = o.center(f.order.get(r.nextInt(f.order.size()))), b = o.center(f.order.get(r.nextInt(f.order.size())));
                double d = a.flatDistance(b);
                if (d < 1.2 || d > 7 || Math.abs(a.y() - b.y()) > 1) continue;
                String check = PathCheck.check(g, new NavPath(List.of(a, b), List.of(Move.WALK, Move.WALK), d), 1);
                SimPlayer me = new SimPlayer(a, Camera.yaw(b.x() - a.x(), b.z() - a.z()));
                // Slow, so it cannot fly over holes by luck.
                me.walkSpeed = 0.05;
                me.onGround = true;
                double fell = 0;
                boolean hurt = false, wall = false;
                for (int t = 0; t < 250 && (me.feet().flatDistance(b) > 0.1 || !me.onGround); t++) {
                    boolean go = me.feet().flatDistance(b) > 0.1;
                    if (go) me.yaw = Camera.yaw(b.x() - me.x, b.z() - me.z);
                    me.tick(g, new Controls(go, false, false, false, false, false, false, 0));
                    fell = Math.max(fell, me.landed);
                    hurt |= me.hurtBy(g) != null || me.water > 0;
                    wall |= me.collided;
                }
                boolean there = me.feet().flatDistance(b) < 0.35 && Math.abs(me.y - b.y()) < 0.6 && fell <= 1.05 && !hurt;
                if (check == null) good++;
                else bad++;
                if (check == null && !there) {
                    lax++;
                    wrong.append("seed ").append(seed).append(' ').append(PathCheck.show(a)).append(PathCheck.show(b)).append(" accepted, but got to ").append(PathCheck.show(me.feet())).append(hurt ? " hurt" : "").append(" fell ").append(fell).append('\n');
                }
                if (check != null && there && !wall) {
                    strict++;
                    wrong.append("seed ").append(seed).append(' ').append(PathCheck.show(a)).append(PathCheck.show(b)).append(" can be walked, but: ").append(check).append('\n');
                }
            }
        }
        System.out.println(good + " good and " + bad + " bad pieces, wrongly accepted " + lax + ", wrongly refused " + strict + "\n" + wrong);
        assertTrue(good > 500 && bad > 500, good + " good, " + bad + " bad");
        assertEquals(0, strict, wrong.toString());
        assertTrue(lax <= good / 100, wrong.toString());
    }

    /** Random key mashing never gets a player anywhere MAY says is impossible. */
    @Test
    void nobodyGetsWhereItIsImpossible() {
        Random r = new Random(4);
        int places = 0;
        for (int seed = 3000; seed < 3060; seed++) {
            SimWorld w = Caves.make(seed);
            SimBlocks g = w.snapshot();
            // Gap jumps and any drop are allowed here, as the masher does not know the limits.
            Oracle o = new Oracle(g, new PlanRequest.Options(4.2, 0, true, 30, 3), Set.of());
            Oracle.Field f = o.may(w.start);
            SimPlayer me = new SimPlayer(w.start, 0);
            me.onGround = true;
            Controls c = Controls.none(0);
            for (int t = 0; t < 1500; t++) {
                if (t % 15 == 0) {
                    me.yaw = r.nextInt(360) - 180;
                    c = new Controls(true, false, r.nextInt(4) == 0, r.nextInt(4) == 0, r.nextInt(3) == 0, false, false, 0);
                }
                me.tick(g, c);
                if (me.water > 0 || me.lava > 0 || me.hurtBy(g) != null) break;
                if (!me.onGround) continue;
                int x = SimBlocks.floor(me.x), z = SimBlocks.floor(me.z);
                // Only where the player could stand in the middle of the cell, which is all the search looks at.
                if (Math.hypot(me.x - x - 0.5, me.z - z - 0.5) > 0.3) continue;
                int i = g.index(x, SimBlocks.floor(me.y + 1e-6), z);
                if (i < 0 || !o.standable(x, SimBlocks.floor(me.y + 1e-6), z)) continue;
                assertTrue(f.has(i), "seed " + seed + ": reached " + me.feet() + " which the oracle calls impossible");
                places++;
            }
        }
        assertTrue(places > 5000, "only " + places);
    }

    @Test
    void sight() {
        SimWorld w = Maps.plan(4,
                "#########",
                "#S....g##",
                "#...#...#",
                "#...g...#",
                "#########");
        Point eye = new Point(1.5, Maps.FLOOR + Oracle.EYE, 1.5);
        assertTrue(Oracle.visible(w, eye, new Pos(6, Maps.FLOOR + 1, 1), 4.6, 9));
        assertFalse(Oracle.visible(w, eye, new Pos(6, Maps.FLOOR + 1, 1), 4.4, 9), "nearest point is 4.5 away");
        assertTrue(Oracle.visible(w, eye, new Pos(4, Maps.FLOOR, 3), 4.5, 9));
        Point behind = new Point(6.5, Maps.FLOOR + Oracle.EYE, 2.5);
        assertTrue(Oracle.visible(w, behind, new Pos(4, Maps.FLOOR, 3), 4.5, 9));
        assertFalse(Oracle.visible(w, new Point(4.5, Maps.FLOOR + Oracle.EYE, 1.2), new Pos(4, Maps.FLOOR + 1, 3), 4.5, 9), "behind the pillar");
    }

    @Test
    void layersAreReadFromTheBottom() {
        SimWorld w = SimWorld.ascii("###\n###", "S.g\n..E", "...\n._.");
        assertEquals(Kind.STONE, w.kind(2, 0, 1));
        assertEquals(Kind.GRAVEL, w.kind(2, 1, 0));
        assertEquals(Kind.SLAB, w.kind(1, 2, 1));
        assertEquals(new Point(0.5, 1, 0.5), w.start);
        assertEquals(new Point(2.5, 1, 1.5), w.goal);
        SimBlocks before = w.snapshot();
        w.set(2, 1, 0, Kind.AIR);
        assertEquals(Kind.GRAVEL, before.kind(2, 1, 0), "a snapshot never changes");
        assertEquals(Kind.AIR, w.snapshot().kind(2, 1, 0));
    }
}
