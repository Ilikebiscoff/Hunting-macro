package dev.hollows.debugdump.util;

import java.util.function.Predicate;

/** Block groups that may mark a Crystal Hollows structure. The first matching family wins. */
public enum BlockFamily {
    GRANITE(path -> path.contains("granite")),
    COARSE_DIRT(path -> path.equals("coarse_dirt")),
    JUNGLE_LOGS(path -> path.matches("(stripped_)?jungle_(log|wood)")),
    JUNGLE_PLANKS(path -> path.matches("jungle_(planks|stairs|slab|fence|fence_gate|door|trapdoor)")),
    STONE_BRICKS(path -> path.matches("(infested_)?((mossy|cracked|chiseled)_)?stone_brick(s|_stairs|_slab|_wall)")
            || path.startsWith("mossy_cobblestone")),
    VINES(path -> path.endsWith("vine") || path.contains("vines")),
    AMETHYST(path -> path.contains("amethyst")),
    TERRACOTTA(path -> path.contains("terracotta"));

    private final Predicate<String> matches;

    BlockFamily(Predicate<String> matches) {
        this.matches = matches;
    }

    /** @param id block id, with or without a namespace; null if it belongs to no family */
    public static BlockFamily of(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        for (BlockFamily family : values()) {
            if (family.matches.test(path)) {
                return family;
            }
        }
        return null;
    }
}
