package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.Point;

import java.util.ArrayList;
import java.util.List;

/** Keeps to the part of a path the player is on, also where the path crosses itself. */
final class Track {
    final List<Point> points;
    final double[] at;
    /** Blocks along the path, sideways only, and the distance from it. */
    double s, off;
    int segment = 1;

    Track(NavPath path, Point start) {
        points = new ArrayList<>(path.points());
        if (points.size() == 1) points.add(points.get(0));
        at = new double[points.size()];
        for (int i = 1; i < at.length; i++) at[i] = at[i - 1] + points.get(i).flatDistance(points.get(i - 1));
        update(start, 0, 6);
    }

    double length() {
        return at[at.length - 1];
    }

    Point point(double d) {
        int i = 1;
        while (i < at.length - 1 && at[i] < d) i++;
        double l = at[i] - at[i - 1], t = l == 0 ? 1 : Math.max(0, Math.min(1, (d - at[i - 1]) / l));
        Point a = points.get(i - 1), b = points.get(i);
        return new Point(a.x() + (b.x() - a.x()) * t, t < 0.5 ? a.y() : b.y(), a.z() + (b.z() - a.z()) * t);
    }

    void update(Point p) {
        update(p, 2.5, 2.5);
    }

    private void update(Point p, double back, double ahead) {
        double best = 1e9, bs = s;
        int seg = segment;
        for (int i = 1; i < at.length; i++) {
            if (at[i] < s - back || at[i - 1] > s + ahead) continue;
            Point a = points.get(i - 1), b = points.get(i);
            double dx = b.x() - a.x(), dz = b.z() - a.z(), l = dx * dx + dz * dz;
            double t = l == 0 ? 0 : Math.max(0, Math.min(1, ((p.x() - a.x()) * dx + (p.z() - a.z()) * dz) / l));
            double d = Math.hypot(a.x() + dx * t - p.x(), a.z() + dz * t - p.z());
            // Height tells apart the levels of a path above itself.
            double dy = Math.max(0, Math.min(Math.abs(p.y() - a.y()), Math.abs(p.y() - b.y())) - 1.3);
            if (d + dy < best - 1e-9) {
                best = d + dy;
                bs = at[i - 1] + (at[i] - at[i - 1]) * t;
                seg = i;
            }
        }
        off = best;
        s = bs;
        segment = seg;
    }
}
