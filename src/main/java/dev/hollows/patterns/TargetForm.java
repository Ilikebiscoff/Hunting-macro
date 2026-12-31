package dev.hollows.patterns;

import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.PatternJson;
import dev.hollows.patterns.core.TargetDef;
import dev.hollowswaypoints.feature.Field;
import dev.hollowswaypoints.feature.Form;
import dev.hollowswaypoints.feature.Outcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Edits what the structures of a target share. */
final class TargetForm implements Form {
    static final String AREA_HINT = "Search only where the sidebar says this";

    private final PatternController controller;
    /** Null for a new target. */
    private final TargetDef original;
    private final boolean ownColor;
    private String name;
    private String color;
    private String area;
    private boolean changed;
    private boolean over;

    /** @param ownColor false for a boss of the Home page, whose one colour is on the Settings page */
    TargetForm(PatternController controller, TargetDef original, boolean ownColor) {
        this.controller = controller;
        this.ownColor = ownColor;
        this.original = original;
        name = original == null ? "" : original.name();
        color = PatternJson.formatColor(original == null ? 0xFFAA00 : original.color());
        area = original == null ? "" : original.area();
    }

    @Override
    public String title() {
        return original == null ? "New group" : original.name();
    }

    @Override
    public List<Field> fields() {
        List<Field> fields = new ArrayList<>(List.of(
                new Field.Text("Name", "Shown at the waypoints of its structures", 80, () -> name, value -> {
                    name = value;
                    changed = true;
                }),
                !ownColor ? new Field.Note(() -> "Its colour is under Settings, Colours") : Colors.choice("Colour", () -> color, value -> {
                    color = value;
                    changed = true;
                }),
                new Field.Text("Area", AREA_HINT, 200, () -> area, value -> {
                    area = value;
                    changed = true;
                })));
        if (original != null) {
            fields.add(new Field.Action("Delete group", "Deletes it with all its structures", true, () -> {
                current().ifPresent(controller::deleteTarget);
                over = true;
            }));
        }
        return fields;
    }

    @Override
    public List<Field> exactFields() {
        return !ownColor ? List.of() : List.of(new Field.Text("Colour code", "Like #55FF55", 12, () -> color, value -> {
            color = value;
            changed = true;
        }));
    }

    @Override
    public boolean isChanged() {
        return changed;
    }

    @Override
    public boolean isOver() {
        return over;
    }

    private Optional<TargetDef> current() {
        return original == null ? Optional.empty()
                : controller.targets().stream().filter(target -> target.name().equalsIgnoreCase(original.name())).findFirst();
    }

    @Override
    public Optional<Outcome> message() {
        return problem().map(text -> new Outcome(false, text));
    }

    private Optional<String> problem() {
        if (name.isBlank()) {
            return Optional.of("It needs a name");
        }
        if (PatternJson.parseColor(color).isEmpty()) {
            return Optional.of("Colour must look like #55FF55");
        }
        // Two patterns must not end up with the same full name.
        TargetDef before = current().orElse(null);
        boolean taken = controller.targets().stream().anyMatch(other -> !other.equals(before) && other.name().equalsIgnoreCase(name.strip()));
        List<String> names = controller.patterns().stream().map(pattern -> before != null && before.owns(pattern)
                ? pattern.withTarget(name.strip(), 0, "") : pattern).map(PatternDef::fullName).map(full -> full.toLowerCase(Locale.ROOT)).toList();
        return taken || names.stream().distinct().count() < names.size() ? Optional.of("That name is taken") : Optional.empty();
    }

    @Override
    public boolean save() {
        if (problem().isPresent()) {
            return false;
        }
        TargetDef before = current().orElse(null);
        controller.saveTarget(before, new TargetDef(name, before != null && !ownColor ? before.color() : PatternJson.parseColor(color).orElseThrow(), before == null || before.enabled(), area));
        changed = false;
        return true;
    }
}
