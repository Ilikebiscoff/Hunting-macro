package dev.hollows.debugdump.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TrackLogTest {
    private static final UUID ID = new UUID(1, 2);

    private static TrackLog.Sample mob(String name, float health) {
        return new TrackLog.Sample(7, ID, "minecraft:zombie", name, "", 0, 0, 0, health);
    }

    private static TrackLog.Viewer at(double x) {
        return new TrackLog.Viewer(x, 0, 0);
    }

    private static String cell(String row, String column) {
        return row.split(",", -1)[Arrays.asList(TrackLog.CSV_HEADER.split(",")).indexOf(column)];
    }

    @Test
    void recordsFirstAndLastSeenDistance() {
        TrackLog log = new TrackLog();
        assertTrue(log.tick(0, at(5), List.of()).isEmpty());
        List<String> appear = log.tick(1, at(10), List.of(mob("", 20)));
        assertEquals("APPEAR", cell(appear.getFirst(), "event"));
        assertTrue(log.tick(2, at(40), List.of(mob("Sludge", 20))).isEmpty());
        assertTrue(log.tick(3, at(30), List.of(mob("", 20))).isEmpty());

        String removal = log.tick(4, at(31), List.of()).getFirst();
        assertEquals("REMOVE", cell(removal, "event"));
        assertEquals("Sludge", cell(removal, "name"));
        assertEquals("10.00", cell(removal, "first_dist_3d"));
        assertEquals("30.00", cell(removal, "last_dist_3d"));
        assertEquals("31.00", cell(removal, "removal_dist_3d"));
        assertEquals("40.00", cell(removal, "max_dist_3d"));
        assertTrue(log.summary().getFirst().contains("removed : n=1  min=30.00"));
    }

    @Test
    void baselineDeathsAndLevelChangesAreNotRangeRemovals() {
        TrackLog log = new TrackLog();
        assertEquals("PRESENT_AT_START", cell(log.tick(0, at(1), List.of(mob("a", 0))).getFirst(), "event"));
        assertEquals("REMOVE_DEAD", cell(log.tick(1, at(1), List.of()).getFirst(), "event"));
        log.tick(2, at(1), List.of(mob("a", 20)));
        assertEquals("LEVEL_CHANGED", cell(log.closeAll("LEVEL_CHANGED", 3).getFirst(), "event"));
        assertEquals("PRESENT_AT_START", cell(log.tick(4, at(1), List.of(mob("a", 20))).getFirst(), "event"));
        assertEquals(1, log.removed());
        assertTrue(log.summary().getFirst().contains("removed : none"));
    }
}
