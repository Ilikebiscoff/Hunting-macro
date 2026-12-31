package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PatternJsonTest {
    @Test
    void savedFileReadsBackUnchanged() {
        Settings settings = new Settings(false, false, 650, 7, 30, 6);
        PatternDef own = new PatternDef("Mine", "Label", 0x0A0B0C, true, List.of(new BlockGroup(List.of("minecraft:stone"), 3, true),
                new BlockGroup(List.of("other:block"), 1, false)), 2, List.of("minecraft:sand"), 5, 900, 40, -10, 90, "Jungle, Magma", List.of(1, 1));
        List<PatternDef> patterns = List.of(StarterPatterns.old().getFirst(), StarterPatterns.old().getLast(), own);
        PatternJson.Loaded loaded = PatternJson.read(PatternJson.write(settings, StarterPatterns.targets(), patterns));
        assertEquals(List.of(), loaded.problems());
        assertEquals(settings, loaded.settings());
        assertEquals(patterns, loaded.patterns());
    }

    @Test
    void oldStartersAreTwoDistinctDisabledPatterns() {
        PatternDef guardian = StarterPatterns.old().get(0);
        PatternDef corleone = StarterPatterns.old().get(1);
        assertFalse(guardian.enabled() || corleone.enabled());
        assertTrue(guardian.isComplete() && corleone.isComplete());
        assertTrue(guardian.color() != corleone.color() && !guardian.label().equals(corleone.label()));
        assertTrue(guardian.name().contains("UNCALIBRATED") && corleone.name().contains("UNCALIBRATED"));
        assertTrue(guardian.isAreaOpen(List.of("Jungle Temple")) && !guardian.isAreaOpen(List.of("Mithril Deposits")));
        assertTrue(corleone.isAreaOpen(List.of("mithril deposits")) && !corleone.isAreaOpen(List.of("Jungle")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "null", "[]", "12", "{", "{\"patterns\":", "not json", "\u0000\uFFFD", "{\"patterns\":{}}", "{}"})
    void unusableFileGivesTheStarters(String text) {
        PatternJson.Loaded loaded = PatternJson.read(text);
        assertEquals(StarterPatterns.all(), loaded.patterns());
        assertEquals(Settings.DEFAULT, loaded.settings());
        assertFalse(loaded.problems().isEmpty());
    }

    @Test
    void anEmptyListStaysEmpty() {
        assertEquals(List.of(), PatternJson.read("{\"version\":1,\"patterns\":[]}").patterns());
    }

    @Test
    void badPartsAreSkippedAndReportedAndGoodOnesKept() {
        PatternJson.Loaded loaded = PatternJson.read("""
                {"version": 1, "settings": {"distance": 99999, "enabled": "yes", "throughWalls": null},
                 "patterns": [7, null, {"label": "no name"}, {"name": "no groups"}, {"name": "groups", "groups": 5},
                  {"name": "ok", "color": "red", "gap": 99, "minY": 50, "maxY": 10, "maxExtent": 1e99, "area": 3, "enabled": true, "sequence": [1, 2],
                   "mustNot": "sand", "groups": [4, {"blocks": ["Granite", "bad id!", 5, null, "granite", {}], "minCount": -4, "grows": false}]},
                  {"name": "OK", "groups": [{"blocks": ["stone"]}]}]}""");
        assertEquals(1, loaded.patterns().size());
        PatternDef ok = loaded.patterns().getFirst();
        assertEquals(List.of(new BlockGroup(List.of("minecraft:granite", "minecraft:5"), 1, true)), ok.groups());
        assertEquals(PatternDef.MAX_GAP, ok.gap());
        assertEquals(PatternDef.MAX_EXTENT, ok.maxExtent());
        assertEquals(10, ok.minY());
        assertEquals(50, ok.maxY());
        assertEquals("", ok.area());
        assertTrue(ok.enabled());
        assertEquals(Settings.MAX_DISTANCE, loaded.settings().distance());
        assertTrue(loaded.settings().enabled());
        assertTrue(loaded.problems().size() >= 12, loaded.problems().toString());
    }

    @Test
    void deepNestingDoesNotCrash() {
        assertFalse(PatternJson.read("[".repeat(200_000)).problems().isEmpty());
    }

    @Test
    void colors() {
        assertEquals("#00FF0A", PatternJson.formatColor(0xFF00FF0A));
        assertEquals(0x55ff55, PatternJson.parseColor(" #55FF55 ").orElseThrow());
        assertTrue(PatternJson.parseColor("#12345").isEmpty());
    }
}
