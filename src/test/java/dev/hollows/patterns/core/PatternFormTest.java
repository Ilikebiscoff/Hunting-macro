package dev.hollows.patterns.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PatternFormTest {
    private static final Set<String> KNOWN = Set.of("minecraft:granite", "minecraft:granite_slab", "minecraft:granite_stairs",
            "minecraft:polished_granite", "minecraft:vine", "minecraft:sand", "other:thing");

    private static PatternDef sample() {
        return new PatternDef("Sample", "S", 0x112233, true, List.of(new BlockGroup(List.of("minecraft:granite"), 5, true),
                new BlockGroup(List.of("minecraft:vine"), 1, false)), 1, List.of("minecraft:sand"), 6, 0, 30, 31, 188, "Jungle");
    }

    @Test
    void unchangedFormGivesTheSamePattern() {
        PatternForm.Checked checked = new PatternForm(sample()).check(KNOWN, List.of("Other"));
        assertEquals(List.of(), checked.problems());
        assertEquals(Optional.of(sample()), checked.pattern());
    }

    @Test
    void everyBadFieldIsReported() {
        PatternForm form = new PatternForm(sample());
        form.name = "other";
        form.color = "green";
        form.gap = "4";
        form.minBlocks = "x";
        form.minY = "300";
        form.groups.getFirst().blocks = "granit, vine";
        form.groups.getLast().blocks = " ";
        form.mustNot = "sannd";
        PatternForm.Checked checked = form.check(KNOWN, List.of("Other"));
        assertTrue(checked.pattern().isEmpty());
        assertEquals(8, checked.problems().size(), checked.problems().toString());
        assertTrue(checked.problems().contains("Group 1: Unknown block \"granit\". Did you mean granite?"), checked.problems().toString());
        assertTrue(checked.problems().contains("Must not: Unknown block \"sannd\". Did you mean sand?"));
    }

    @Test
    void insertedBlocksAreNotCountedAsTyped() {
        PatternForm form = new PatternForm(sample());
        form.insert(0, List.of("minecraft:granite", "minecraft:granite_slab"));
        assertEquals("granite, granite_slab", form.groups.getFirst().blocks);
        form.groups.getFirst().blocks += ", granite_stairs";
        PatternDef after = form.check(KNOWN, List.of()).pattern().orElseThrow();
        assertEquals(List.of("minecraft:granite_stairs"), form.typedIds(sample(), after));
    }

    @Test
    void completionTakesTheShortestIdForTheLastEntry() {
        assertEquals(Optional.of("granite"), BlockIds.complete("vine, gran", KNOWN));
        assertEquals(Optional.of("granite_slab"), BlockIds.complete("granite", KNOWN));
        assertEquals(Optional.of("other:thing"), BlockIds.complete("other:t", KNOWN));
        assertEquals(Optional.empty(), BlockIds.complete("vine, ", KNOWN));
        assertEquals(Optional.empty(), BlockIds.complete("zzz", KNOWN));
    }

    @Test
    void parseDropsDuplicatesAndKeepsOtherNamespaces() {
        BlockIds.Parsed parsed = BlockIds.parse("Granite,minecraft:granite  other:thing,,", KNOWN);
        assertEquals(List.of("minecraft:granite", "other:thing"), parsed.ids());
        assertEquals(List.of(), parsed.problems());
    }
}
