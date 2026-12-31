package com.nablzz.addons.flint.logic;

/** Plain smooth turning: eases in and out (a damped spring) and never exceeds the speed limit. */
public final class SmoothTurn {
    /** Degrees to turn this frame. */
    public record Step(double yaw, double pitch) {}

    private static final double MAX_DT = 0.06, OMEGA = 13;

    private double velYaw, velPitch;

    public void reset() {
        velYaw = velPitch = 0;
    }

    /**
     * One rendered frame.
     *
     * @param errYaw    degrees still to turn (wrapped to -180..180)
     * @param maxSpeed  limit in degrees per second
     * @param stiffness below 1 = lazier; used for walking
     */
    public Step frame(double errYaw, double errPitch, double dt, double maxSpeed, double stiffness) {
        dt = Math.clamp(dt, 0.0005, MAX_DT);
        double w = OMEGA * stiffness, yaw = 0, pitch = 0;
        // small steps keep the spring stable at low frame rates
        int n = (int) Math.ceil(dt / 0.008);
        double h = dt / n;
        for (int i = 0; i < n; i++) {
            velYaw += (w * w * (errYaw - yaw) - 2 * w * velYaw) * h;
            velPitch += (w * w * (errPitch - pitch) - 2 * w * velPitch) * h;
            double speed = Math.hypot(velYaw, velPitch);
            if (speed > maxSpeed) {
                velYaw *= maxSpeed / speed;
                velPitch *= maxSpeed / speed;
            }
            yaw += velYaw * h;
            pitch += velPitch * h;
        }
        return new Step(yaw, pitch);
    }
}
