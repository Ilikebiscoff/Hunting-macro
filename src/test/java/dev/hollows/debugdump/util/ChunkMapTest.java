package dev.hollows.debugdump.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChunkMapTest {
    @Test
    void measuresDirectionsAndRings() {
        ChunkMap map = new ChunkMap(5);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                map.setLoaded(dx, dz, dx >= 0);
            }
        }
        map.setLoaded(4, 0, true);
        assertEquals(4, map.farthest(1, 0));
        assertEquals(2, map.farthestContiguous(1, 0));
        assertEquals(2, map.farthest(-1, -1));
        assertEquals(new ChunkMap.Ring(1, 8, 5, 8), map.ring(1));
        assertEquals(new ChunkMap.Ring(4, 1, 1, 32), map.ring(4));
        assertEquals(4, map.outermostRing());
        assertEquals("o##\noP#\no##\n", map.ascii(1));
        assertEquals(-1, new ChunkMap(3).farthest(1, 0));
    }
}
