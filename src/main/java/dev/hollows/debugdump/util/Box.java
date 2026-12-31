package dev.hollows.debugdump.util;

/** Growable inclusive integer bounding box. */
public final class Box {
    private int minX = Integer.MAX_VALUE;
    private int minY = Integer.MAX_VALUE;
    private int minZ = Integer.MAX_VALUE;
    private int maxX = Integer.MIN_VALUE;
    private int maxY = Integer.MIN_VALUE;
    private int maxZ = Integer.MIN_VALUE;

    public void include(int x, int y, int z) {
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }

    public boolean isEmpty() {
        return minX > maxX;
    }

    public int minY() {
        return minY;
    }

    public int maxY() {
        return maxY;
    }

    @Override
    public String toString() {
        if (isEmpty()) {
            return "(none)";
        }
        return "(%d, %d, %d) -> (%d, %d, %d), size %d x %d x %d".formatted(minX, minY, minZ, maxX, maxY, maxZ,
                maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
    }
}
