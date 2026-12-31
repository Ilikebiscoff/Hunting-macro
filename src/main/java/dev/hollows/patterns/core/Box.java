package dev.hollows.patterns.core;

/** Inclusive block coordinates. */
public record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public int longestSide() {
        return Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ)) + 1;
    }

    public double centerX() {
        return (minX + maxX + 1) / 2.0;
    }

    public double centerY() {
        return (minY + maxY + 1) / 2.0;
    }

    public double centerZ() {
        return (minZ + maxZ + 1) / 2.0;
    }

    public Box grow(int blocks) {
        return new Box(minX - blocks, minY - blocks, minZ - blocks, maxX + blocks, maxY + blocks, maxZ + blocks);
    }

    public boolean intersects(Box o) {
        return minX <= o.maxX && maxX >= o.minX && minY <= o.maxY && maxY >= o.minY && minZ <= o.maxZ && maxZ >= o.minZ;
    }

    public double centerDistance(double x, double y, double z) {
        double dx = centerX() - x;
        double dy = centerY() - y;
        double dz = centerZ() - z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Block coordinates of the centre, as "x y z". */
    public String center() {
        return (int) Math.floor(centerX()) + " " + (int) Math.floor(centerY()) + " " + (int) Math.floor(centerZ());
    }
}
