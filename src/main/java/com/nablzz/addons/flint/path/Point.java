package com.nablzz.addons.flint.path;

/** An exact position. For the player this is the middle of the feet, as in Minecraft. */
public record Point(double x, double y, double z) {
    public double distance(Point o) {
        return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
    }

    public double flatDistance(Point o) {
        return Math.hypot(x - o.x, z - o.z);
    }

    public Pos block() {
        return new Pos((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
    }
}
