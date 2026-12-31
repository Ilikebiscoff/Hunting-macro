package com.nablzz.addons.flint.path.sim;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Runs the collision code of the real Minecraft jar next to the copy in SimPlayer on random boxes. */
class VanillaCodeTest {
    @Test
    void collisionMatchesTheGame() {
        Random r = new Random(1);
        Kind[] kinds = {Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.AIR, Kind.STONE, Kind.GRAVEL, Kind.SLAB, Kind.STAIR_E, Kind.STAIR_N, Kind.FENCE, Kind.CACTUS, Kind.SOUL_SAND};
        int blocked = 0;
        for (int n = 0; n < 60000; n++) {
            SimWorld w = new SimWorld(0, 0, 0, 5, 6, 5, Kind.AIR);
            for (int i = 0; i < w.cells.length; i++) w.cells[i] = (byte) kinds[r.nextInt(kinds.length)].ordinal();
            double x = 1.5 + r.nextDouble() * 2, y = 1 + (r.nextBoolean() ? r.nextInt(3) * 0.5 : r.nextDouble()), z = 1.5 + r.nextDouble() * 2;
            double[] box = {x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3};
            // Inside a block the game's merged shapes differ from single boxes; players are never moved from there.
            if (!w.free(box[0], box[1], box[2], box[3], box[4], box[5])) continue;
            double dx = r.nextGaussian() * 0.4, dy = r.nextGaussian() * 0.4, dz = r.nextGaussian() * 0.4;
            List<VoxelShape> shapes = new ArrayList<>();
            List<double[]> boxes = new ArrayList<>();
            for (int by = 0; by < 6; by++)
                for (int bz = 0; bz < 5; bz++)
                    for (int bx = 0; bx < 5; bx++) {
                        VoxelShape s = Shapes.empty();
                        for (double[] b : w.shape(bx, by, bz)) {
                            s = Shapes.or(s, Shapes.box(b[0], b[1], b[2], b[3], b[4], b[5]));
                            boxes.add(new double[]{bx + b[0], by + b[1], bz + b[2], bx + b[3], by + b[4], bz + b[5]});
                        }
                        if (!s.isEmpty()) shapes.add(s.move(bx, by, bz));
                    }
            // Entity.collideWithShapes is private; this is its loop around the game's own Shapes.collide.
            AABB aabb = new AABB(box[0], box[1], box[2], box[3], box[4], box[5]);
            Vec3 want = new Vec3(dx, dy, dz), done = Vec3.ZERO;
            for (Direction.Axis a : Direction.axisStepOrder(want))
                if (want.get(a) != 0) done = done.with(a, Shapes.collide(a, aabb.move(done), shapes, want.get(a)));
            double[] ours = SimPlayer.slide(boxes, box, dx, dy, dz);
            assertEquals(done.x, ours[0], 1e-9, "x in case " + n);
            assertEquals(done.y, ours[1], 1e-9, "y in case " + n);
            assertEquals(done.z, ours[2], 1e-9, "z in case " + n);
            if (done.x != dx || done.y != dy || done.z != dz) blocked++;
        }
        assertEquals(true, blocked > 2000, "too few collisions tested: " + blocked);
    }

    @Test
    void sineTableMatchesTheGame() {
        for (float a = -20; a < 20; a += 0.0137f) {
            assertEquals(Mth.sin(a), SimPlayer.sin(a), 0);
            assertEquals(Mth.cos(a), SimPlayer.cos(a), 0);
        }
    }
}
