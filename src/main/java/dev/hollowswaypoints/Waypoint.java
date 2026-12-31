package dev.hollowswaypoints;

public record Waypoint(String name, double x, double y, double z, int color, boolean auto) {
    double distanceSq(double ox, double oy, double oz) {
        double dx = x - ox;
        double dy = y - oy;
        double dz = z - oz;
        return dx * dx + dy * dy + dz * dz;
    }

    String coords() {
        return (int)Math.floor(x) + " " + (int)Math.floor(y) + " " + (int)Math.floor(z);
    }
}
