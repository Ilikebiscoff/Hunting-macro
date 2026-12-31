package dev.hollowswaypoints;

import java.util.List;
import java.util.Locale;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** One part of a page: a title, a line about it, perhaps a control beside it, and more controls to fold out. */
final class Card implements Block {
    private static final int PADDING = 7;
    private static final int LINE = 9;
    private static final int OVERLAP = 3;
    private static final int CHEVRON = 12;
    private static final int BACKGROUND = 0xFF22252F;
    private static final int BACKGROUND_HOVER = 0xFF292D39;
    final String title;
    private final String id;
    private final Supplier<String> description;
    private Control side;
    private List<Control> more = List.of();
    private boolean open;
    private boolean fixed;
    private IntSupplier titleColor = () -> Ui.TEXT;

    Card(String title, Supplier<String> description) {
        this(title, title, description);
    }

    /** @param id for a title that is not unique */
    Card(String id, String title, Supplier<String> description) {
        this.id = "card:" + id;
        this.title = title;
        this.description = description;
    }

    Card(String title, String description) {
        this(title, () -> description);
    }

    Card side(Control control) {
        side = control;
        return this;
    }

    Card more(boolean open, Control... controls) {
        this.open = open;
        more = List.of(controls);
        return this;
    }

    /** Always open, without a fold. */
    Card show(Control... controls) {
        fixed = true;
        return more(true, controls);
    }

    Card titleColor(IntSupplier color) {
        titleColor = color;
        return this;
    }

    @Override
    public boolean matches(String search) {
        String text = search.strip().toLowerCase(Locale.ROOT);
        return title.toLowerCase(Locale.ROOT).contains(text)
            || description.get().toLowerCase(Locale.ROOT).contains(text)
            || more.stream().anyMatch(c -> c.name.toLowerCase(Locale.ROOT).contains(text));
    }

    private int textWidth(Ui ui, int w) {
        int sideWidth = side == null ? 0 : side.sideWidth(ui) + 8;
        return w - 14 - sideWidth - (more.isEmpty() || fixed ? 0 : 12);
    }

    private List<FormattedCharSequence> lines(Ui ui, int w) {
        String text = description.get();
        return text.isEmpty() ? List.of() : ui.font.split(Component.literal(text), textWidth(ui, w));
    }

    private int headerHeight(Ui ui, int w) {
        int lines = lines(ui, w).size();
        return lines == 0 ? 22 : 23 + lines * 9;
    }

    private int moreHeight(Ui ui, int w) {
        int height = 4;

        for (Control control : more) {
            height += control.height(ui, w - 14);
        }

        return height;
    }

    private float openness(Ui ui) {
        return more.isEmpty() ? 0.0F : ui.ease("open:" + id, open ? 1.0F : 0.0F);
    }

    @Override
    public int draw(Ui ui, int x, int y, int w, int visibleTop, int visibleBottom) {
        int header = headerHeight(ui, w);
        float openness = this.openness(ui);
        int height = header + Math.round(moreHeight(ui, w) * openness);
        if (y >= visibleBottom || y + height <= visibleTop) {
            return height;
        }
        boolean over = !fixed && !more.isEmpty() && ui.hovered(x, y, w, header);
        if (!more.isEmpty() && !fixed) {
            ui.hit(id, x, y, w, header, open ? "Click to fold up" : "Click for more", e -> open = !open, null);
        }

        ui.round(x, y, w, height, 5.0, Ui.mix(BACKGROUND, BACKGROUND_HOVER, ui.hover(id, over)));
        int left = x + 7;
        int right = x + w - 7;
        ui.text(ui.fit(title, textWidth(ui, w)), left, y + 7, titleColor.getAsInt());
        int lineY = y + 7 + 9 + 1;

        for (FormattedCharSequence line : lines(ui, w)) {
            ui.graphics.text(ui.font, line, left, lineY, Ui.MUTED, false);
            lineY += 9;
        }

        if (!more.isEmpty() && !fixed) {
            chevron(ui, right - 7, y + header / 2, open);
            right -= 12;
        }

        if (side != null) {
            side.drawSide(ui, right - side.sideWidth(ui), y + header / 2 - 6);
        }

        if (openness > 0.0F) {
            int controlY = y + header - 3;
            ui.clip(x, controlY, w, y + height - controlY);

            for (Control control : more) {
                int controlHeight = control.height(ui, w - 14);
                if (controlY < visibleBottom && controlY + controlHeight > visibleTop) {
                    control.draw(ui, left, controlY, w - 14);
                }

                controlY += controlHeight;
            }

            ui.unclip();
        }

        return height;
    }

    private static void chevron(Ui ui, int x, int y, boolean open) {
        for (int i = 0; i < 3; i++) {
            if (open) {
                ui.fill(x + i, y - 1 + i, 7 - 2 * i, 1, Ui.MUTED);
            } else {
                ui.fill(x + 2 + i, y - 3 + i, 1, 7 - 2 * i, Ui.MUTED);
            }
        }
    }
}
