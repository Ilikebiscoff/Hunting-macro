package com.nablzz.addons.flint.path;

/**
 * Keys to hold this tick, and where the camera would like to look for walking. The camera may be busy mining, so the
 * keys must be right for the yaw it has now, not for {@code wantYaw}.
 */
public record Controls(boolean forward, boolean back, boolean left, boolean right, boolean jump, boolean sprint,
                       boolean sneak, float wantYaw) {
    public static Controls none(float yaw) {
        return new Controls(false, false, false, false, false, false, false, yaw);
    }
}
