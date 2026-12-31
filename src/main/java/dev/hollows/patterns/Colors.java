package dev.hollows.patterns;

import dev.hollows.patterns.core.PatternJson;
import dev.hollowswaypoints.feature.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Colours by name. Any other colour can be typed as a code. */
final class Colors {
    private static final List<String> NAMES = List.of("Green", "Pink", "Yellow", "Aqua", "Orange", "Red", "Blue", "White");
    private static final List<Integer> VALUES = List.of(0x55FF55, 0xFF55FF, 0xFFFF55, 0x55FFFF, 0xFFAA00, 0xFF5555, 0x5599FF, 0xFFFFFF);

    private Colors() {
    }

    /** @param code as typed, like #55FF55 */
    static Field choice(String label, Supplier<String> code, Consumer<String> set) {
        List<String> names = new ArrayList<>(NAMES);
        names.add("Own code");
        return new Field.Choice(label, "Click for the next colour", names, () -> {
            int index = PatternJson.parseColor(code.get()).map(VALUES::indexOf).orElse(-1);
            return index < 0 ? NAMES.size() : index;
        }, index -> set.accept(PatternJson.formatColor(VALUES.get(index % VALUES.size()))));
    }
}
