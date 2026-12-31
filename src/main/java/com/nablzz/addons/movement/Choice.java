package com.nablzz.addons.movement;

/** Which way of moving is worth it, and the plain camera turn. No Minecraft in here. */
final class Choice {
    /** A teleport must shorten the way by at least this many blocks. */
    static final double ETHER_GAIN = 6, INSTANT_GAIN = 5;
    /** Seconds from the decision to standing at the new place, without the turn. */
    static final double ETHER_COST = 0.9, INSTANT_COST = 0.5;
    /** The mix only teleports when that saves at least this many seconds. */
    private static final double WORTH = 0.15;

    private Choice() {}

    /** Seconds saved compared with walking {@code gain} blocks. */
    static double saved(boolean ether, double gain, double walkSpeed, double turnDeg, double turnSpeed) {
        return gain / walkSpeed - (ether ? ETHER_COST : INSTANT_COST) - turnDeg / turnSpeed;
    }

    /**
     * What to do now: WALK, ETHERWARP or INSTANT. A gain of 0 or less means that teleport is not possible here.
     *
     * @param etherTurn / instantTurn degrees the camera has to turn first
     */
    static MoveMode pick(MoveMode mode, double etherGain, double instantGain, double walkSpeed,
                         double etherTurn, double instantTurn, double turnSpeed) {
        boolean e = mode.ether() && etherGain >= ETHER_GAIN, i = mode.instant() && instantGain >= INSTANT_GAIN;
        if (mode != MoveMode.MIX) return e ? MoveMode.ETHERWARP : i ? MoveMode.INSTANT : MoveMode.WALK;
        double se = e ? saved(true, etherGain, walkSpeed, etherTurn, turnSpeed) : -1;
        double si = i ? saved(false, instantGain, walkSpeed, instantTurn, turnSpeed) : -1;
        if (Math.max(se, si) < WORTH) return MoveMode.WALK;
        return se >= si ? MoveMode.ETHERWARP : MoveMode.INSTANT;
    }

    static float wrap(float deg) {
        float d = deg % 360f;
        return d >= 180f ? d - 360f : d < -180f ? d + 360f : d;
    }

    /** One camera step {yaw, pitch} towards the target, at most {@code max} degrees long, straight to it. */
    static float[] turn(float yaw, float pitch, float toYaw, float toPitch, float max) {
        float dy = wrap(toYaw - yaw), dp = toPitch - pitch;
        float len = (float) Math.hypot(dy, dp);
        if (len > max && len > 0) {
            dy *= max / len;
            dp *= max / len;
        }
        return new float[]{yaw + dy, Math.max(-90f, Math.min(90f, pitch + dp))};
    }

    static double angle(float yaw, float pitch, float toYaw, float toPitch) {
        return Math.hypot(wrap(toYaw - yaw), toPitch - pitch);
    }

    /** What a chat or action bar line says about our click: 'm' = no mana, 'b' = blocks in the way, ' ' = nothing. */
    static char read(String raw, boolean overlay) {
        if (raw == null) return ' ';
        String s = raw.replaceAll("\u00a7.", "").trim().toLowerCase(java.util.Locale.ROOT);
        if (overlay) return s.contains("not enough mana") || s.contains("enough mana!") ? 'm' : s.contains("blocks in the way") ? 'b' : ' ';
        // only lines that start with it: other players can write these words too
        if (s.startsWith("not enough mana") || s.startsWith("you do not have enough mana") || s.startsWith("you don't have enough mana")) return 'm';
        return s.startsWith("there are blocks in the way") ? 'b' : ' ';
    }
}
