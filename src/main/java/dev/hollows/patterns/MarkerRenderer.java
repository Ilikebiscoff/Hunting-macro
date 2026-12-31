package dev.hollows.patterns;

import dev.hollows.patterns.core.Box;
import dev.hollows.patterns.core.Marker;
import dev.hollows.patterns.core.OrderChain;
import dev.hollows.patterns.core.OrderRecorder;
import dev.hollows.patterns.core.Succession.Spot;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.SimpleGizmoCollector;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws each waypoint as a box, a beam and a label with the distance, in the style of Hollows Waypoints. */
final class MarkerRenderer {
    private static final double BEAM_TOP = 320;
    private static final double BEAM_HALF_WIDTH = 0.15;
    /** Through walls, far waypoints are drawn this close at the same apparent size, inside the view frustum. */
    private static final double DRAW_DISTANCE = 48;
    private static final double LABEL_DISTANCE = 12;
    private static final float LABEL_SCALE_PER_BLOCK = 0.075F;
    private static final double PICK_MARGIN = 0.01;
    private static final float LINE_WIDTH = 2.5F;
    private static final int RECORDING_COLOR = 0x55FFFF;
    private static final int TOO_FAR_COLOR = 0xFF4040;
    /** A little less than a block high, so that the numbers of a vertical column do not overlap. */
    private static final float NUMBER_SCALE = 0.9F;
    /** Darkens a numbered block, so that the white number stands out. */
    private static final int NUMBER_BACKGROUND = 0x70000000;
    private static final int OPAQUE = 0xFF000000;
    private static final int HALF = 0x80000000;
    private static final int FAINT = 0x20000000;

    private final SimpleGizmoCollector collector = new SimpleGizmoCollector();
    private int drawn;
    private int numbered;

    void render(Minecraft client, Vec3 camera, List<Marker> markers, int maxDistance, boolean throughWalls, Optional<BlockSelect.Highlight> pick,
                List<OrderChain> orders, List<OrderRecorder.Step> recording) {
        drawn = 0;
        numbered = 0;
        if (markers.isEmpty() && pick.isEmpty() && orders.isEmpty() && recording.isEmpty()) {
            return;
        }
        try (Gizmos.TemporaryCollection _ = Gizmos.withCollector(collector)) {
            for (Marker marker : markers) {
                double distance = marker.box().centerDistance(camera.x, camera.y, camera.z);
                if (distance <= maxDistance) {
                    draw(marker, camera, distance, throughWalls);
                    drawn++;
                }
            }
            for (OrderChain order : orders) {
                for (int i = 0; i < order.spots().size(); i++) {
                    number(order.spots(), i, order.color(), order.color(), camera, throughWalls);
                }
            }
            List<Spot> recorded = recording.stream().map(OrderRecorder.Step::spot).toList();
            for (int i = 0; i < recorded.size(); i++) {
                boolean reached = i == 0 || recording.get(i - 1).reaches(recording.get(i));
                number(recorded, i, RECORDING_COLOR, reached ? RECORDING_COLOR : TOO_FAR_COLOR, camera, true);
            }
            pick.ifPresent(block -> Gizmos.cuboid(new AABB(block.pos()).inflate(PICK_MARGIN),
                    GizmoStyle.strokeAndFill(OPAQUE | block.color(), LINE_WIDTH, FAINT | block.color())).setAlwaysOnTop());
        }
        client.levelRenderer.addMainThreadGizmos(collector.drainGizmos());
    }

    /** How many waypoints the last frame showed. */
    int drawn() {
        return drawn;
    }

    /** How many ordered blocks the last frame showed. */
    int numbered() {
        return numbered;
    }

    /** A box around one block of an order, its number, and a line from the block before it. */
    private void number(List<Spot> spots, int index, int color, int lineColor, Vec3 camera, boolean throughWalls) {
        Spot spot = spots.get(index);
        Vec3 center = center(spot);
        finish(Gizmos.cuboid(new AABB(spot.x(), spot.y(), spot.z(), spot.x() + 1, spot.y() + 1, spot.z() + 1).inflate(PICK_MARGIN),
                GizmoStyle.strokeAndFill(OPAQUE | color, LINE_WIDTH, NUMBER_BACKGROUND)), throughWalls);
        if (index > 0) {
            finish(Gizmos.line(center(spots.get(index - 1)), center, OPAQUE | lineColor, LINE_WIDTH), throughWalls);
        }
        double distance = center.distanceTo(camera);
        // In front of the box and the lines.
        Vec3 label = distance < 2 ? center : center.add(camera.subtract(center).scale(1 / distance));
        finish(Gizmos.billboardText(Integer.toString(index + 1), label, TextGizmo.Style.whiteAndCentered().withScale(NUMBER_SCALE)), throughWalls);
        numbered++;
    }

    private static Vec3 center(Spot spot) {
        return new Vec3(spot.x() + 0.5, spot.y() + 0.5, spot.z() + 0.5);
    }

    private static void draw(Marker marker, Vec3 camera, double distance, boolean throughWalls) {
        Box b = marker.box();
        double scale = throughWalls ? Math.min(1, DRAW_DISTANCE / Math.max(distance, 1)) : 1;
        Vec3 min = toward(camera, new Vec3(b.minX(), b.minY(), b.minZ()), scale);
        Vec3 max = toward(camera, new Vec3(b.maxX() + 1, b.maxY() + 1, b.maxZ() + 1), scale);
        Vec3 center = toward(camera, new Vec3(b.centerX(), b.centerY(), b.centerZ()), scale);
        finish(Gizmos.cuboid(new AABB(min, max), GizmoStyle.strokeAndFill(OPAQUE | marker.color(), LINE_WIDTH, FAINT | marker.color())), throughWalls);

        double top = Math.max(camera.y + (BEAM_TOP - camera.y) * scale, max.y + 1);
        finish(Gizmos.cuboid(new AABB(center.x - BEAM_HALF_WIDTH, center.y, center.z - BEAM_HALF_WIDTH,
                center.x + BEAM_HALF_WIDTH, top, center.z + BEAM_HALF_WIDTH), GizmoStyle.fill(HALF | marker.color())), throughWalls);

        Vec3 offset = center.subtract(camera);
        double labelDistance = throughWalls ? Math.min(offset.length(), LABEL_DISTANCE) : offset.length();
        Vec3 label = camera.add(offset.normalize().scale(labelDistance));
        float textScale = (float) Math.max(labelDistance, 4) * LABEL_SCALE_PER_BLOCK;
        finish(Gizmos.billboardText(marker.label() + (marker.target().isEmpty() ? "" : " (possible)") + " [" + Math.round(distance) + "m]", label,
                TextGizmo.Style.forColorAndCentered(OPAQUE | marker.color()).withScale(textScale)), throughWalls);
    }

    private static void finish(GizmoProperties gizmo, boolean throughWalls) {
        if (throughWalls) {
            gizmo.setAlwaysOnTop();
        }
    }

    private static Vec3 toward(Vec3 camera, Vec3 point, double scale) {
        return camera.add(point.subtract(camera).scale(scale));
    }
}
