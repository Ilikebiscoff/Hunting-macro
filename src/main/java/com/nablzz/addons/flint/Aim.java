package com.nablzz.addons.flint;

import com.nablzz.addons.flint.logic.SmoothTurn;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The only thing here that turns the camera. Runs every rendered frame. */
final class Aim {
    /** Degrees the game turns for one unit given to turn(). */
    private static final double UNIT = 0.15;

    private final SmoothTurn turn = new SmoothTurn();
    private float yaw, pitch;
    private double maxSpeed, stiffness = 1;
    private boolean active;
    private long lastNs;

    /** Lets go of the camera. */
    void release() {
        active = false;
        lastNs = 0;
        turn.reset();
    }

    void lookAt(LocalPlayer p, Vec3 point) {
        Vec3 d = point.subtract(p.getEyePosition());
        look((float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))), Config.turnSpeed, Config.quickMining ? 1.5 : 1);
    }

    /** Lazier than aiming: for looking where we walk. */
    void lookAlong(float yaw, float pitch) {
        look(yaw, pitch, Math.min(Config.turnSpeed, 220), 0.7);
    }

    private void look(float yaw, float pitch, double maxSpeed, double stiffness) {
        this.yaw = yaw;
        this.pitch = Math.clamp(pitch, -88f, 88f);
        this.maxSpeed = maxSpeed;
        this.stiffness = stiffness;
        active = true;
    }

    void frame(LocalPlayer p) {
        if (!active) return;
        long now = Time.nanos();
        double dt = lastNs == 0 ? 0.016 : (now - lastNs) / 1e9;
        lastNs = now;
        var s = turn.frame(Mth.wrapDegrees(yaw - p.getYRot()), pitch - p.getXRot(), dt, maxSpeed, stiffness);
        p.turn(s.yaw() / UNIT, s.pitch() / UNIT);
    }
}
