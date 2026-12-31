package dev.hollowswaypoints.feature;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** One line of a {@link Form}. Labels are unique within the form; a hint is one short line. */
public sealed interface Field {
    String label();

    String hint();

    /** @param complete what Tab would add to the typed text, such as the rest of a block id; empty = nothing */
    record Text(String label, String hint, int maxLength, Supplier<String> value, Consumer<String> set,
                UnaryOperator<String> complete) implements Field {
        public Text(String label, String hint, int maxLength, Supplier<String> value, Consumer<String> set) {
            this(label, hint, maxLength, value, set, typed -> "");
        }
    }

    record Switch(String label, String hint, BooleanSupplier value, Consumer<Boolean> set) implements Field {
    }

    /** A click takes the next option. */
    record Choice(String label, String hint, List<String> options, IntSupplier index, IntConsumer set) implements Field {
    }

    /** @param confirm whether to ask first, because something is lost */
    record Action(String label, String hint, boolean confirm, Runnable run) implements Field {
    }

    /** Up to three actions side by side. */
    record Actions(List<Action> actions) implements Field {
        @Override
        public String label() {
            return actions.getFirst().label();
        }

        @Override
        public String hint() {
            return "";
        }
    }

    /** A folded list from which the player picks one, such as the identified blocks. */
    record Pick(String label, String hint, Supplier<List<String>> options, Consumer<String> pick) implements Field {
    }

    /** Text only. */
    record Note(Supplier<String> text) implements Field {
        @Override
        public String label() {
            return text.get();
        }

        @Override
        public String hint() {
            return "";
        }
    }
}
