package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MarkerBookTest {
    private static final PatternDef GUARDIAN = StarterPatterns.old().getFirst();
    private static final PatternDef CORLEONE = StarterPatterns.old().getLast();
    private long now = 1_000_000_000_000L;
    private final MarkerBook book = new MarkerBook(() -> now);

    private static Match match(PatternDef pattern, int x, int blocks) {
        return new Match(pattern, new Box(x, 100, 0, x + 9, 110, 9), blocks, Map.of());
    }

    @Test
    void sameSpotIsOneWaypointAndOnlyGrows() {
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(match(GUARDIAN, 0, 100), 20));
        assertEquals(MarkerBook.Outcome.KNOWN, book.offer(match(GUARDIAN, 3, 90), 20));
        assertEquals(MarkerBook.Outcome.GROWN, book.offer(match(GUARDIAN, 2, 150), 20));
        assertEquals(List.of(150), book.all().stream().map(Marker::blocks).toList());
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(match(GUARDIAN, 60, 100), 20));
    }

    @Test
    void eachWaypointCarriesItsPatternsNameAndColour() {
        book.offer(match(GUARDIAN, 0, 100), 20);
        // The same place, but another pattern.
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(match(CORLEONE, 0, 100), 20));
        assertEquals(List.of(GUARDIAN.name(), CORLEONE.name()), book.all().stream().map(Marker::pattern).toList());
        assertEquals(List.of(GUARDIAN.color(), CORLEONE.color()), book.all().stream().map(Marker::color).toList());
    }

    @Test
    void theCapIsPerPattern() {
        for (int i = 0; i < 5; i++) {
            book.offer(match(GUARDIAN, i * 100, 100), 3);
        }
        assertEquals(3, book.all().size());
        assertEquals(MarkerBook.Outcome.FULL, book.offer(match(GUARDIAN, 900, 100), 3));
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(match(CORLEONE, 900, 100), 3));
    }

    @Test
    void deletedWaypointsStayAwayUntilForgotten() {
        book.offer(match(GUARDIAN, 0, 100), 20);
        book.remove(book.all().getFirst());
        assertEquals(MarkerBook.Outcome.REMOVED_BY_PLAYER, book.offer(match(GUARDIAN, 1, 120), 20));
        book.forgetRemoved();
        assertEquals(MarkerBook.Outcome.ADDED, book.offer(match(GUARDIAN, 1, 120), 20));
        assertEquals(1, book.clear());
        assertEquals(List.of(), book.all());
    }

    @Test
    void lobbiesAreKeptApartAndForOneDay() {
        book.offer(match(GUARDIAN, 0, 100), 20);
        book.enter("m1A");
        assertEquals(1, book.all().size());
        book.leave();
        assertEquals(0, book.all().size());
        book.enter("m2B");
        assertEquals(0, book.all().size());
        book.offer(match(CORLEONE, 0, 100), 20);
        String json = book.takeUnsaved().orElseThrow();
        assertTrue(book.takeUnsaved().isEmpty());

        MarkerBook restarted = new MarkerBook(() -> now);
        assertTrue(restarted.load(json));
        restarted.enter("m1A");
        assertEquals(GUARDIAN.name(), restarted.all().getFirst().pattern());
        restarted.enter("m2B");
        assertEquals(List.of(CORLEONE.name()), restarted.all().stream().map(Marker::pattern).toList());

        now += MarkerBook.KEEP_MILLIS + 1;
        MarkerBook nextDay = new MarkerBook(() -> now);
        nextDay.load(json);
        nextDay.enter("m1A");
        assertEquals(0, nextDay.all().size());
    }

    @Test
    void renamingAndDroppingAPattern() {
        book.offer(match(GUARDIAN, 0, 100), 20);
        PatternDef renamed = new PatternDef("New", "New label", 1, true, GUARDIAN.groups(), 1, List.of(), 1, 0, 64, 0, 9, "");
        book.restyle(GUARDIAN.name(), renamed);
        assertEquals("New label", book.all().getFirst().label());
        book.dropPattern("New");
        assertEquals(0, book.all().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{", "{\"lobbies\":3}", "{\"lobbies\":null}"})
    void corruptFileIsRefused(String json) {
        assertFalse(book.load(json));
        book.enter("m1A");
        assertEquals(0, book.all().size());
    }

    @Test
    void corruptEntriesAreDropped() {
        assertTrue(book.load("{\"lobbies\":{\"a\":null,\"b\":{\"savedAt\":" + now + "},\"m1A\":{\"savedAt\":" + now
                + ",\"markers\":[null,{\"pattern\":\"x\"}],\"removed\":[{}]}}}"));
        book.enter("m1A");
        assertEquals(0, book.all().size());
    }
}
