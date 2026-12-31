package com.nablzz.addons.safety;

/**
 * Decides whether being moved or turned by the server is worth an alert. Small server corrections are ignored unless
 * they keep coming. A hit is held back for a moment, because dying also teleports and its chat line can come later.
 */
final class MoveWatch {
    static final long HOLD_MS = 700;
    static final long SMALL_WINDOW_MS = 10_000;
    static final long DEATH_MS = 5000;

    private long ignoreUntil;
    private int small;
    private long smallSince;
    private String move, turn;
    private long moveAt, turnAt;

    /** The player is about to be moved on purpose: ignore everything until then. Never shortens a longer window. */
    void ignoreUntil(long until) {
        ignoreUntil = Math.max(ignoreUntil, until);
    }

    boolean ignoring(long now) {
        return now < ignoreUntil;
    }

    /** The server moved the player this far and turned the camera by this many degrees. {@code maxSmall} 0 = do not count small moves. */
    void moved(double blocks, double degrees, long now, double minBlocks, double minDegrees, int maxSmall) {
        if (ignoring(now)) return;
        if (move == null) {
            if (blocks >= minBlocks) {
                hitMove("the server moved you " + Math.round(blocks) + " blocks", now);
            } else if (blocks > 0.05 && maxSmall > 0) {
                if (now - smallSince > SMALL_WINDOW_MS) {
                    smallSince = now;
                    small = 0;
                }
                if (++small >= maxSmall) hitMove("the server set you back " + small + " times in a row", now);
            }
        }
        if (turn == null && degrees >= minDegrees) {
            turn = "the server turned your camera by " + Math.round(degrees) + " degrees";
            turnAt = now;
        }
    }

    private void hitMove(String text, long now) {
        move = text;
        moveAt = now;
        small = 0;
        smallSince = 0;
    }

    /** The teleport that belongs to a death is not a separate event. */
    void died(long now) {
        clear();
        ignoreUntil(now + DEATH_MS);
    }

    /** Text of a teleport that is due, once; otherwise null. */
    String takeMove(long now) {
        if (move == null || now - moveAt < HOLD_MS) return null;
        String s = move;
        move = null;
        return s;
    }

    /** Text of a forced turn that is due, once; otherwise null. */
    String takeTurn(long now) {
        if (turn == null || now - turnAt < HOLD_MS) return null;
        String s = turn;
        turn = null;
        return s;
    }

    /** Forgets what was seen, keeps the ignore window. */
    void clear() {
        move = turn = null;
        small = 0;
        smallSince = 0;
    }

    /** Biggest turn between two camera angles, in degrees. */
    static double turned(float yaw0, float pitch0, float yaw1, float pitch1) {
        double y = Math.abs(yaw1 - yaw0) % 360.0;
        if (y > 180) y = 360 - y;
        return Math.max(y, Math.abs(pitch1 - pitch0));
    }
}
