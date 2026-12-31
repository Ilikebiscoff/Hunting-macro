package dev.hollowswaypoints;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.SimpleGizmoCollector;
import net.minecraft.gizmos.Gizmos.TemporaryCollection;
import net.minecraft.gizmos.TextGizmo.Style;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class WaypointRenderer {
    private static final double BEAM_TOP = 320.0;
    private static final double BEAM_HALF_WIDTH = 0.15;
    private static final double MAX_DRAW_DISTANCE = 48.0;
    private static final double LABEL_DISTANCE = 12.0;
    private static final float LABEL_SCALE_PER_BLOCK = 0.075F;
    private final Config config;
    private final SimpleGizmoCollector collector = new SimpleGizmoCollector();
    private int drawn;

    WaypointRenderer(Config config) {
        this.config = config;
    }

    void render(Minecraft client, Vec3 camera, List<Waypoint> waypoints) {
        drawn = 0;
        if (waypoints.isEmpty()) {
            return;
        }
        try (TemporaryCollection ignored = Gizmos.withCollector(collector)) {
            for (Waypoint waypoint : waypoints) {
                draw(waypoint, camera);
            }
        }

        client.levelRenderer.addMainThreadGizmos(collector.drainGizmos());
    }

    static boolean visible(double distance, int max) {
        return distance <= max;
    }

    int drawn() {
        return drawn;
    }

    private void draw(Waypoint w, Vec3 camera) {
        int rgb = w.color() & 0xFFFFFF;
        Vec3 center = new Vec3(Math.floor(w.x()) + 0.5, Math.floor(w.y()) + 0.5, Math.floor(w.z()) + 0.5);
        double distance = center.distanceTo(camera);
        if (!visible(distance, config.showDistance)) {
            return;
        }
        drawn++;
        double shrink = Math.min(1.0, MAX_DRAW_DISTANCE / Math.max(distance, 1.0));
        Vec3 box = camera.add(center.subtract(camera).scale(shrink));
        if (config.box) {
            Gizmos.cuboid(AABB.ofSize(box, 1.0, 1.0, 1.0), GizmoStyle.strokeAndFill(0xFF000000 | rgb, 2.5F, 0x40000000 | rgb)).setAlwaysOnTop();
        }

        if (config.beam) {
            double top = camera.y + (BEAM_TOP - camera.y) * shrink;
            Gizmos.cuboid(
                    new AABB(box.x - BEAM_HALF_WIDTH, box.y + 0.5, box.z - BEAM_HALF_WIDTH, box.x + BEAM_HALF_WIDTH, Math.max(top, box.y + 1.5), box.z + BEAM_HALF_WIDTH), GizmoStyle.fill(0x80000000 | rgb)
                )
                .setAlwaysOnTop();
        }

        Vec3 offset = box.add(0.0, 1.7, 0.0).subtract(camera);
        double labelDistance = Math.min(offset.length(), LABEL_DISTANCE);
        Vec3 label = camera.add(offset.normalize().scale(labelDistance));
        float scale = (float)Math.max(labelDistance, 4.0) * LABEL_SCALE_PER_BLOCK * config.labelSize;
        Gizmos.billboardText(w.name() + " [" + Math.round(distance) + "m]", label, Style.forColorAndCentered(0xFF000000 | rgb).withScale(scale))
            .setAlwaysOnTop();
    }
}
