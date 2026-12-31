/**
 * Test harness for the planner and the steering of the mod, with a simulated world and player.
 *
 * <pre>
 * gradle test                                     everything, about a minute
 * gradle test --tests '*NavMapsTest'              hand-made maps, one test per map, speed and camera
 * gradle test --tests '*NavCaves*'                1000 random caves at 3 speeds, camera free and busy
 * NAV_SEED=17 NAV_SPEED=0.4 NAV_CAMERA=busy gradle test --tests '*ReplayTest' --rerun
 *                                                 one cave again, picture in build/nav-report/replay.txt
 *                                                 (NAV_TRACE=1 adds every tick, NAV_WHO=reference walks it with the harness's own steering)
 * </pre>
 *
 * Summaries with all failures and pictures are in build/nav-report. The tests named Nav* are skipped while
 * com.nablzz.addons.flint.path.Nav does not exist. {@link com.nablzz.addons.flint.path.sim.PhysicsTest},
 * {@link com.nablzz.addons.flint.path.sim.VanillaCodeTest}, {@link com.nablzz.addons.flint.path.sim.OracleTest} and
 * {@link com.nablzz.addons.flint.path.sim.HarnessCatchesBugsTest} test the harness itself.
 */
package com.nablzz.addons.flint.path.sim;
