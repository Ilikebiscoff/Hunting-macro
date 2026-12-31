package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.Outcome;
import dev.hollowswaypoints.feature.PatternFeatures;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

abstract class Control {
    static final int LINE = 16;
    final String name;
    String hint;

    Control(String name) {
        this.name = name;
    }

    Control hint(String text) {
        hint = text;
        return this;
    }

    int height(Ui ui, int w) {
        return 16;
    }

    abstract void draw(Ui ui, int x, int y, int w);

    int sideWidth(Ui ui) {
        return 0;
    }

    void drawSide(Ui ui, int x, int y) {
    }

    static final class Button extends Control {
        private final Supplier<String> label;
        private final Runnable action;
        private boolean danger;

        /** Asks before it does it. */
        Button danger() {
            danger = true;
            return this;
        }

        Button(String name, Runnable action) {
            this(name, () -> name, action);
        }

        Button(String name, Supplier<String> label, Runnable action) {
            super(name);
            this.label = label;
            this.action = action;
        }

        @Override
        int height(Ui ui, int w) {
            return 18;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            if (danger) {
                ui.dangerButton("button:" + name, label.get(), x, y + 2, w, 14, hint, action);
            } else {
                ui.button("button:" + name, label.get(), x, y + 2, w, 14, hint, action);
            }
        }
    }

    static final class Choice extends Control {
        private static final int HEIGHT = 14;
        private final List<String> options;
        private final int[] swatches;
        private final IntSupplier index;
        private final IntConsumer set;

        Choice(String name, List<String> options, int[] swatches, IntSupplier index, IntConsumer set) {
            super(name);
            this.options = options;
            this.swatches = swatches;
            this.index = index;
            this.set = set;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            int side = sideWidth(ui);
            ui.text(ui.fit(name, w - side - 6), x, y + 4, Ui.TEXT);
            drawSide(ui, x + w - side, y + 1);
        }

        @Override
        int sideWidth(Ui ui) {
            int widest = ui.font.width("Custom");

            for (String option : options) {
                widest = Math.max(widest, ui.font.width(option));
            }

            return widest + 12 + (swatches != null ? 10 : 0);
        }

        @Override
        void drawSide(Ui ui, int x, int y) {
            int width = sideWidth(ui);
            int now = index.getAsInt();
            String id = "choice:" + name;
            boolean over = ui.hit(
                id,
                x,
                y,
                width,
                14,
                hint != null ? hint : "Click for the next option",
                e -> set.accept((index.getAsInt() + 1) % options.size()),
                null
            );
            ui.round(x, y, width, 14.0, 3.0, Ui.mix(Ui.CONTROL, Ui.CONTROL_HOVER, ui.hover(id, over)));
            int textLeft = x;
            if (swatches != null) {
                if (now >= 0) {
                    ui.round(x + 5, y + 4, 6.0, 6.0, 3.0, swatches[now]);
                }

                textLeft += 10;
            }

            ui.centered(now >= 0 ? options.get(now) : "Custom", (textLeft + x + width) / 2, y + 3, Ui.TEXT);
        }
    }

    static final class Field extends Control {
        private static final int HEIGHT = 14;
        private static final int LABEL_WIDTH = 92;
        final EditBox box;
        private final Runnable enter;
        private Supplier<String> value;
        private UnaryOperator<String> complete;
        private boolean labelled;

        Field(Ui ui, String name, String placeholder, int maxLength, Runnable enter) {
            super(name);
            this.enter = enter;
            box = new EditBox(ui.font, 0, 0, 100, 8, Component.literal(name));
            box.setBordered(false);
            box.setMaxLength(maxLength);
            box.setTextShadow(false);
            box.setTextColor(Ui.TEXT);
            box.setHint(Component.literal(placeholder).withColor(0x7C8394));
        }

        /** Shows the value and passes on what is typed. The field follows when something else changes the value. */
        Field bound(Supplier<String> value, Consumer<String> set, UnaryOperator<String> complete) {
            this.value = value;
            this.complete = complete;
            box.setValue(value.get());
            box.setResponder(typed -> {
                if (!typed.equals(value.get())) {
                    set.accept(typed);
                }
            });
            return this;
        }

        /** With its name in front. */
        Field labelled() {
            labelled = true;
            return this;
        }

        private String completion() {
            return complete == null || !box.isFocused() || box.getCursorPosition() != text().length() ? "" : complete.apply(text());
        }

        String text() {
            return box.getValue();
        }

        @Override
        int height(Ui ui, int w) {
            return 18;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            if (labelled) {
                ui.text(ui.fit(name, LABEL_WIDTH - 4), x, y + 5, Ui.TEXT);
                drawBox(ui, x + LABEL_WIDTH, y + 2, w - LABEL_WIDTH);
            } else {
                drawBox(ui, x, y + 2, w);
            }
        }

        void drawBox(Ui ui, int x, int y, int w) {
            if (value != null && !value.get().equals(text())) {
                box.setValue(value.get());
            }
            if (complete != null) {
                box.setSuggestion(completion());
            }
            ui.hit("field:" + name, x, y, w, 14, hint, e -> {
                ui.focus.accept(box);
                box.onClick(e, false);
            }, e -> box.mouseDragged(e, 0.0, 0.0));
            ui.fields.add(this);
            float glow = ui.ease("focus:" + name, box.isFocused() ? 1.0F : 0.0F);
            ui.round(x, y, w, 14.0, 3.0, Ui.mix(Ui.CONTROL, ui.accent, glow));
            ui.round(x + 0.5, y + 0.5, w - 1, 13.0, 2.5, Ui.FIELD);
            box.setPosition(x + 4, y + 3);
            box.setWidth(w - 8);
            box.extractRenderState(ui.graphics, ui.mouseX, ui.mouseY, ui.delta);
        }

        boolean key(KeyEvent event) {
            if (event.isCycleFocus() && !event.hasShiftDown() && !completion().isEmpty()) {
                box.insertText(completion());
                return true;
            }
            if (!event.isConfirmation() || enter == null) {
                return false;
            }
            enter.run();
            return true;
        }
    }

    static final class Info extends Control {
        private final Supplier<String> value;

        Info(String name, Supplier<String> value) {
            super(name);
            this.value = value;
        }

        @Override
        int height(Ui ui, int w) {
            return 13;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            String shown = value.get();
            ui.right(shown, x + w, y + 2, Ui.TEXT);
            ui.text(ui.fit(name, w - ui.font.width(shown) - 6), x, y + 2, Ui.MUTED);
        }
    }

    /**
     * @param tag    a word behind the name that is never cut off; may be empty
     * @param remove null if it cannot be deleted
     */
    record Item(String id, String name, String tag, int color, String details, Runnable remove) {
        Item(String id, String name, int color, String details, Runnable remove) {
            this(id, name, "", color, details, remove);
        }
    }

    static final class Items extends Control {
        private static final int ROW = 15;
        private final String empty;
        private final Supplier<List<Item>> items;

        Items(String name, String empty, Supplier<List<Item>> items) {
            super(name);
            this.empty = empty;
            this.items = items;
        }

        @Override
        int height(Ui ui, int w) {
            return empty.isEmpty() ? items.get().size() * ROW : Math.max(1, items.get().size()) * ROW;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            List<Item> now = items.get();
            if (now.isEmpty()) {
                ui.text(ui.fit(empty, w), x, y + 3, Ui.MUTED);
            }

            for (int i = 0; i < now.size(); i++) {
                Item item = now.get(i);
                int top = y + i * ROW;
                if (!ui.visible(top, ROW)) {
                    continue;
                }
                int right = x + w;
                if (item.remove != null) {
                    right -= ui.removeButton("remove:" + item.id, right, top + 1, hint, item.remove) + 5;
                }

                String details = ui.fit(item.details, (right - x) * 2 / 3);
                ui.right(details, right, top + 3, Ui.MUTED);
                String tag = item.tag.isEmpty() ? "" : " (" + item.tag + ")";
                String name = ui.fit(item.name, right - ui.font.width(details) - 6 - x - ui.font.width(tag));
                ui.text(name, x, top + 3, item.color);
                ui.text(tag, x + ui.font.width(name), top + 3, Ui.MUTED);
            }
        }
    }

    /** Text over as many lines as it needs. */
    static final class Message extends Control {
        private final Supplier<Outcome> message;
        private int color = Ui.GOOD;

        /** @param message its text may have several lines; null = nothing to say */
        Message(Supplier<Outcome> message) {
            super("");
            this.message = message;
        }

        static Message error(Supplier<String> error) {
            return new Message(() -> error.get() == null ? null : new Outcome(false, error.get()));
        }

        static Message note(Supplier<String> text) {
            Message note = new Message(() -> text.get().isEmpty() ? null : new Outcome(true, text.get()));
            note.color = Ui.MUTED;
            return note;
        }

        private List<FormattedCharSequence> lines(Ui ui, int w) {
            Outcome now = message.get();
            return now == null || now.text().isEmpty() ? List.of() : ui.font.split(Component.literal(now.text()), w);
        }

        @Override
        int height(Ui ui, int w) {
            int lines = lines(ui, w).size();
            return lines == 0 ? 0 : lines * 10 + 4;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            Outcome now = message.get();
            int lineY = y + 3;
            for (FormattedCharSequence line : lines(ui, w)) {
                if (ui.visible(lineY, 10)) {
                    ui.graphics.text(ui.font, line, x, lineY, now.good() ? color : Ui.ERROR, false);
                }
                lineY += 10;
            }
        }
    }

    /** A row with a tick box, for choosing several. */
    record Tick(String id, String name, int color, String details, boolean on, Consumer<Boolean> set) {
    }

    static final class Ticks extends Control {
        private static final int ROW = 14;
        private final Supplier<List<Tick>> ticks;

        Ticks(String name, Supplier<List<Tick>> ticks) {
            super(name);
            this.ticks = ticks;
        }

        @Override
        int height(Ui ui, int w) {
            return ticks.get().size() * ROW;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            int top = y;
            for (Tick tick : ticks.get()) {
                if (ui.visible(top, ROW)) {
                    String id = "tick:" + tick.id;
                    boolean over = ui.hit(id, x, top, w, ROW, hint, e -> tick.set.accept(!tick.on), null);
                    ui.round(x, top + 2, 10, 10, 2.5, Ui.mix(Ui.CONTROL, Ui.CONTROL_HOVER, ui.hover(id, over)));
                    if (tick.on) {
                        ui.round(x + 2, top + 4, 6, 6, 1.5, ui.accent);
                    }
                    String details = ui.fit(tick.details, w / 3);
                    ui.right(details, x + w, top + 3, Ui.MUTED);
                    ui.text(ui.fit(tick.name, w - 16 - ui.font.width(details) - 6), x + 16, top + 3, tick.color);
                }
                top += ROW;
            }
        }
    }

    /** Rows with one click each, such as files. */
    record Link(String id, String name, String details, Runnable click) {
    }

    static final class Links extends Control {
        private static final int ROW = 15;
        private final String empty;
        private final Supplier<List<Link>> links;

        Links(String name, String empty, Supplier<List<Link>> links) {
            super(name);
            this.empty = empty;
            this.links = links;
        }

        @Override
        int height(Ui ui, int w) {
            return Math.max(empty.isEmpty() ? 0 : 1, links.get().size()) * ROW;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            List<Link> now = links.get();
            if (now.isEmpty()) {
                ui.text(ui.fit(empty, w), x, y + 3, Ui.MUTED);
            }
            int top = y;
            for (Link link : now) {
                if (ui.visible(top, ROW)) {
                    String id = "link:" + link.id;
                    boolean over = ui.hit(id, x, top, w, 13, hint, e -> link.click.run(), null);
                    ui.round(x, top, w, 13, 3, Ui.mix(Ui.CONTROL, Ui.CONTROL_HOVER, ui.hover(id, over)));
                    ui.right(link.details, x + w - 5, top + 3, Ui.MUTED);
                    ui.text(ui.fit(link.name, w - 16 - ui.font.width(link.details)), x + 5, top + 3, Ui.TEXT);
                }
                top += ROW;
            }
        }
    }

    /** Shows a control only at times. */
    static final class When extends Control {
        private final BooleanSupplier shown;
        private final Control control;

        When(BooleanSupplier shown, Control control) {
            super(control.name);
            this.shown = shown;
            this.control = control;
        }

        @Override
        int height(Ui ui, int w) {
            return shown.getAsBoolean() ? control.height(ui, w) : 0;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            if (shown.getAsBoolean()) {
                control.draw(ui, x, y, w);
            }
        }
    }

    /** The blocks of the block picker. */
    static final class Picks extends Control {
        private static final int ROW = 16;
        private final PatternFeatures.BlockPicker picker;

        Picks(String name, PatternFeatures.BlockPicker picker) {
            super(name);
            this.picker = picker;
        }

        @Override
        int height(Ui ui, int w) {
            return picker.picks().size() * ROW;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            List<PatternFeatures.BlockPicker.Pick> picks = picker.picks();
            for (int i = 0; i < picks.size(); i++) {
                int index = i;
                int top = y + i * ROW;
                if (!ui.visible(top, ROW)) {
                    continue;
                }
                PatternFeatures.BlockPicker.Pick pick = picks.get(i);
                int right = x + w - ui.removeButton("pick-remove:" + i, x + w, top + 2, "Forgets this block", () -> picker.remove(index)) - 4;
                if (i > 0) {
                    ui.button("pick-join:" + i, "Join", right - 30, top + 1, 30, 14, "Either this or the one above", () -> picker.mergeUp(index));
                    ui.button("pick-up:" + i, "Up", right - 56, top + 1, 22, 14, "Moves it up", () -> picker.moveUp(index));
                }
                right -= 60;
                ui.button("pick-role:" + i, pick.role(), x, top + 1, 16, 14, "Click for the next letter", () -> picker.nextRoleOf(index));
                ui.text(ui.fit((i + 1) + ". " + pick.blocks(), right - x - 20), x + 20, top + 4, 0xFF000000 | pick.color());
            }
        }
    }

    /** A name with buttons and a switch behind it. */
    record Entry(String id, String name, String note, boolean on, Consumer<Boolean> set, Runnable record, Runnable edit) {
    }

    static final class Entries extends Control {
        private static final int ROW = 24;
        private final Supplier<List<Entry>> entries;

        Entries(String name, Supplier<List<Entry>> entries) {
            super(name);
            this.entries = entries;
        }

        @Override
        int height(Ui ui, int w) {
            return entries.get().size() * ROW;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            int top = y;
            for (Entry entry : entries.get()) {
                if (ui.visible(top, ROW)) {
                    int right = x + w - Toggle.WIDTH;
                    Toggle.draw(ui, "switch:" + entry.id, "Look for this structure", right, top + 5, entry.on, entry.set);
                    int editW = ui.font.width("Edit") + 10;
                    right -= editW + 5;
                    ui.button("edit:" + entry.id, "Edit", right, top + 4, editW, 14, "Name, boss, copy, try it or delete", entry.edit);
                    int recordW = ui.font.width("Record blocks") + 10;
                    right -= recordW + 4;
                    ui.button("record:" + entry.id, "Record blocks", right, top + 4, recordW, 14, "Middle-click the real blocks in the world", entry.record);
                    int space = right - 5 - x;
                    ui.text(ui.fit(entry.name, space), x, top + (entry.note.isEmpty() ? 7 : 2), Ui.TEXT);
                    ui.text(ui.fit(entry.note, space), x, top + 12, Ui.MUTED);
                }
                top += ROW;
            }
        }
    }

    static final class Names extends Control {
        private static final int ROW = 15;
        private static final int ADD_WIDTH = 32;
        private final Supplier<List<String>> names;
        private final Consumer<String> remove;
        private final Function<String, String> add;
        private final Field field;
        private String error;

        Names(Ui ui, String name, String placeholder, Supplier<List<String>> names, Function<String, String> add, Consumer<String> remove) {
            super(name);
            this.names = names;
            this.add = add;
            this.remove = remove;
            field = new Field(ui, name, placeholder, 40, this::addTyped);
            field.hint("Part of the name above its head");
        }

        private void addTyped() {
            error = add.apply(field.text());
            if (error == null) {
                field.box.setValue("");
            }
        }

        @Override
        int height(Ui ui, int w) {
            return 12 + names.get().size() * 15 + 18 + (error == null ? 0 : 12);
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            ui.text(name, x, y + 2, Ui.MUTED);
            y += 12;
            List<String> now = List.copyOf(names.get());

            for (String one : now) {
                ui.round(x, y, w, 13.0, 3.0, Ui.CONTROL);
                ui.text(ui.fit(one, w - 44), x + 5, y + 3, Ui.TEXT);
                if (now.size() > 1) {
                    ui.removeButton("remove:" + one, x + w, y, "Stop looking for this name", () -> remove.accept(one));
                }

                y += 15;
            }

            field.drawBox(ui, x, y + 2, w - 32 - 4);
            ui.button("add:" + name, "Add", x + w - 32, y + 2, 32, 14, "Also looks for this name", this::addTyped);
            if (error != null) {
                ui.text(ui.fit(error, w), x, y + 20, Ui.ERROR);
            }
        }
    }

    static final class Row extends Control {
        private static final int GAP = 4;
        final List<Control> parts;

        Row(Control... parts) {
            super("");
            this.parts = List.of(parts);
        }

        @Override
        int height(Ui ui, int w) {
            return parts.stream().mapToInt(p -> p.height(ui, w)).max().orElse(0);
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            int each = (w - 4 * (parts.size() - 1)) / parts.size();

            for (int i = 0; i < parts.size(); i++) {
                int left = x + i * (each + 4);
                parts.get(i).draw(ui, left, y, i == parts.size() - 1 ? x + w - left : each);
            }
        }
    }

    static final class Slider extends Control {
        private static final int KNOB = 8;
        private final double min;
        private final double max;
        private final double step;
        private final DoubleFunction<String> format;
        private final DoubleSupplier value;
        private final DoubleConsumer set;

        Slider(String name, double min, double max, double step, DoubleFunction<String> format, DoubleSupplier value, DoubleConsumer set) {
            super(name);
            this.min = min;
            this.max = max;
            this.step = step;
            this.format = format;
            this.value = value;
            this.set = set;
        }

        @Override
        int height(Ui ui, int w) {
            return 25;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            String shown = format.apply(value.getAsDouble());
            ui.right(shown, x + w, y + 2, ui.accent);
            ui.text(ui.fit(name, w - ui.font.width(shown) - 6), x, y + 2, Ui.TEXT);
            String id = "slider:" + name;
            int range = w - 8;
            Ui.Press move = e -> {
                double chosen = snap((e.x() - x - 4.0) / range, min, max, step);
                if (Math.abs(chosen - value.getAsDouble()) > step / 100.0) {
                    set.accept(chosen);
                }
            };
            boolean over = ui.hit(id, x, y + 11, w, 13, hint != null ? hint : "Drag to change", move, move);
            float at = ui.ease(id, (float)((value.getAsDouble() - min) / (max - min)));
            double knob = x + at * range;
            ui.round(x, y + 16, w, 4.0, 2.0, Ui.CONTROL);
            ui.round(x, y + 16, knob - x + 4.0, 4.0, 2.0, ui.accent);
            double grow = ui.hover(id, over);
            ui.round(knob - grow / 2.0, y + 14 - grow / 2.0, 8.0 + grow, 8.0 + grow, 8.0, -1);
        }

        static double snap(double at, double min, double max, double step) {
            double steps = Math.round(Math.clamp(at, 0.0, 1.0) * (max - min) / step);
            return Math.min(max, Math.round((min + steps * step) * 1000.0) / 1000.0);
        }
    }

    static final class Toggle extends Control {
        static final int WIDTH = 22;
        private static final int HEIGHT = 12;
        private final BooleanSupplier value;
        private final Consumer<Boolean> set;

        Toggle(String name, BooleanSupplier value, Consumer<Boolean> set) {
            super(name);
            this.value = value;
            this.set = set;
        }

        @Override
        void draw(Ui ui, int x, int y, int w) {
            ui.text(ui.fit(name, w - 22 - 6), x, y + 4, Ui.TEXT);
            drawSide(ui, x + w - 22, y + 2);
        }

        @Override
        int sideWidth(Ui ui) {
            return 22;
        }

        @Override
        void drawSide(Ui ui, int x, int y) {
            draw(ui, "switch:" + name, hint, x, y, value.getAsBoolean(), set);
        }

        static void draw(Ui ui, String id, String hint, int x, int y, boolean on, Consumer<Boolean> set) {
            boolean over = ui.hit(
                id, x, y, 22, 12, hint != null ? hint : "Click to turn " + (on ? "off" : "on"), e -> set.accept(!on), null
            );
            float slide = ui.ease(id, on ? 1.0F : 0.0F);
            ui.round(x, y, 22.0, 12.0, 6.0, Ui.mix(Ui.mix(Ui.CONTROL, Ui.CONTROL_HOVER, ui.hover(id, over)), ui.accent, slide));
            ui.round(x + 2 + slide * 10.0F, y + 2, 8.0, 8.0, 6.0, -1);
        }
    }
}
