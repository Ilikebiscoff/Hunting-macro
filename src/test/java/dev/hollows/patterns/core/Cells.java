package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds section snapshots block by block. */
final class Cells {
    private final Map<Long, Map<Integer, String>> sections = new LinkedHashMap<>();
    private final Map<Long, int[]> positions = new HashMap<>();

    Cells set(int x, int y, int z, String block) {
        long key = SectionCells.key(x >> 4, y >> 4, z >> 4);
        positions.put(key, new int[] {x >> 4, y >> 4, z >> 4});
        sections.computeIfAbsent(key, k -> new HashMap<>()).put(SectionCells.index(x, y, z), "minecraft:" + block);
        return this;
    }

    Cells fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        for (int x = x1; x <= x2; x++) {
            for (int y = y1; y <= y2; y++) {
                for (int z = z1; z <= z2; z++) {
                    set(x, y, z, block);
                }
            }
        }
        return this;
    }

    List<SectionCells> build() {
        List<SectionCells> result = new ArrayList<>();
        sections.forEach((key, blocks) -> {
            byte[] codes = new byte[SectionCells.SIZE];
            List<String> palette = new ArrayList<>();
            blocks.forEach((index, id) -> {
                if (!palette.contains(id)) {
                    palette.add(id);
                }
                codes[index] = (byte) (palette.indexOf(id) + 1);
            });
            int[] at = positions.get(key);
            result.add(new SectionCells(at[0], at[1], at[2], codes, palette.toArray(String[]::new)));
        });
        return result;
    }
}
