package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.PlanRequest;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The hand-made situations. Each has to be mastered at every speed and with a free and a busy camera. */
final class Maps {
    static final int FLOOR = 10;
    static final Map<String, Supplier<SimRun.Setup>> ALL = new LinkedHashMap<>();

    static {
        ALL.put("straight tunnel", () -> goal(plan(4,
                "##############################################",
                "#S..........................................E#",
                "#............................................#",
                "#............................................#",
                "##############################################")));
        ALL.put("one wide and two high", () -> goal(plan(2,
                "########################",
                "#S.......###############",
                "########.###############",
                "########.########......#",
                "########.########.####.#",
                "########..........####.#",
                "#####################..#",
                "#####################.##",
                "#####################.E#",
                "########################")));
        ALL.put("corners at speed", () -> goal(plan(4,
                "################################",
                "#S.......#.......#.......#.....#",
                "#........#.......#.......#.....#",
                "#######..#..###..#..###..#..#..#",
                "#######..#..###..#..###..#..#..#",
                "#######..#..###..#..###..#..#..#",
                "#######.....###.....###.....#..#",
                "#######.....###.....###.....#.E#",
                "################################")));
        ALL.put("corners over a drop", () -> goal(plan(4,
                "################################",
                "#S.......#                     #",
                "#........#                     #",
                "#     ...#                     #",
                "#     ............ .........   #",
                "#     ....................... #",
                "#            ..    ..      ... #",
                "#            ..    ..      ..E #",
                "################################")));
        ALL.put("ledge beside a drop", () -> goal(plan(4,
                "##############################",
                "#S.........................  #",
                "#.........................   #",
                "#                        .   #",
                "#                       ..   #",
                "#                       ..   #",
                "#     ....................   #",
                "#     ...................    #",
                "#     ..                     #",
                "#     .......................#",
                "#      ....................E.#",
                "##############################")));
        ALL.put("one wide bridge", () -> goal(plan(4,
                "########################",
                "#S.                   ##",
                "#...........          ##",
                "#..        .          ##",
                "#          .          ##",
                "#          .......... ##",
                "#                   ...#",
                "#                   .E.#",
                "########################")));
        ALL.put("stairs up and down", () -> goal(stairs(false)));
        ALL.put("stairs of blocks", () -> goal(stairs(true)));
        ALL.put("hills", () -> goal(plan(9,
                "##############################",
                "#S..11223344554433221100112233",
                "#...11223344554433221100112233",
                "#...112233445544332211001122E3",
                "##############################")));
        ALL.put("drops of three", () -> goal(plan(12,
                "######################",
                "#S9999966663333...3..#",
                "#99999966663333......#",
                "#999999666633330....E#",
                "######################")));
        ALL.put("slabs", () -> goal(plan(4,
                "############################",
                "#S.__.__.1_.._11_..______.E#",
                "#..__.__.1_.._11_..______..#",
                "############################")));
        ALL.put("detour around a gap", () -> goal(plan(4,
                "############################",
                "#S........... .............#",
                "#............ ............E#",
                "#............ .............#",
                "#..######.... ....#######..#",
                "#..######.... ....#######..#",
                "#..#####################...#",
                "#..........................#",
                "############################")));
        ALL.put("gap jump", () -> {
            SimRun.Setup s = goal(plan(5,
                    "##########################",
                    "#S.......... ............#",
                    "#........... ...........E#",
                    "#........... ............#",
                    "##########################"));
            s.options = new PlanRequest.Options(4.2, 0, true, 3, 3);
            return s;
        });
        ALL.put("water channel", () -> goal(plan(4,
                "############################",
                "#S.........~~~.............#",
                "#..........~~~............E#",
                "#..........~~~.............#",
                "#..........~~~.............#",
                "#..........................#",
                "#..........................#",
                "#..........................#",
                "#..........~~~.............#",
                "############################")));
        ALL.put("lava edge", () -> goal(plan(4,
                "############################",
                "#S........LLLLLL...........#",
                "#.........LLLLLL...........#",
                "#....LL...LLLLLL.....LL....#",
                "#....LL.........LLL..LL....#",
                "#....LL.........LLL..LL....#",
                "#LLLLLL..............LL....#",
                "#LLLLLL..............LL...E#",
                "#LLLLLLLLLL................#",
                "#LLLLLLLLLL................#",
                "#LLLLLLLLLLLLLLLL..........#",
                "############################")));
        ALL.put("cactus and magma", () -> goal(plan(4,
                "############################",
                "#S....m........c...........#",
                "#.....m....................#",
                "#................mm........#",
                "#..........c.....mm...c....#",
                "#..........................#",
                "#..........................#",
                "#.....m....................#",
                "#.....m........cc.........E#",
                "############################")));
        ALL.put("dead ends", () -> goal(plan(4,
                "############################",
                "#..........#...............#",
                "#..#######.#..##########...#",
                "#..#.....#.#..#........#...#",
                "#..#.S...#.#..#..####..#...#",
                "#..#.....#.#..#..#..#..#...#",
                "#..###.###.#..#..#..#..##.##",
                "#........#.#..#..#E.#......#",
                "#........#.#..#..##.########",
                "##########.#..#............#",
                "#.............#######......#",
                "############################")));
        ALL.put("low ceiling over a step", () -> {
            SimWorld w = plan(4,
                    "########################",
                    "#S.......1111..........#",
                    "#........1111..........#",
                    "#........1111.........E#",
                    "#..#################...#",
                    "#......................#",
                    "#......................#",
                    "########################");
            // Two high over the raised part and before it: the step cannot be jumped.
            w.fill(5, FLOOR + 2, 1, 14, FLOOR + 3, 3, Kind.STONE);
            return goal(w);
        });
        ALL.put("fence with an opening", () -> goal(plan(4,
                "########################",
                "#S.......f.............#",
                "#........f.............#",
                "#........f............E#",
                "#........f.............#",
                "#......................#",
                "#........f.............#",
                "########################")));
        ALL.put("cobwebs and soul sand", () -> goal(plan(4,
                "########################",
                "#S.......www.sss.......#",
                "#........www.sss.......#",
                "#........www.sss......E#",
                "#......................#",
                "#......................#",
                "########################")));
        ALL.put("levels above each other", () -> goal(tower()));
        ALL.put("loop tunnel", () -> goal(loop()));
        ALL.put("loop tunnel, mining", () -> {
            SimRun.Setup s = mining(loop(), 6);
            s.maxTicks = 2400;
            return s;
        });
        ALL.put("gravel blocks the only way", () -> {
            SimRun.Setup s = mining(plan(4,
                    "########################",
                    "#S........g............#",
                    "#.........g............#",
                    "#.........gg..........E#",
                    "########################"), 99);
            s.mustArrive = true;
            return s;
        });
        ALL.put("gravel falls into the way", () -> {
            SimWorld w = plan(4,
                    "##############################",
                    "#S...........................#",
                    "#............................#",
                    "#...........................E#",
                    "#.........##########.........#",
                    "#.........##########.........#",
                    "#............................#",
                    "#............................#",
                    "##############################");
            // Gravel over a thin stone roof; the roof goes away when the player is close.
            w.fill(12, FLOOR + 4, 1, 14, FLOOR + 4, 3, Kind.STONE);
            w.fill(12, FLOOR + 5, 1, 14, FLOOR + 7, 3, Kind.GRAVEL);
            SimRun.Setup s = goal(w);
            s.events = List.of(new SimRun.Event(16, x -> {
                for (int a = 12; a <= 14; a++) for (int b = 1; b <= 3; b++) x.set(a, FLOOR + 4, b, Kind.AIR);
            }));
            return s;
        });
        ALL.put("a block appears in the way", () -> {
            SimRun.Setup s = goal(plan(4,
                    "##############################",
                    "#S...........................#",
                    "#............................#",
                    "#...........................E#",
                    "##############################"));
            s.events = List.of(new SimRun.Event(10, x -> x.fill(11, FLOOR, 1, 11, FLOOR + 1, 2, Kind.STONE)), new SimRun.Event(25, x -> x.fill(20, FLOOR, 2, 20, FLOOR + 1, 3, Kind.STONE)));
            return s;
        });
        ALL.put("floor of gravel is mined away", () -> {
            SimWorld w = plan(4,
                    "##############################",
                    "#S...........................#",
                    "#............................#",
                    "#............................#",
                    "#...........................E#",
                    "##############################");
            w.fill(8, FLOOR - 1, 1, 20, FLOOR - 1, 4, Kind.GRAVEL);
            w.fill(8, 2, 1, 20, FLOOR - 2, 4, Kind.AIR);
            // Hanging gravel stays up until something next to it changes.
            SimRun.Setup s = goal(w);
            s.events = List.of(new SimRun.Event(8, x -> x.fill(12, FLOOR - 1, 1, 13, FLOOR - 1, 3, Kind.AIR)));
            return s;
        });
        ALL.put("mining in a hall", () -> mining(plan(5,
                "##############################",
                "#gggg.....................ggg#",
                "#gg........................gg#",
                "#g..........................g#",
                "#............................#",
                "#..............S.............#",
                "#............................#",
                "#g..........gg...............#",
                "#gg.........gg............ggg#",
                "#gggg................ggggggg##",
                "##############################"), 5));
        ALL.put("mining in a narrow passage", () -> mining(plan(2,
                "####################",
                "#S....gg############",
                "#####.##############",
                "#####.....g#########",
                "#########..#########",
                "#########.......gg##",
                "####################"), 3));
        ALL.put("mining from a ledge", () -> mining(plan(5,
                "########################",
                "#      ggggggggg       #",
                "#      ggggggggg       #",
                "#S.....................#",
                "#......................#",
                "#                      #",
                "########################"), 3));
        ALL.put("start in the air", () -> {
            SimRun.Setup s = goal(open());
            s.start = new Point(s.start.x(), s.start.y() + 2.4, s.start.z());
            return s;
        });
        ALL.put("start on an edge", () -> {
            SimRun.Setup s = goal(plan(4,
                    "##################",
                    "#    S           #",
                    "#.................",
                    "#................E",
                    "##################"));
            // The middle of the player is over the drop, only the side stands on the block.
            s.start = new Point(5.5, FLOOR, 1.75);
            return s;
        });
        ALL.put("start on a slab in a corner", () -> {
            SimRun.Setup s = goal(plan(4,
                    "##################",
                    "#_...............#",
                    "#................#",
                    "#...............E#",
                    "##################"));
            s.start = new Point(1.3, FLOOR + 0.5, 1.3);
            return s;
        });
        ALL.put("goal outside the snapshot", () -> {
            SimRun.Setup s = goal(loop());
            s.radius = 13;
            return s;
        });
        ALL.put("path changes all the time", () -> {
            SimRun.Setup s = goal(loop());
            s.replanEvery = 10;
            return s;
        });
        ALL.put("someone in the way", () -> {
            SimRun.Setup s = goal(plan(4,
                    "##############################",
                    "#S...........................#",
                    "#............................#",
                    "#............................#",
                    "#...........................E#",
                    "##############################"));
            s.walkers = List.of(new SimRun.Walker(new Point(25.5, FLOOR, 2.5), new Point(5.5, FLOOR, 2.5), 0.15), new SimRun.Walker(new Point(14.5, FLOOR, 3.5), new Point(14.5, FLOOR, 3.5), 0));
            return s;
        });
    }

    private Maps() {}

    static List<Batch.Case> cases(SimNav nav) {
        List<Batch.Case> l = new ArrayList<>();
        ALL.forEach((name, map) -> {
            for (double speed : CaveRuns.SPEEDS)
                for (boolean busy : new boolean[]{false, true}) l.add(new Batch.Case(name(name, speed, busy), () -> SimRun.run(nav, map.get().with(speed, busy))));
        });
        return l;
    }

    static String name(String map, double speed, boolean busy) {
        return "map \"" + map + "\" at " + speed + (busy ? " busy" : " free");
    }

    private static SimRun.Setup goal(SimWorld w) {
        SimRun.Setup s = new SimRun.Setup(w);
        s.mustArrive = true;
        s.seed = 5;
        return s;
    }

    private static SimRun.Setup mining(SimWorld w, int stands) {
        SimRun.Setup s = new SimRun.Setup(w);
        s.mine = true;
        s.stands = stands;
        s.seed = 5;
        s.mustArrive = true;
        return s;
    }

    private static SimWorld open() {
        return plan(6,
                "##################",
                "#S...............#",
                "#................#",
                "#...............E#",
                "##################");
    }

    /**
     * A map from above. '.' is floor at height {@link #FLOOR}, a digit raises the floor by that much, a space is a drop
     * of nine blocks, '~' 'L' and 'm' replace the floor, '#' is rock, 'g' a gravel wall, and other blocks stand on the floor.
     */
    static SimWorld plan(int ceiling, String... rows) {
        int wide = 0;
        for (String r : rows) wide = Math.max(wide, r.length());
        int top = FLOOR + ceiling + 9;
        SimWorld w = new SimWorld(0, 0, 0, wide, top + 1, rows.length, Kind.STONE);
        for (int z = 0; z < rows.length; z++)
            for (int x = 0; x < rows[z].length(); x++) {
                char c = rows[z].charAt(x);
                if (c == '#') continue;
                int from = c == ' ' ? 1 : c >= '0' && c <= '9' ? FLOOR + c - '0' : FLOOR;
                w.fill(x, from, z, x, Math.max(FLOOR + ceiling, c >= '0' && c <= '9' ? from + 2 : 0) - 1, z, Kind.AIR);
                if (c == 'S') w.start = new Point(x + 0.5, FLOOR, z + 0.5);
                else if (c == 'E') w.goal = new Point(x + 0.5, FLOOR, z + 0.5);
                else if (c == '~' || c == 'L' || c == 'm' || c == 's') w.put(x, FLOOR - 1, z, Kind.of(c));
                else if (c == 'g') w.fill(x, FLOOR, z, x, FLOOR + Math.min(ceiling, 3) - 1, z, Kind.GRAVEL);
                else if (c == 'w') w.fill(x, FLOOR, z, x, FLOOR + 1, z, Kind.COBWEB);
                else if (c != ' ' && c != '.' && !(c >= '0' && c <= '9')) w.put(x, FLOOR, z, Kind.of(c));
            }
        // S and E stand on whatever is around them.
        if (w.start != null) w.start = lift(w, rows, w.start);
        if (w.goal != null) w.goal = lift(w, rows, w.goal);
        return w;
    }

    private static Point lift(SimWorld w, String[] rows, Point p) {
        Pos b = p.block();
        for (int d : new int[]{1, -1}) {
            char c = b.x() + d < rows[b.z()].length() ? rows[b.z()].charAt(b.x() + d) : '#';
            if (c >= '1' && c <= '9') {
                w.fill(b.x(), FLOOR, b.z(), b.x(), FLOOR + c - '0' - 1, b.z(), Kind.STONE);
                w.fill(b.x(), FLOOR + c - '0', b.z(), b.x(), FLOOR + c - '0' + 1, b.z(), Kind.AIR);
                return new Point(p.x(), FLOOR + c - '0', p.z());
            }
        }
        return p;
    }

    private static SimWorld stairs(boolean blocks) {
        SimWorld w = new SimWorld(0, 0, 0, 34, 22, 5, Kind.STONE);
        w.fill(1, 5, 1, 32, 20, 3, Kind.AIR);
        for (int i = 0; i < 6; i++) {
            w.fill(8 + i, 5, 1, 25 - i, 5 + i, 3, Kind.STONE);
            if (blocks) continue;
            w.fill(8 + i, 5 + i, 1, 8 + i, 5 + i, 3, Kind.STAIR_E);
            w.fill(25 - i, 5 + i, 1, 25 - i, 5 + i, 3, Kind.STAIR_W);
        }
        w.start = new Point(2.5, 5, 2.5);
        w.goal = new Point(31.5, 5, 2.5);
        return w;
    }

    /** Two turns of a rising ring around a core, so the way passes over itself. */
    private static SimWorld tower() {
        SimWorld w = new SimWorld(0, 0, 0, 13, 22, 13, Kind.STONE);
        w.fill(1, 1, 1, 11, 20, 11, Kind.AIR);
        for (int turn = 0; turn < 2; turn++)
            for (int z = 1; z <= 11; z++)
                for (int x = 1; x <= 11; x++) {
                    double around = (Math.atan2(z - 6, x - 6) / Math.PI / 2 + 1) % 1;
                    w.put(x, 1 + turn * 6 + (int) (around * 6), z, Kind.STONE);
                }
        w.fill(4, 1, 4, 8, 20, 8, Kind.STONE);
        w.start = new Point(10.5, 2, 7.5);
        w.goal = new Point(10.5, 13, 4.5);
        return w;
    }

    /** A ring like the Gravel Mines: 2 to 6 wide, uneven gravel walls, some piles and steps, ground rising by two. */
    static SimWorld loop() {
        SimWorld w = new SimWorld(0, 0, 0, 56, 16, 56, Kind.STONE);
        for (int z = 1; z < 55; z++)
            for (int x = 1; x < 55; x++) {
                double dx = x + 0.5 - 28, dz = z + 0.5 - 28, a = Math.atan2(dz, dx), d = Math.hypot(dx, dz);
                double middle = 20 + 2 * Math.sin(3 * a), half = 2.2 + 1.2 * Math.sin(5 * a + 1);
                int floor = 5 + (int) Math.round(1 + Math.cos(a * 2));
                double off = Math.abs(d - middle);
                if (off < half) w.fill(x, floor, z, x, floor + 4, z, Kind.AIR);
                else if (off < half + 1 + Math.abs(Math.sin(a * 9))) w.fill(x, floor, z, x, floor + 3, z, Kind.GRAVEL);
            }
        w.start = new Point(48.5, 7, 28.5);
        w.goal = new Point(7.5, 7, 28.5);
        for (Point p : List.of(w.start, w.goal)) if (!PathCheck.body(w, p.x(), p.y(), p.z())) throw new IllegalStateException("loop map: " + p);
        return w;
    }
}
