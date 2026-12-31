package dev.hollowswaypoints;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OldCommandsTest {
    @ParameterizedTest
    @ValueSource(strings = {"hollowwp", "hollowwp gui", "hollowwp add \"a b\" 1 2 3", "hdump", "hdump ", "hdump blocks 10", "hpattern", "hpattern update install"})
    void ownCommandsStayHere(String command) {
        assertTrue(OldCommands.isOld(command));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " hdump", "hdumps", "hpatterns", "hpattern:x", "hollowwpx gui", "HDUMP", "warp hub", "msg a hpattern", "minecraft:hdump", "p hdump"})
    void everythingElseIsLeftAlone(String command) {
        assertFalse(OldCommands.isOld(command));
    }
}
