package dev.hollows.patterns;

import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.BlockLibrary;
import dev.hollows.patterns.core.ColumnDef;
import dev.hollows.patterns.core.OrderRecorder;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.PatternForm;
import dev.hollows.patterns.core.ShareText;
import dev.hollows.patterns.core.Succession;
import dev.hollows.patterns.core.TargetDef;
import dev.hollowswaypoints.feature.Field;
import dev.hollowswaypoints.feature.Form;
import dev.hollowswaypoints.feature.Outcome;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

/** Edits one pattern: a structure of a target, or one on its own. */
final class StructureForm implements Form {
    private static final int MAX_NAME = 80;
    private static final int MAX_TEXT = 8000;
    private static final int MAX_NUMBER = 12;
    private static final String NO_TARGET = "None";

    private final PatternController controller;
    private final BlockSelect select;
    /** Null for a new pattern. */
    private final PatternDef original;
    private final PatternDef start;
    private final PatternForm form;
    /** The block group or column step being edited. */
    private int part;
    private int version;
    private boolean changed;
    private boolean over;
    private Outcome notice;
    private PatternForm.Checked checked;
    /** Whether the test report belongs to this form. */
    private boolean tested;

    private StructureForm(PatternController controller, BlockSelect select, PatternDef original, PatternDef start) {
        this.controller = controller;
        this.select = select;
        this.original = original;
        this.start = start;
        this.form = new PatternForm(start);
        if (!start.column().note().isEmpty()) {
            notice = new Outcome(true, "Block list " + start.column().note());
        } else if (!start.isComplete()) {
            notice = new Outcome(true, "Still empty. Go to the real structure and press Record blocks");
        }
        check();
    }

    static StructureForm edit(PatternController controller, BlockSelect select, PatternDef pattern) {
        return new StructureForm(controller, select, pattern, pattern);
    }

    /** @param target null for a pattern on its own */
    static StructureForm create(PatternController controller, BlockSelect select, TargetDef target) {
        List<String> taken = controller.patterns().stream().filter(pattern -> target == null || target.owns(pattern)).map(PatternDef::name).toList();
        PatternDef blank = PatternDef.blank(Succession.freeName("Structure", taken));
        return new StructureForm(controller, select, null,
                target == null ? blank : blank.withTarget(target.name(), target.color(), target.area()));
    }

    /** For a recording that was not started from a form. */
    static StructureForm recorded(PatternController controller, BlockSelect select, List<OrderRecorder.Step> steps) {
        StructureForm created = create(controller, select, null);
        created.applyOrder(steps);
        return created;
    }

    @Override
    public String title() {
        return original == null ? "New structure" : original.fullName();
    }

    private Optional<TargetDef> target() {
        return controller.targets().stream().filter(target -> target.name().equalsIgnoreCase(form.target)).findFirst();
    }

    // ---- fields ----

    @Override
    public List<Field> fields() {
        List<Field> fields = new ArrayList<>();
        fields.add(text("Name", "What you call this structure", MAX_NAME, () -> form.name, value -> form.name = value));
        fields.add(new Field.Switch("Look for it", "Search for this structure", () -> form.enabled, on -> change(() -> form.enabled = on)));
        List<String> targets = new ArrayList<>(List.of(NO_TARGET));
        controller.targets().forEach(target -> targets.add(target.name()));
        fields.add(new Field.Choice("Belongs to", "The boss that may spawn there. Click for the next", targets,
                () -> target().map(target -> controller.targets().indexOf(target) + 1).orElse(0), index -> {
                    change(() -> form.target = index == 0 ? "" : targets.get(index));
                    version++;
                }));
        if (target().isEmpty()) {
            fields.add(text("Label", "The text at the waypoint", MAX_NAME, () -> form.label, value -> form.label = value));
            fields.add(Colors.choice("Colour", () -> form.color, value -> change(() -> form.color = value)));
            fields.add(text("Area", TargetForm.AREA_HINT, 200, () -> form.area, value -> form.area = value));
        }
        fields.add(new Field.Switch("Number the blocks", "Shows numbers on the blocks it found", () -> form.showOrder,
                on -> change(() -> form.showOrder = on)));
        fields.add(new Field.Actions(List.of(
                new Field.Action("Record blocks", "Middle-click its blocks in order, in the world", false, this::record),
                new Field.Action("Try it", "Searches around you now, without waypoints", false, this::test))));
        if (original != null) {
            fields.add(new Field.Actions(List.of(
                    new Field.Action("Copy", "Makes a second one, switched off", false, this::duplicate),
                    new Field.Action("Delete", "Deletes this structure and its waypoints", true, this::delete))));
        }
        return fields;
    }

    @Override
    public List<Field> exactFields() {
        List<Field> fields = new ArrayList<>();
        if (target().isEmpty()) {
            fields.add(text("Colour code", "Like #55FF55", MAX_NUMBER, () -> form.color, value -> form.color = value));
        }
        if (form.column == null) {
            clusterFields(fields);
        } else {
            columnFields(fields);
        }
        return fields;
    }

    private void clusterFields(List<Field> fields) {
        fields.add(number("Gap", "0 = blocks must touch, up to 3 blocks between", () -> form.gap, value -> form.gap = value));
        fields.add(number("Fewest blocks", "In the whole structure", () -> form.minBlocks, value -> form.minBlocks = value));
        fields.add(number("Most blocks", "In the whole structure. 0 = no limit", () -> form.maxBlocks, value -> form.maxBlocks = value));
        fields.add(number("Longest side", "In blocks", () -> form.maxExtent, value -> form.maxExtent = value));
        heights(fields, "Lowest height to search", "Highest height to search");
        fields.add(ids("Must not touch", "No match if one of these is in or next to it", () -> form.mustNot, value -> form.mustNot = value));
        fields.add(text("Order", "Group numbers like 1, 2, 1. Empty = any order", 400, () -> form.sequence, value -> form.sequence = value));
        fields.add(new Field.Note(() -> "Block group " + (part + 1) + " of " + form.groups.size()));
        fields.add(new Field.Actions(List.of(
                new Field.Action("Next group", "Shows the next block group", false, () -> show(part + 1)),
                new Field.Action("Add group", "Adds an empty block group", false, this::addGroup),
                new Field.Action("Remove group", "Removes this block group", true, this::removeGroup))));
        PatternForm.GroupForm group = form.groups.get(part);
        fields.add(ids("Blocks", "Block ids with commas. Tab completes", () -> group.blocks, value -> group.blocks = value));
        fields.add(number("Needed", "How many of this group's blocks", () -> group.minCount, value -> group.minCount = value));
        fields.add(new Field.Switch("Forms the structure", "Off = counts only where it touches the rest", () -> group.grows,
                on -> change(() -> group.grows = on)));
        inserting(fields);
    }

    private void columnFields(List<Field> fields) {
        PatternForm.ColumnForm column = form.column;
        fields.add(number("X from", "Lowest X where it may stand", () -> column.minX, value -> column.minX = value));
        fields.add(number("X to", "Highest X where it may stand", () -> column.maxX, value -> column.maxX = value));
        fields.add(number("Z from", "Lowest Z where it may stand", () -> column.minZ, value -> column.minZ = value));
        fields.add(number("Z to", "Highest Z where it may stand", () -> column.maxZ, value -> column.maxZ = value));
        heights(fields, "Lowest height of the first step", "Highest height of the last needed step");
        fields.add(text("Waypoint at", "Distance from step 1 as x y z", 40, () -> column.offset, value -> column.offset = value));
        fields.add(number("Steps needed", "Counted from the lowest", () -> column.required, value -> column.required = value));
        fields.add(new Field.Note(() -> "Step " + (part + 1) + " of " + form.parts() + ". Step 1 is the lowest block"));
        fields.add(new Field.Actions(List.of(
                new Field.Action("Step below", "Shows the step below this one", false, () -> show(part - 1)),
                new Field.Action("Step above", "Shows the step above this one", false, () -> show(part + 1)))));
        fields.add(new Field.Actions(List.of(
                new Field.Action("Add step", "Adds a step above this one", false, () -> {
                    if (form.parts() < ColumnDef.MAX_STEPS) {
                        change(() -> column.steps.add(part + 1, "any"));
                        show(part + 1);
                    }
                }),
                new Field.Action("Remove step", "Removes this step", true, () -> {
                    if (form.parts() > 1) {
                        change(() -> column.steps.remove(part));
                        show(Math.min(part, form.parts() - 1));
                    }
                }))));
        int step = part;
        fields.add(ids("Blocks", "any, granite or jungle_slab[type=top]", () -> column.steps.get(step), value -> column.steps.set(step, value)));
        inserting(fields);
    }

    private void heights(List<Field> fields, String low, String high) {
        fields.add(number("Y from", low, () -> form.minY, value -> form.minY = value));
        fields.add(number("Y to", high, () -> form.maxY, value -> form.maxY = value));
    }

    private void inserting(List<Field> fields) {
        fields.add(new Field.Actions(List.of(
                new Field.Action("Add looked at", "Adds the block you look at", false, () -> insert(
                        Blocks.target(Minecraft.getInstance()).map(Blocks.Target::id).stream().toList(), BlockLibrary.Source.LOOKING_AT,
                        "You are not looking at a block")),
                new Field.Action("Add around me", "Adds the common blocks around you", false, () -> insert(
                        Blocks.around(Minecraft.getInstance()), BlockLibrary.Source.AROUND_ME, "There is only air and stone around you")))));
        fields.add(new Field.Pick("Add from block library", "Click to choose an identified block",
                () -> controller.library().entries(BlockLibrary.Order.COUNT).stream().map(entry -> BlockIds.shorten(entry.block())).toList(),
                id -> {
                    change(() -> form.insert(part, List.of(BlockIds.normalize(id).orElseThrow())));
                    notice = new Outcome(true, "Added " + id);
                }));
    }

    private Field text(String label, String hint, int length, Supplier<String> value, Consumer<String> set) {
        return new Field.Text(label, hint, length, value, typed -> change(() -> set.accept(typed)));
    }

    private Field number(String label, String hint, Supplier<String> value, Consumer<String> set) {
        return text(label, hint, MAX_NUMBER, value, set);
    }

    private Field ids(String label, String hint, Supplier<String> value, Consumer<String> set) {
        return new Field.Text(label, hint, MAX_TEXT, value, typed -> change(() -> set.accept(typed)), typed ->
                BlockIds.complete(typed, Blocks.known()).map(id -> id.substring(BlockIds.lastEntry(typed).length())).orElse(""));
    }

    // ---- state ----

    @Override
    public int version() {
        return version;
    }

    @Override
    public boolean isChanged() {
        return changed;
    }

    @Override
    public boolean isOver() {
        return over;
    }

    private void change(Runnable edit) {
        edit.run();
        changed = true;
        notice = null;
        tested = false;
        check();
    }

    private void check() {
        List<String> others = controller.patterns().stream().filter(pattern -> !pattern.equals(original)).map(PatternDef::fullName).toList();
        checked = form.check(Blocks.known(), others);
    }

    @Override
    public Optional<Outcome> message() {
        if (tested && !controller.report().isEmpty()) {
            return Optional.of(new Outcome(true, String.join("\n", controller.report())));
        }
        if (notice != null) {
            return Optional.of(notice);
        }
        if (!checked.problems().isEmpty()) {
            return Optional.of(new Outcome(false, checked.problems().getFirst()));
        }
        return checked.pattern().filter(pattern -> !pattern.steps().isEmpty()).map(pattern -> new Outcome(true, ShareText.order(pattern)));
    }

    private void show(int index) {
        part = Math.floorMod(index, form.parts());
        version++;
    }

    private void addGroup() {
        if (form.addGroup()) {
            change(() -> { });
            show(form.groups.size() - 1);
        } else {
            notice = new Outcome(false, "There can be at most " + PatternDef.MAX_GROUPS + " groups");
        }
    }

    private void removeGroup() {
        if (form.groups.size() > 1) {
            change(() -> form.groups.remove(part));
            show(Math.min(part, form.groups.size() - 1));
        } else {
            notice = new Outcome(false, "A structure needs at least one group");
        }
    }

    private void insert(List<String> ids, BlockLibrary.Source source, String ifNone) {
        if (ids.isEmpty()) {
            notice = new Outcome(false, ifNone);
            return;
        }
        change(() -> form.insert(part, ids));
        controller.identify(ids, source, form.fullName());
        notice = new Outcome(true, "Added " + BlockIds.join(ids));
    }

    // ---- actions ----

    void record() {
        select.recording().start(form.fullName(), this::applyOrder);
    }

    private void applyOrder(List<OrderRecorder.Step> steps) {
        boolean[] room = {false};
        change(() -> room[0] = form.applyOrder(steps));
        part = Math.clamp(part, 0, form.parts() - 1);
        version++;
        notice = room[0] ? new Outcome(true, "Recorded " + steps.size() + " blocks. Now press Save")
                : new Outcome(false, "Not used: this structure already has " + PatternDef.MAX_GROUPS + " block groups");
    }

    private void test() {
        notice = null;
        checked.pattern().ifPresent(pattern -> {
            controller.testDraft(pattern);
            tested = true;
        });
    }

    private void duplicate() {
        current().ifPresent(pattern -> {
            controller.duplicate(pattern);
            notice = new Outcome(true, "Made a copy, switched off. See Structures");
        });
    }

    private void delete() {
        current().ifPresent(controller::delete);
        over = true;
    }

    /** The pattern being edited, unless an import has replaced it meanwhile. */
    private Optional<PatternDef> current() {
        return original == null ? Optional.empty() : controller.find(original.fullName());
    }

    @Override
    public boolean save() {
        check();
        notice = null;
        tested = false;
        if (checked.pattern().isEmpty()) {
            return false;
        }
        PatternDef pattern = checked.pattern().get();
        controller.identify(form.typedIds(start, pattern), BlockLibrary.Source.TYPED, pattern.fullName());
        current().ifPresentOrElse(before -> controller.replace(before, pattern), () -> controller.add(pattern));
        changed = false;
        return true;
    }
}
