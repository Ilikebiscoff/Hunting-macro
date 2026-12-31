package com.nablzz.addons.safety;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SafetyLogicTest {
    @Test
    void onlyPlainConnectionLossesAreLost() {
        assertEquals(Disconnect.LOST, Disconnect.of("Connection Lost Timed out"));
        assertEquals(Disconnect.LOST, Disconnect.of("Connection Lost Internal Exception: java.net.SocketException: Connection reset"));
        assertEquals(Disconnect.LOST, Disconnect.of("Failed to connect to the server Connection refused: no further information"));
        assertEquals(Disconnect.LOST, Disconnect.of("Connection Lost Disconnected"));
        assertEquals(Disconnect.LOST, Disconnect.of("§cThis proxy is restarting."));
    }

    @Test
    void kicksAndBansAreNot() {
        assertEquals(Disconnect.BANNED, Disconnect.of("You are temporarily §lbanned§r for 29d. Reason: Cheating through the use of unfair game advantages. Ban ID: #1"));
        assertEquals(Disconnect.BANNED, Disconnect.of("Your account has a security alert"));
        assertEquals(Disconnect.OTHER_LOGIN, Disconnect.of("Connection Lost You logged in from another location"));
        assertEquals(Disconnect.KICKED, Disconnect.of("Connection Lost You have been kicked: Timed out"));
        assertEquals(Disconnect.KICKED, Disconnect.of("Connection Lost Something nobody has seen before"));
        assertEquals(Disconnect.KICKED, Disconnect.of("Connection Lost"));
    }

    @Test
    void waitsLongerAfterEveryTry() {
        assertEquals(10_000, Disconnect.delayMs(0));
        assertEquals(40_000, Disconnect.delayMs(2));
        assertEquals(120_000, Disconnect.delayMs(50));
    }

    @Test
    void findsYourNameInOtherPlayersMessages() {
        assertEquals("Bob", NameMention.by("§b[MVP§c+§b] Bob§f: hey sam_1!", "Sam_1"));
        assertEquals("Bob", NameMention.by("[213] ♫ [MVP+] Bob: sam_1", "Sam_1"));
        assertEquals("Bob", NameMention.by("Guild > [VIP] Bob [Officer]: is Sam_1 on?", "Sam_1"));
        assertEquals("Bob", NameMention.by("From [VIP] Bob: Sam_1?", "Sam_1"));
    }

    @Test
    void ignoresOtherLines() {
        assertNull(NameMention.by("[MVP+] Sam_1: I am Sam_1", "Sam_1"));
        assertNull(NameMention.by("To [VIP] Bob: Sam_1 here", "Sam_1"));
        assertNull(NameMention.by("[NPC] Fred: hello Sam_1", "Sam_1"));
        assertNull(NameMention.by("Sam_1 found a Rare Drop", "Sam_1"));
        assertNull(NameMention.by("Bob: Sam_12 and xSam_1", "Sam_1"));
        assertNull(NameMention.by("Bob: hello", "Sam_1"));
    }

    @Test
    void historyKeepsTheNewestTwenty() {
        EventLog log = new EventLog();
        for (int i = 0; i < 25; i++) log.add(i, "e" + i, "m", "");
        assertEquals(20, log.list().size());
        assertEquals("e24", log.list().get(0).what());
        assertEquals("e5", log.list().get(19).what());
        log.clear();
        assertEquals(0, log.list().size());
    }
}
