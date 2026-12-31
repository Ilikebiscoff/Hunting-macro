package com.nablzz.addons.flint.path.sim;

import com.nablzz.addons.flint.path.Controls;
import com.nablzz.addons.flint.path.NavGrid;
import com.nablzz.addons.flint.path.NavPath;
import com.nablzz.addons.flint.path.PlayerState;
import com.nablzz.addons.flint.path.Point;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.flint.path.Steering;

import java.util.List;
import java.util.Set;

/**
 * Tries every key choice in the simulator itself and takes the best one from which the player can still come to rest
 * safely. Far too slow and well informed for the mod, but it shows what is possible on a map.
 */
class RefSteering implements Steering {
    private NavPath path;
    private Track track;
    private Status status = Status.IDLE;
    private Controls last = Controls.none(0);
    private boolean sprinting;
    private NavGrid checked;
    private double best;
    private int still;
    private double ground;

    @Override
    public void follow(NavPath p) {
        path = p.points().isEmpty() ? null : p;
        track = null;
        checked = null;
        still = 0;
        status = Status.MOVING;
    }

    @Override
    public Controls tick(PlayerState p, NavGrid grid, List<Point> obstacles, boolean free, double limit) {
        if (path == null || status == Status.ARRIVED) return last = Controls.none(p.yaw());
        SimBlocks g = (SimBlocks) grid;
        if (track == null) {
            track = new Track(path, p.feet());
            best = track.s;
        }
        track.update(p.feet());
        double left = track.length() - track.s;
        if (p.onGround() && p.feet().flatDistance(path.end()) < 0.15 + p.walkSpeed() * 0.7 && Math.hypot(p.vx(), p.vz()) < 0.12 && Math.abs(p.feet().y() - path.end().y()) < 0.3) {
            status = Status.ARRIVED;
            return last = Controls.none(p.yaw());
        }
        if (track.s > best + 0.1) {
            best = track.s;
            still = 0;
        } else if (++still > 40) {
            status = Status.STUCK;
            still = 0;
        }
        if (checked != grid) {
            checked = grid;
            if (PathCheck.check(g, path, 3, track.segment + 1) != null) status = Status.NEEDS_REPLAN;
        }
        if (track.off > 1.6) status = Status.NEEDS_REPLAN;

        Point ahead = track.point(track.s + 1.5 + p.walkSpeed() * 4);
        float want = ahead.flatDistance(p.feet()) < 0.4 ? p.yaw() : Camera.yaw(ahead.x() - p.feet().x(), ahead.z() - p.feet().z());
        SimPlayer me = new SimPlayer(p.feet(), p.yaw());
        if (p.onGround() || p.feet().y() > ground) ground = p.feet().y();
        me.fallDistance = ground - p.feet().y();
        me.vx = p.vx();
        me.vy = p.vy();
        me.vz = p.vz();
        me.onGround = p.onGround();
        me.collided = p.collided();
        me.walkSpeed = p.walkSpeed();
        me.sprinting = last.forward() && sprinting;
        boolean step = p.onGround() && stepAhead();
        Controls pick = null;
        double top = -1e18;
        for (int f = 1; f >= -1; f--)
            for (int s = -1; s <= 1; s++)
                for (int k = 0; k < 5; k++) {
                    boolean sneak = k == 4, jump = (k & 1) != 0, sprint = (k & 2) == 0 && !sneak;
                    if (jump && !step || sprint && f != 1 || f == 0 && s == 0 && (k != 2 || still > 15) || sneak && (left > 1.5 || p.feet().y() - path.end().y() > 0.3)) continue;
                    if (limit < 1 && sprint) continue;
                    Controls c = new Controls(f > 0, f < 0, s < 0, s > 0, jump, sprint, sneak, want);
                    double v = value(new SimPlayer(me), c, g, left) - (left > 2 && still < 5 ? 0.12 : 0.02) * changes(c, last) - (free && left > 2 && still < 5 && (s != 0 || f != 1) ? 0.15 : 0);
                    if (v > top) {
                        top = v;
                        pick = c;
                    }
                }
        sprinting = pick.sprint();
        return last = pick;
    }

    private boolean stepAhead() {
        for (int i = track.segment; i < track.points.size() && track.at[i - 1] < track.s + 2.5; i++) if (track.points.get(i).y() - track.points.get(i - 1).y() > 0.6 || path.moves().get(i) == com.nablzz.addons.flint.path.Move.GAP) return true;
        return false;
    }

    static int changes(Controls a, Controls b) {
        return (a.forward() != b.forward() ? 1 : 0) + (a.back() != b.back() ? 1 : 0) + (a.left() != b.left() ? 1 : 0) + (a.right() != b.right() ? 1 : 0);
    }

    /** Hold the keys for a tick or two (or the whole jump), let go, and see where the player comes to rest. */
    private double value(SimPlayer s, Controls c, SimBlocks g, double left) {
        Controls off = Controls.none(s.yaw), noJump = new Controls(c.forward(), c.back(), c.left(), c.right(), false, c.sprint(), c.sneak(), 0);
        int ticks = left < 2.5 ? 1 : 2;
        double v = 0;
        for (int i = 0; i < 24; i++) {
            boolean hold = i < ticks || c.jump() && !s.onGround;
            if (!hold && i > 5 && s.onGround && s.vx * s.vx + s.vz * s.vz < 1e-3) break;
            s.tick(g, !hold ? off : i == 0 ? c : noJump);
            if (s.hurtBy(g) != null || s.water > 0) v -= 50;
            if (s.landed > 3) v -= 50;
        }
        double s0 = track.s, o0 = track.off;
        int g0 = track.segment;
        track.update(s.feet());
        double low = Math.min(track.points.get(track.segment).y(), track.points.get(track.segment - 1).y()) - 0.3;
        v += track.s - 1.5 * Math.max(0, track.off - 0.15);
        if (s.y < low) v -= 10 * (low - s.y);
        if (left < 2) v -= s.feet().distance(track.points.get(track.points.size() - 1));
        track.s = s0;
        track.off = o0;
        track.segment = g0;
        return v;
    }

    @Override
    public Status status() {
        return status;
    }

    @Override
    public Set<Pos> trouble() {
        return Set.of();
    }

    @Override
    public void reset() {
        path = null;
        track = null;
        status = Status.IDLE;
        last = Controls.none(0);
    }
}
