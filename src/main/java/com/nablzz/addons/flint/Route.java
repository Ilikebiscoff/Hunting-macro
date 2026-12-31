package com.nablzz.addons.flint;

import com.nablzz.addons.flint.path.Point;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The way from the warp to the mines: learned from a trip that worked, or recorded by the player walking it once. */
final class Route {
    private static final double GAP = 3;
    private static final Gson GSON = new Gson();

    private List<Point> points = new ArrayList<>();
    private List<Point> trail = new ArrayList<>();
    private boolean recording;
    /** Part of the trail was teleported, so it is not a way to walk. */
    private boolean gaps;

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("flint-macro-route.json");
    }

    void load() {
        try {
            if (!Files.exists(file())) return;
            List<Point> p = GSON.fromJson(Files.readString(file()), new TypeToken<List<Point>>() {}.getType());
            if (p != null) points = new ArrayList<>(p);
        } catch (IOException | RuntimeException e) {
            Chat.log("route file unreadable: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.writeString(file(), GSON.toJson(points));
        } catch (IOException e) {
            Chat.log("route not saved: " + e.getMessage());
        }
    }

    int size() {
        return points.size();
    }

    boolean recording() {
        return recording;
    }

    void clear() {
        points = new ArrayList<>();
        save();
    }

    /** Starts recording, or stops and keeps what was walked. */
    void toggleRecording() {
        recording = !recording;
        if (recording) {
            trail = new ArrayList<>();
            Chat.msg("Recording. Walk from the warp to the gravel, then stop recording.");
        } else if (trail.size() < 3) {
            Chat.msg("Route too short, nothing saved.");
        } else {
            points = trail;
            save();
            Chat.msg("Route saved with " + points.size() + " points.");
        }
    }

    void startTrail() {
        if (recording) return;
        trail = new ArrayList<>();
        gaps = false;
    }

    /** The macro teleported on this trip: do not learn it. */
    void teleported() {
        gaps = true;
    }

    /** Adds where we are to the current trail. */
    void step(Point at) {
        if (trail.isEmpty() || trail.get(trail.size() - 1).distance(at) >= GAP) trail.add(at);
    }

    /** The trip arrived: remember it unless there is a route already. */
    void arrived() {
        if (recording || !points.isEmpty() || trail.size() < 5 || gaps) return;
        points = trail;
        trail = new ArrayList<>();
        save();
        Chat.log("learned the way to the mines (" + points.size() + " points)");
    }

    /** The point to walk to next: a few points past the closest one. Null when the route is not near. */
    Point ahead(Point at) {
        int i = index(at);
        return i < 0 ? null : points.get(i);
    }

    /** The points that come after {@link #ahead}; a teleport can skip along them. */
    List<Point> after(Point at) {
        int i = index(at);
        return i < 0 ? List.of() : List.copyOf(points.subList(i + 1, points.size()));
    }

    private int index(Point at) {
        int best = -1;
        double bd = 12;
        for (int i = 0; i < points.size(); i++) {
            double d = points.get(i).distance(at);
            if (d <= bd) {
                bd = d;
                best = i;
            }
        }
        return best < 0 || best >= points.size() - 2 ? -1 : Math.min(points.size() - 1, best + 6);
    }
}
