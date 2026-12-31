package dev.hollows.debugdump;

import dev.hollows.debugdump.util.TextUtil;
import dev.hollows.debugdump.util.TrackLog;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Diffs the loaded entity set once per client tick while tracking is on. */
final class EntityTracker {
    private record Session(DumpFiles files, DumpHeader header, TrackLog log, PrintWriter csv) {
        void append(List<String> rows) {
            if (!rows.isEmpty()) {
                rows.forEach(row -> csv.print(row + "\n"));
                csv.flush();
            }
        }
    }

    private Session session;
    private ClientLevel level;
    private long ticks;

    void start(Minecraft client) throws IOException {
        if (session != null) {
            LocalChat.warn("Already tracking. Stop that first.");
            return;
        }
        DumpFiles files = DumpFiles.loose();
        DumpHeader header = DumpHeader.capture(client);
        PrintWriter csv = new PrintWriter(Files.newBufferedWriter(files.path("track.csv"), StandardCharsets.UTF_8));
        csv.print(header.comments());
        csv.print(TrackLog.CSV_HEADER + "\n");
        session = new Session(files, header, new TrackLog(), csv);
        level = client.level;
        ticks = 0;
        LocalChat.info("Tracking entities. Walk away from a mob that stands still, then press Stop tracking.");
        LocalChat.saved(files.path("track.csv"));
    }

    void tick(Minecraft client) {
        if (session == null) {
            return;
        }
        if (client.level == null || client.player == null) {
            stop("DISCONNECTED");
            return;
        }
        if (client.level != level) {
            session.append(session.log.closeAll("LEVEL_CHANGED", ticks));
            level = client.level;
        }
        LocalPlayer player = client.player;
        List<TrackLog.Sample> samples = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity != player) {
                samples.add(sample(entity));
            }
        }
        session.append(session.log.tick(ticks, new TrackLog.Viewer(player.getX(), player.getY(), player.getZ()), samples));
        ticks++;
    }

    void stop(String closingEvent) {
        if (session == null) {
            LocalChat.warn("Not tracking.");
            return;
        }
        Session ended = session;
        session = null;
        level = null;
        ended.append(ended.log.closeAll(closingEvent, ticks));
        ended.csv.close();
        LocalChat.info("Tracking stopped after " + ticks + " ticks: " + ended.log.appeared() + " appeared, "
                + ended.log.removed() + " removed.");
        if (ended.csv.checkError()) {
            LocalChat.warn("Some track.csv rows could not be written.");
        }
        LocalChat.saved(ended.files.path("track.csv"));
        try {
            LocalChat.saved(ended.files.write("track-summary.txt", summary(ended)));
        } catch (IOException e) {
            LocalChat.error("Track summary", e);
        }
    }

    boolean isRunning() {
        return session != null;
    }

    private static String summary(Session session) {
        return session.header.comments()
                + "\nHorizontal distance to the player in blocks, per entity type."
                + "\n'removed' is the last tick the entity was loaded; deaths and level changes are left out."
                + "\nDespawns while you stand still also count, so check track.csv before trusting a value.\n\n"
                + String.join("\n", session.log.summary()) + "\n";
    }

    private TrackLog.Sample sample(Entity entity) {
        String labels = EntityDumper.labelStands(level, entity).stream()
                .filter(stand -> !stand.customNameClean().isEmpty())
                .map(stand -> "+" + stand.offset() + ":" + stand.customNameClean())
                .collect(Collectors.joining(" | "));
        Float health = entity instanceof LivingEntity living ? living.getHealth() : null;
        return new TrackLog.Sample(entity.getId(), entity.getUUID(), EntityDumper.typeId(entity),
                TextUtil.strip(entity.getName().getString()), labels, entity.getX(), entity.getY(), entity.getZ(), health);
    }
}
