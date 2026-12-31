package com.nablzz.addons.flint.path.sim;

/** Turns the view like a smooth, limited mouse: speeds up and slows down, never above {@code MAX} degrees a tick. */
public final class Camera {
    static final float MAX = 25, ACCEL = 8, PULL = 0.35f;
    private float speed;
    public float yaw;

    public Camera(float yaw) {
        this.yaw = yaw;
    }

    public void turn(float want) {
        if (!Float.isFinite(want)) return;
        float to = Math.max(-MAX, Math.min(MAX, wrap(want - yaw) * PULL));
        speed += Math.max(-ACCEL, Math.min(ACCEL, to - speed));
        yaw = wrap(yaw + speed);
    }

    public static float wrap(float a) {
        a %= 360;
        return a >= 180 ? a - 360 : a < -180 ? a + 360 : a;
    }

    /** Minecraft yaw of a direction. */
    public static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }
}
