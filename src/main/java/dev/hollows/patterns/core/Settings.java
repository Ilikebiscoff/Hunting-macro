package dev.hollows.patterns.core;

/**
 * @param rescanSeconds  how often chunks near the player are read again
 * @param roles          how many roles (X, Y, ...) block select offers
 * @param showOrder      whether to number the blocks that satisfy a pattern's order
 * @param orderDistance  only for matches this near
 * @param maxOrderBlocks how many blocks may be numbered at once; the nearest matches win
 */
public record Settings(boolean enabled, boolean throughWalls, int distance, int maxPerPattern, int rescanSeconds, int roles,
                       boolean showOrder, int orderDistance, int maxOrderBlocks) {
    public static final int MIN_DISTANCE = 50;
    public static final int MAX_DISTANCE = 1000;
    public static final Settings DEFAULT = new Settings(true, true, 400, 20, 10, 4);

    public Settings {
        distance = Math.clamp(distance, MIN_DISTANCE, MAX_DISTANCE);
        maxPerPattern = Math.clamp(maxPerPattern, 1, 200);
        rescanSeconds = Math.clamp(rescanSeconds, 2, 600);
        roles = Math.clamp(roles, Succession.MIN_ROLES, Succession.MAX_ROLES);
        orderDistance = Math.clamp(orderDistance, 8, 128);
        maxOrderBlocks = Math.clamp(maxOrderBlocks, PatternDef.MAX_SEQUENCE, 512);
    }

    /** With the defaults for the order highlights. */
    public Settings(boolean enabled, boolean throughWalls, int distance, int maxPerPattern, int rescanSeconds, int roles) {
        this(enabled, throughWalls, distance, maxPerPattern, rescanSeconds, roles, true, 64, 128);
    }

    public Settings withEnabled(boolean on) {
        return new Settings(on, throughWalls, distance, maxPerPattern, rescanSeconds, roles, showOrder, orderDistance, maxOrderBlocks);
    }

    public Settings withThroughWalls(boolean on) {
        return new Settings(enabled, on, distance, maxPerPattern, rescanSeconds, roles, showOrder, orderDistance, maxOrderBlocks);
    }

    public Settings withDistance(int blocks) {
        return new Settings(enabled, throughWalls, blocks, maxPerPattern, rescanSeconds, roles, showOrder, orderDistance, maxOrderBlocks);
    }

    public Settings withRoles(int count) {
        return new Settings(enabled, throughWalls, distance, maxPerPattern, rescanSeconds, count, showOrder, orderDistance, maxOrderBlocks);
    }

    public Settings withShowOrder(boolean on) {
        return new Settings(enabled, throughWalls, distance, maxPerPattern, rescanSeconds, roles, on, orderDistance, maxOrderBlocks);
    }
}
