package dev.hollows.debugdump;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.hollows.debugdump.util.TextUtil;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

final class EntityDumper {
    /** Hypixel spawns a mob's name stands right after the mob, so they usually hold the next few ids. */
    static final int LABEL_IDS = 4;
    /** Ids can be close by chance, so a stand only highlights a mob that it also floats near. */
    private static final double LABEL_MAX_HORIZONTAL = 3;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping()
            .serializeSpecialFloatingPointValues().create();

    record Stand(int id, int offset, String customName, String customNameClean, double x, double y, double z,
                 double horizontalFromMob, double heightAboveMob) {
    }

    record Neighbour(int id, int offset, String type, String name) {
    }

    record Entry(int id, String uuid, String className, String type, double x, double y, double z,
                 double distance, double horizontalDistance, String name, String customName, String customNameClean,
                 boolean customNameVisible, boolean invisible, Float health, Float maxHealth,
                 List<Stand> labelStands, String highlight, List<Neighbour> idNeighbours) {
        String describe() {
            StringBuilder line = new StringBuilder(TextUtil.fmt("%8.2fm  id=%-8d %-28s (%.2f, %.2f, %.2f)", distance, id,
                    type, x, y, z));
            line.append("  name=\"").append(customNameClean == null ? name : customNameClean).append('"');
            if (customName != null) {
                line.append(customNameVisible ? " [visible]" : " [name hidden]");
            }
            if (invisible) {
                line.append(" [invisible]");
            }
            if (health != null) {
                line.append(TextUtil.fmt("  hp=%.1f/%.1f", health, maxHealth));
            }
            line.append("  class=").append(className);
            for (Stand stand : labelStands) {
                line.append("\n               +").append(stand.offset).append(" stand id=").append(stand.id)
                        .append(TextUtil.fmt(" (%.2f, %.2f, %.2f), %.2f aside, %+.2f up", stand.x, stand.y, stand.z,
                                stand.horizontalFromMob, stand.heightAboveMob))
                        .append(" \"").append(stand.customNameClean).append('"');
            }
            return line.append('\n').toString();
        }
    }

    private record Document(Map<String, Object> header, String radius, int loadedEntities, int highlighted,
                            List<Entry> entities) {
    }

    private EntityDumper() {
    }

    /** @param radius 3D distance limit in blocks, or null for every loaded entity */
    static int dump(Minecraft client, DumpFiles files, Integer radius) throws IOException {
        List<Entry> entries = new ArrayList<>();
        int loaded = 0;
        for (Entity entity : client.level.entitiesForRendering()) {
            loaded++;
            if (radius == null || entity.distanceTo(client.player) <= radius) {
                entries.add(read(client, entity));
            }
        }
        entries.sort(Comparator.comparingDouble(Entry::distance));
        List<Entry> highlighted = entries.stream().filter(entry -> entry.highlight != null).toList();
        DumpHeader header = DumpHeader.capture(client);
        String limit = radius == null ? "unlimited" : radius + " blocks";

        files.write("entities.json",
                GSON.toJson(new Document(header.values(), limit, loaded, highlighted.size(), entries)));
        files.write("entities.txt", text(header, limit, loaded, entries, highlighted));
        return highlighted.size();
    }

    private static String text(DumpHeader header, String limit, int loaded, List<Entry> entries, List<Entry> highlighted) {
        StringBuilder out = new StringBuilder(header.comments());
        out.append("# radius: ").append(limit).append("\n# loaded entities: ").append(loaded)
                .append("\n# listed: ").append(entries.size()).append('\n');
        Map<String, Integer> types = new LinkedHashMap<>();
        entries.forEach(entry -> types.merge(entry.type, 1, Integer::sum));
        out.append("\n== Count by type ==\n");
        types.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .forEach(e -> out.append(TextUtil.fmt("%6d  %s%n", e.getValue(), e.getKey())));
        out.append("\n== HIGHLIGHTS: ").append(String.join(", ", TextUtil.HIGHLIGHTS)).append(" ==\n");
        if (highlighted.isEmpty()) {
            out.append("(none)\n");
        }
        for (Entry entry : highlighted) {
            out.append(">>> ").append(entry.highlight).append('\n').append(entry.describe()).append("    ids around it:\n");
            entry.idNeighbours.forEach(n -> out.append(TextUtil.fmt("      %+d id=%d %s \"%s\"%n", n.offset, n.id, n.type, n.name)));
        }
        out.append("\n== All, nearest first ==\n");
        entries.forEach(entry -> out.append(entry.highlight != null ? ">>> " : "    ").append(entry.describe()));
        return out.toString();
    }

    private static Entry read(Minecraft client, Entity entity) {
        List<Stand> stands = labelStands(client.level, entity);
        String name = TextUtil.strip(entity.getName().getString());
        Component custom = entity.getCustomName();
        // A plain vanilla guardian is only called "Guardian" by its type, so type names do not count.
        String ownName = custom != null || entity instanceof Player ? name : "";
        Stream<String> labels = stands.stream().filter(stand -> stand.horizontalFromMob <= LABEL_MAX_HORIZONTAL)
                .map(Stand::customNameClean);
        String highlight = entity == client.player ? null : Stream.concat(Stream.of(ownName), labels)
                .map(TextUtil::highlight).flatMap(Optional::stream).findFirst().orElse(null);
        LivingEntity living = entity instanceof LivingEntity l ? l : null;
        return new Entry(entity.getId(), entity.getUUID().toString(), entity.getClass().getName(), typeId(entity),
                entity.getX(), entity.getY(), entity.getZ(), entity.distanceTo(client.player),
                Math.hypot(entity.getX() - client.player.getX(), entity.getZ() - client.player.getZ()),
                name, custom == null ? null : custom.getString(), custom == null ? null : TextUtil.strip(custom.getString()),
                entity.isCustomNameVisible(), entity.isInvisible(),
                living == null ? null : living.getHealth(), living == null ? null : living.getMaxHealth(),
                stands, highlight, highlight == null ? null : neighbours(client.level, entity.getId()));
    }

    static String typeId(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
    }

    /** Armor stands at id+1..id+4 of a non-armor-stand entity, named or not. */
    static List<Stand> labelStands(ClientLevel level, Entity entity) {
        if (entity instanceof ArmorStand) {
            return List.of();
        }
        List<Stand> stands = new ArrayList<>();
        for (int offset = 1; offset <= LABEL_IDS; offset++) {
            if (level.getEntity(entity.getId() + offset) instanceof ArmorStand stand) {
                String name = stand.getCustomName() == null ? "" : stand.getCustomName().getString();
                stands.add(new Stand(stand.getId(), offset, name, TextUtil.strip(name),
                        stand.getX(), stand.getY(), stand.getZ(),
                        Math.hypot(stand.getX() - entity.getX(), stand.getZ() - entity.getZ()),
                        stand.getY() - entity.getY()));
            }
        }
        return stands;
    }

    private static List<Neighbour> neighbours(ClientLevel level, int id) {
        List<Neighbour> result = new ArrayList<>();
        for (int offset = -LABEL_IDS; offset <= LABEL_IDS; offset++) {
            Entity other = offset == 0 ? null : level.getEntity(id + offset);
            if (other != null) {
                result.add(new Neighbour(other.getId(), offset, typeId(other), TextUtil.strip(other.getName().getString())));
            }
        }
        return result;
    }
}
