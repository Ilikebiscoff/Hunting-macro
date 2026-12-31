package dev.hollowswaypoints.feature;

import java.util.List;
import java.util.Optional;

/**
 * Something being edited, such as a structure. The menu draws the fields and calls the setters; the form keeps the draft.
 * It keeps working after {@link Menu#close} and {@link Menu#open}, because the menu shows the same form again.
 */
public interface Form {
    String title();

    /** What everybody may want to change: names and switches, no ids and no numbers. */
    List<Field> fields();

    /** Ids and numbers. Shown only if the player switched "Exact numbers" on under Settings > Advanced. */
    default List<Field> exactFields() {
        return List.of();
    }

    /** Goes up whenever {@link #fields} or {@link #exactFields} would return other fields, not when only a value changed. */
    default int version() {
        return 0;
    }

    /** Whether leaving would lose something. */
    boolean isChanged();

    /** Why it cannot be saved as it is, or a remark such as the result of a test. */
    Optional<Outcome> message();

    /** @return false if it could not be saved; then the form stays open and {@link #message} says why */
    boolean save();

    /** True once an action of the form, such as Delete, has made it pointless. */
    default boolean isOver() {
        return false;
    }
}
