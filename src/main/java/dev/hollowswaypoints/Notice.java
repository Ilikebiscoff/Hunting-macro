package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.Outcome;
import java.util.function.Supplier;

/** One line of text across the page, with a button if there is something to do about it. */
final class Notice implements Block {
    private static final int HEIGHT = 18;
    private final String id;
    private final Supplier<Outcome> text;
    private final Supplier<String> button;
    private final String hint;
    private final Runnable action;

    /**
     * @param text   null = shows nothing
     * @param button null = none
     * @param hint   of the button
     */
    Notice(String id, Supplier<Outcome> text, Supplier<String> button, String hint, Runnable action) {
        this.id = id;
        this.text = text;
        this.button = button;
        this.hint = hint;
        this.action = action;
    }

    @Override
    public int draw(Ui ui, int x, int y, int w, int visibleTop, int visibleBottom) {
        Outcome now = text.get();
        if (now == null) {
            return -MenuScreen.GAP;
        }
        int right = x + w - 4;
        if (button != null) {
            String label = button.get();
            int buttonW = ui.font.width(label) + 12;
            right -= buttonW;
            ui.button("notice:" + id, label, right, y + 2, buttonW, 14, hint, action);
            right -= 6;
        }
        ui.round(x + 4, y + 7, 4, 4, 2, now.good() ? ui.accent : Ui.ERROR);
        ui.text(ui.fit(now.text(), right - x - 14), x + 14, y + 5, Ui.TEXT);
        return HEIGHT;
    }
}
