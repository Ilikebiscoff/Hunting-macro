package com.nablzz.addons.flint.path;

import java.util.List;

/** Walks a {@link NavPath} by choosing keys, one call per game tick (20 per second). */
public interface Steering {
    enum Status { IDLE, MOVING, ARRIVED, STUCK, NEEDS_REPLAN }

    /** Start on a path, or change to a newer one without a jerk when it continues the same way. */
    void follow(NavPath path);

    /**
     * @param cameraFree false while the camera is aiming at a block: then walk with whichever of the eight key directions fits
     * @param speedLimit 0..1, how much of full speed is wanted (below 1 while mining thick patches)
     */
    Controls tick(PlayerState p, NavGrid grid, List<Point> obstacles, boolean cameraFree, double speedLimit);

    Status status();

    /** Cells that caused trouble, to pass as {@link PlanRequest#avoid()}. */
    java.util.Set<Pos> trouble();

    void reset();
}
