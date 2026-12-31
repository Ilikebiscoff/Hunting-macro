package dev.hollows.patterns;

import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Block registry lookups and the editor's "what is around me" helpers. */
final class Blocks {
    private static final double LOOK_DISTANCE = 64;
    private static final int AROUND_RADIUS = 3;
    private static final int AROUND_LIMIT = 5;
    private static final Set<String> PLAIN_STONE = Set.of("minecraft:stone", "minecraft:infested_stone",
            "minecraft:deepslate", "minecraft:infested_deepslate", "minecraft:bedrock");

    /** A block in the world. */
    record Target(BlockPos pos, String id) {
    }

    private static Set<String> known;

    private Blocks() {
    }

    /** Every block id of this game version. */
    static Set<String> known() {
        if (known == null) {
            known = BuiltInRegistries.BLOCK.keySet().stream().map(Identifier::toString).collect(Collectors.toUnmodifiableSet());
        }
        return known;
    }

    /** Ids the registry does not know are left out. */
    static Map<Block, String> resolve(Collection<String> ids) {
        Map<Block, String> blocks = new IdentityHashMap<>();
        for (String id : ids) {
            if (known().contains(id)) {
                blocks.put(BuiltInRegistries.BLOCK.getValue(Identifier.parse(id)), id);
            }
        }
        return blocks;
    }

    /** The block under the crosshair, up to 64 blocks away; empty for air. Looks through water. */
    static Optional<Target> target(Minecraft client) {
        HitResult hit = client.player.pick(LOOK_DISTANCE, 1, false);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return Optional.empty();
        }
        BlockPos pos = ((BlockHitResult) hit).getBlockPos();
        return Optional.of(new Target(pos, id(client.level.getBlockState(pos))));
    }

    /** The most common blocks within 3 blocks of the player, except air and plain stone. */
    static List<String> around(Minecraft client) {
        Map<String, Integer> counts = new HashMap<>();
        BlockPos center = client.player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-AROUND_RADIUS, -AROUND_RADIUS, -AROUND_RADIUS),
                center.offset(AROUND_RADIUS, AROUND_RADIUS, AROUND_RADIUS))) {
            BlockState state = client.level.getBlockState(pos);
            if (!state.isAir() && !PLAIN_STONE.contains(id(state))) {
                counts.merge(id(state), 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(AROUND_LIMIT).map(Map.Entry::getKey).toList();
    }

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }
}
