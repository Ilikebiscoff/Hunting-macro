package dev.hollows.debugdump;

import java.io.IOException;
import net.minecraft.client.Minecraft;

/** Runs the dumps and owns the two that span several ticks. Client thread only. */
final class DumpController {
    private interface Action {
        void run(Minecraft client) throws IOException;
    }

    private final EntityTracker tracker = new EntityTracker();
    private BlockScan scan;

    void entities(Integer radius) {
        run("Entity dump", client -> {
            DumpFiles files = DumpFiles.loose();
            int highlighted = EntityDumper.dump(client, files, radius);
            LocalChat.info("Entities dumped, " + highlighted + " highlighted.");
            LocalChat.saved(files.path("entities.txt"));
            LocalChat.saved(files.path("entities.json"));
        });
    }

    void chunks() {
        run("Chunk dump", client -> LocalChat.saved(ChunkDumper.dump(client, DumpFiles.loose())));
    }

    void scoreboard() {
        run("Scoreboard dump", client -> LocalChat.saved(ScoreboardDumper.dump(client, DumpFiles.loose())));
    }

    void blocks(int radius) {
        run("Block dump", client -> {
            if (scanBusy()) {
                return;
            }
            if (radius > BlockScan.WARN_RADIUS) {
                LocalChat.warn("Radius " + radius + " is large; this takes a few seconds. Stay near the spot until it finishes.");
            }
            scan = new BlockScan(client, DumpFiles.loose(), radius);
        });
    }

    void all() {
        run("Full dump", client -> {
            if (scanBusy()) {
                return;
            }
            DumpFiles files = DumpFiles.bundle();
            int highlighted = EntityDumper.dump(client, files, null);
            ChunkDumper.dump(client, files);
            ScoreboardDumper.dump(client, files);
            LocalChat.info("Entities (" + highlighted + " highlighted), chunks and scoreboard dumped; scanning blocks...");
            scan = new BlockScan(client, files, BlockScan.DEFAULT_RADIUS);
        });
    }

    void trackStart() {
        run("Tracking", tracker::start);
    }

    void trackStop() {
        tracker.stop("STILL_LOADED");
    }

    boolean isTracking() {
        return tracker.isRunning();
    }

    void tick(Minecraft client) {
        tracker.tick(client);
        if (scan == null) {
            return;
        }
        if (!scan.isFor(client.level)) {
            scan = null;
            LocalChat.warn("Block scan cancelled: the world changed.");
        } else if (scan.step()) {
            finish(client, scan);
            scan = null;
        }
    }

    void shutdown() {
        if (tracker.isRunning()) {
            tracker.stop("CLIENT_STOPPED");
        }
    }

    private static void finish(Minecraft client, BlockScan finished) {
        finished.write().whenCompleteAsync((ignored, error) -> {
            if (error != null) {
                LocalChat.error("Block dump", error);
            } else if (finished.files().prefix().isEmpty()) {
                LocalChat.saved(finished.files().directory());
            } else {
                LocalChat.saved(finished.files().path("blocks.txt"));
                LocalChat.saved(finished.files().path("blocks-by-y.csv"));
            }
        }, client);
    }

    private boolean scanBusy() {
        if (scan != null) {
            LocalChat.warn("A block scan is still running.");
        }
        return scan != null;
    }

    private static void run(String name, Action action) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) {
            return;
        }
        try {
            action.run(client);
        } catch (IOException | RuntimeException e) {
            LocalChat.error(name, e);
        }
    }
}
