package dev.hollows.debugdump.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TextUtilTest {
    @Test
    void stripsFormattingAndInvisibleCharacters() {
        assertEquals("[Lv100] Key Guardian 5/10\u2764",
                TextUtil.strip("\u00A78[\u00A77Lv100\u00A78] \u00A7cKey Guardian\u00A7r \u00A7a5\u00A7f/\u00A7a10\u00A7c\u2764\u200B "));
        assertEquals("", TextUtil.strip(null));
        assertEquals("trailing \u00A7", TextUtil.strip("trailing \u00A7"));
    }

    @Test
    void sidebarStripRemovesHiddenEmojiButKeepsAreaSymbol() {
        assertEquals("\u23E3 Crystal Hollows", TextUtil.stripSidebar(" \u00A77\u23E3 \u00A75Crystal H\uD83C\uDF89\u00A75ollows"));
    }

    @Test
    void highlightPrefersTheMostSpecificName() {
        assertEquals(Optional.of("Key Guardian"), TextUtil.highlight("\u00A7cKey \u00A7cGuardian"));
        assertEquals(Optional.of("Guardian"), TextUtil.highlight("Elder Guardian"));
        assertEquals(Optional.of("Corleone"), TextUtil.highlight("Boss Corleone"));
        assertEquals(Optional.of("Team Treasurite"), TextUtil.highlight("Team Treasurite"));
        assertEquals(Optional.empty(), TextUtil.highlight("Sludge"));
    }

    @Test
    void findsLobbyAndArea() {
        List<String> lines = List.of("SKYBLOCK", "12/30/26 m123AB", "\u23E3 Jungle Temple", "Purse: 1,000m");
        assertEquals(Optional.of("m123AB"), TextUtil.findLobby(lines));
        assertEquals(Optional.of("mini12A"), TextUtil.findLobby(List.of("Server: mini12A")));
        assertEquals(Optional.empty(), TextUtil.findLobby(List.of("Purse: 100m", "8:30am")));
        assertEquals(Optional.of("Jungle Temple"), TextUtil.findArea(lines));
    }

    @Test
    void csvEscapesAndIgnoresLocale() {
        Locale previous = Locale.getDefault();
        Locale.setDefault(Locale.GERMANY);
        try {
            assertEquals("1.50,\"a,\"\"b\"\"\",,7", TextUtil.csvRow(1.5, "a,\"b\"", null, 7));
        } finally {
            Locale.setDefault(previous);
        }
    }
}
