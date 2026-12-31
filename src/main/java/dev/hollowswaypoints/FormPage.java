package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.Field;
import dev.hollowswaypoints.feature.Form;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Shows a {@link Form} in place of the page it was opened from. */
final class FormPage implements SubPage {
    private final Form form;
    private final Ui ui;
    private final BooleanSupplier exact;
    private List<Block> blocks = List.of();
    private int version = -1;
    private boolean exactShown;

    FormPage(Form form, Ui ui, BooleanSupplier exact) {
        this.form = form;
        this.ui = ui;
        this.exact = exact;
    }

    @Override
    public String title() {
        return form.title();
    }

    @Override
    public List<Block> blocks() {
        if (version != form.version() || exactShown != exact.getAsBoolean()) {
            version = form.version();
            exactShown = exact.getAsBoolean();
            blocks = build();
        }
        return blocks;
    }

    private List<Block> build() {
        List<Block> built = new ArrayList<>();
        List<Control> controls = new ArrayList<>(List.of(new Control.Message(() -> form.message().orElse(null))));
        form.fields().forEach(field -> add(controls, field));
        built.add(new Card("form", "Edit", () -> "Press Save when you are done").show(controls.toArray(Control[]::new)));
        List<Field> exactFields = exactShown ? form.exactFields() : List.of();
        if (!exactFields.isEmpty()) {
            List<Control> numbers = new ArrayList<>();
            exactFields.forEach(field -> add(numbers, field));
            built.add(new Card("form:exact", "Exact numbers", () -> "Block ids and limits").show(numbers.toArray(Control[]::new)));
        }
        return built;
    }

    private void add(List<Control> to, Field field) {
        switch (field) {
            case Field.Text text -> to.add(new Control.Field(ui, text.label(), "", text.maxLength(), null)
                    .bound(text.value(), text.set(), text.complete()).labelled().hint(text.hint()));
            case Field.Switch on -> to.add(new Control.Toggle(on.label(), on.value(), on.set()).hint(on.hint()));
            case Field.Choice choice ->
                    to.add(new Control.Choice(choice.label(), choice.options(), null, choice.index(), choice.set()).hint(choice.hint()));
            case Field.Action action -> to.add(button(action));
            case Field.Actions actions -> to.add(new Control.Row(actions.actions().stream().map(FormPage::button).toArray(Control[]::new)));
            case Field.Pick pick -> {
                boolean[] open = {false};
                to.add(new Control.Button(pick.label(), () -> open[0] ? "Close the list" : pick.label(), () -> open[0] = !open[0]).hint(pick.hint()));
                to.add(new Control.Links("", "", () -> !open[0] ? List.of() : pick.options().get().stream()
                        .map(option -> new Control.Link(option, option, "", () -> pick.pick().accept(option))).toList()).hint("Click to add it"));
            }
            case Field.Note note -> to.add(Control.Message.note(note.text()));
        }
    }

    private static Control button(Field.Action action) {
        Control.Button button = new Control.Button(action.label(), action.run());
        return (action.confirm() ? button.danger() : button).hint(action.hint());
    }

    @Override
    public boolean isChanged() {
        return form.isChanged();
    }

    @Override
    public boolean isOver() {
        return form.isOver();
    }

    @Override
    public String action() {
        return "Save";
    }

    @Override
    public boolean act() {
        return form.save();
    }
}
