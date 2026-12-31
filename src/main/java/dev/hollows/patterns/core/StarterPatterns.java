package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

/**
 * The two bosses and the structures that each of them may be in. The columns come from Nebulune, see THIRD_PARTY_NOTICES;
 * nobody has compared them with the real structures for this mod.
 */
public final class StarterPatterns {
    /** The columns have limits of their own, so that a structure is also found from the zone next to it. */
    public static final TargetDef KEY_GUARDIAN = new TargetDef("Key Guardian", 0x55FF55, true, SidebarText.HOLLOWS);
    public static final TargetDef CORLEONE = new TargetDef("Corleone", 0xFF5555, true, SidebarText.HOLLOWS);
    public static final String NOTE = "from public mod source, not tested in game";

    // Where the source names a block that may stand for a whole family, all of the family fit.
    private static final String PLANKS = "oak_planks, spruce_planks, birch_planks, jungle_planks, acacia_planks, dark_oak_planks";
    private static final String CARPETS = "white_carpet, orange_carpet, magenta_carpet, light_blue_carpet, yellow_carpet, lime_carpet, pink_carpet, "
            + "gray_carpet, light_gray_carpet, cyan_carpet, purple_carpet, blue_carpet, brown_carpet, green_carpet, "
            + "red_carpet, black_carpet";
    private static final String SLABS = "oak_slab, spruce_slab, birch_slab, jungle_slab, acacia_slab, dark_oak_slab";
    private static final String STONES = "stone, granite, polished_granite, diorite, polished_diorite, andesite, polished_andesite";
    private static final String BRICKS = "stone_bricks, mossy_stone_bricks, cracked_stone_bricks, chiseled_stone_bricks";

    private StarterPatterns() {
    }

    public static List<TargetDef> targets() {
        return List.of(KEY_GUARDIAN, CORLEONE);
    }

    public static List<PatternDef> all() {
        return List.of(
                structure(KEY_GUARDIAN, "Spiral", 11, 0, 0, 0, 202, 576,
                        step("jungle_stairs"), step(PLANKS), step("glowstone"), step(CARPETS), step("any"), step(SLABS), step("any"),
                        step("jungle_stairs"), repeat(3, STONES)),
                structure(KEY_GUARDIAN, "Tower", 11, 0, 0, 0, 202, 576,
                        step(STONES), step("polished_granite"), step("jungle_slab[type=top]"), step("any"),
                        step("jungle_slab[type=top]"), step("any"), step("jungle_slab[type=top]"), step("any"),
                        repeat(2, "jungle_slab[type=top]"), step("jungle_planks")),
                structure(CORLEONE, "Lakefront (Dock)", 28, 23, 11, 17, 449, 823,
                        repeat(4, BRICKS), repeat(20, "any"), repeat(2, BRICKS), step("fire"), step(BRICKS)),
                structure(CORLEONE, "Hideout (Hole)", 21, -18, -1, 29, 449, 823,
                        step("smooth_stone_slab[type=double]"), step("polished_andesite"), step("stone_bricks"),
                        step("polished_granite"), repeat(18, "light_gray_terracotta"), step("jungle_stairs"), step("granite"),
                        step("polished_granite"), repeat(2, "stone_bricks")));
    }

    /** @param minX lowest X of the target's quarter, like maxX; the Z of both quarters is the same */
    @SafeVarargs
    private static PatternDef structure(TargetDef target, String name, int required, int offsetX, int offsetY, int offsetZ, int minX, int maxX,
                                        List<ColumnDef.Step>... steps) {
        ColumnDef column = new ColumnDef(Stream.of(steps).flatMap(List::stream).toList(), required, offsetX, offsetY, offsetZ, minX, maxX, 202, 576, NOTE);
        return PatternDef.blank(name).withColumn(column).withTarget(target.name(), target.color(), target.area());
    }

    private static List<ColumnDef.Step> step(String blocks) {
        return repeat(1, blocks);
    }

    private static List<ColumnDef.Step> repeat(int count, String blocks) {
        return Collections.nCopies(count, ColumnDef.Step.parse(blocks, List.of(), new ArrayList<>()));
    }

    /**
     * Patterns from before there were targets, plus the structures above. The two old guesses go if they were never
     * touched: they demanded blocks that nobody has seen there. Anything the player changed or switched on stays as it is.
     */
    public static List<PatternDef> migrate(List<PatternDef> patterns) {
        List<PatternDef> old = old();
        List<PatternDef> result = new ArrayList<>(all());
        patterns.stream().filter(pattern -> !old.contains(pattern)).forEach(result::add);
        return List.copyOf(result);
    }

    /** The starters of versions 1.0 and 1.1. */
    public static List<PatternDef> old() {
        return List.of(
                new PatternDef("Key Guardian tower (guess, UNCALIBRATED)", "Key Guardian?", 0x55FF55, false, List.of(
                        group(40, true, "granite", "granite_stairs", "granite_slab", "granite_wall", "polished_granite",
                                "polished_granite_stairs", "polished_granite_slab"),
                        group(4, true, "jungle_planks", "jungle_stairs", "jungle_slab", "jungle_fence"),
                        group(4, false, "vine", "cave_vines", "cave_vines_plant", "jungle_leaves", "oak_leaves", "azalea_leaves",
                                "flowering_azalea_leaves", "amethyst_block", "budding_amethyst", "amethyst_cluster")),
                        1, List.of(), 60, 0, 64, 31, 188, "Jungle"),
                new PatternDef("Corleone room (guess, UNCALIBRATED)", "Corleone?", 0xFF5555, false, List.of(
                        group(30, true, "stone_bricks", "stone_brick_stairs", "stone_brick_slab", "stone_brick_wall",
                                "cracked_stone_bricks", "mossy_stone_bricks", "chiseled_stone_bricks"),
                        group(6, true, "dark_oak_planks", "dark_oak_stairs", "dark_oak_slab", "dark_oak_fence", "spruce_planks",
                                "spruce_stairs", "spruce_slab", "spruce_fence", "oak_planks", "oak_stairs", "oak_slab", "oak_fence"),
                        group(8, false, "water", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "lily_pad", "clay")),
                        1, List.of(), 50, 0, 64, 31, 188, "Mithril Deposits"));
    }

    private static BlockGroup group(int minCount, boolean grows, String... blocks) {
        return new BlockGroup(Stream.of(blocks).map(id -> "minecraft:" + id).toList(), minCount, grows);
    }
}
