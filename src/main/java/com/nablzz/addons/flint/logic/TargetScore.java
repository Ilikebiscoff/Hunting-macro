package com.nablzz.addons.flint.logic;

/** Ranks visible gravel: small camera moves, full use of the spread, and nothing left hanging above. */
public final class TargetScore {
    private TargetScore() {}

    /**
     * @param angle      degrees from the crosshair
     * @param distance   eye to block
     * @param above      gravel stacked right on top; it falls when this block goes
     * @param neighbours gravel touching the block
     * @param belowFeet  part of the ground around us
     */
    public record Candidate(double angle, double distance, int above, int neighbours, boolean belowFeet) {}

    /** @param quick turning costs more than it seems, so stay near the crosshair */
    public static double score(Candidate c, double spread, boolean quick) {
        double blocks = Math.min(1 + c.neighbours(), Spread.blocksPerBreak(spread));
        double effort = 1 + c.angle() / (quick ? 18 : 35) + c.distance() / 12 + Math.min(4, c.above()) * 0.45 + (c.belowFeet() ? 6 : 0);
        return blocks / effort;
    }

    /** Angle in degrees between a view direction and the direction to a point {@code (tx,ty,tz)} relative to the eye. */
    public static double angle(double dx, double dy, double dz, double tx, double ty, double tz) {
        double a = Math.sqrt(dx * dx + dy * dy + dz * dz), b = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (a < 1e-9 || b < 1e-9) return 0;
        return Math.toDegrees(Math.acos(Math.clamp((dx * tx + dy * ty + dz * tz) / (a * b), -1, 1)));
    }
}
