package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SidebarTextTest {
    @Test
    void readsAreaAndLobby() {
        List<String> lines = List.of(SidebarText.clean("\u00A7712/30/26 \u00A78m123AB"),
                SidebarText.clean(" \u00A77\u23E3 \u00A75Mithril D\uD83C\uDF89\u00A75eposits"), "Bits: 5");
        assertEquals(Optional.of("Mithril Deposits"), SidebarText.area(lines));
        assertEquals(List.of("Mithril Deposits", "Crystal Hollows"), SidebarText.gateLines(lines, List.of("Area: Crystal Hollows", "x")));
        assertEquals(Optional.of("m123AB"), SidebarText.lobby(lines, List.of()));
        assertEquals(Optional.of("mini12A"), SidebarText.lobby(List.of(), List.of("Server: mini12A")));
    }

    @Test
    void withoutAnAreaLineAllLinesCount() {
        assertEquals(List.of("a", "b"), SidebarText.gateLines(List.of("a", "b"), List.of()));
    }
}
