package com.nablzz.addons.flint.path;

import java.util.List;

/** Points to walk through, feet height. {@code moves.get(i)} is how {@code points.get(i)} is reached; index 0 is the start. */
public record NavPath(List<Point> points, List<Move> moves, double cost) {
    public Point end() {
        return points.get(points.size() - 1);
    }
}
