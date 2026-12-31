package com.nablzz.addons.flint.path;

/** A block position. The path package has no Minecraft types, so it can be tested without the game. */
public record Pos(int x, int y, int z) {
    public Pos offset(int dx, int dy, int dz) {
        return new Pos(x + dx, y + dy, z + dz);
    }

    public Point center() {
        return new Point(x + 0.5, y + 0.5, z + 0.5);
    }
}
