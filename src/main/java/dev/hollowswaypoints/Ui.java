package dev.hollowswaypoints;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;

final class Ui {
    static final int TEXT = 0xFFF2F3F7;
    static final int MUTED = 0xFFA3AABB;
    static final int CONTROL = 0xFF333947;
    static final int CONTROL_HOVER = 0xFF424A5C;
    static final int FIELD = 0xFF14161C;
    static final int ERROR = -33925;
    static final int GOOD = 0xFF8FE39A;
    static final int DANGER = 0xFFB84A4A;
    private static final long CONFIRM_MILLIS = 4000L;
    private static final double EASE_PER_SECOND = 16.0;
    final Font font;
    Consumer<EditBox> focus = box -> { };
    GuiGraphicsExtractor graphics;
    int mouseX;
    int mouseY;
    float delta;
    int accent;
    String hint;
    /** The text fields of the last frame, from top to bottom. */
    final List<Control.Field> fields = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private final Deque<Clip> clips = new ArrayDeque<>();
    private final Map<String, Float> eased = new HashMap<>();
    private String armed = "";
    private long armedUntil;
    private int pixelsPerUnit;
    private long lastFrame;
    private double easeStep;

    Ui(Font font) {
        this.font = font;
    }

    void begin(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, int accent, int guiScale) {
        this.graphics = graphics;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.delta = delta;
        this.accent = accent;
        pixelsPerUnit = Math.max(1, guiScale);
        long now = Util.getMillis();
        easeStep = 1.0 - Math.exp(-Math.min(now - lastFrame, 200L) / 1000.0 * EASE_PER_SECOND);
        lastFrame = now;
        hint = null;
        hits.clear();
        fields.clear();
        clips.clear();
    }

    void fill(int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + h, color);
    }

    void round(double x, double y, double w, double h, double radius, int color) {
        int left = px(x);
        int top = px(y);
        int right = px(x + w);
        int bottom = px(y + h);
        int r = Math.min(px(radius), Math.min(right - left, bottom - top) / 2);
        graphics.nextStratum();
        graphics.pose().pushMatrix();
        graphics.pose().scale(1.0F / pixelsPerUnit, 1.0F / pixelsPerUnit);
        int row = 0;

        while (row < r) {
            int inset = cornerInset(r, row);
            int end = row + 1;

            while (end < r && cornerInset(r, end) == inset) {
                end++;
            }

            graphics.fill(left + inset, top + row, right - inset, top + end, color);
            graphics.fill(left + inset, bottom - end, right - inset, bottom - row, color);
            row = end;
        }

        graphics.fill(left, top + r, right, bottom - r, color);
        graphics.pose().popMatrix();
    }

    private int px(double units) {
        return (int)Math.round(units * pixelsPerUnit);
    }

    private static int cornerInset(int r, int row) {
        double up = r - row - 0.5;
        return (int)Math.round(r - Math.sqrt(r * r - up * up));
    }

    void text(String text, int x, int y, int color) {
        graphics.text(font, text, x, y, color, false);
    }

    void centered(String text, int centerX, int y, int color) {
        this.text(text, centerX - font.width(text) / 2, y, color);
    }

    void right(String text, int right, int y, int color) {
        this.text(text, right - font.width(text), y, color);
    }

    String fit(String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("..."))) + "...";
    }

    static int mix(int from, int to, float amount) {
        int out = 0;

        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 0xFF;
            int b = to >>> shift & 0xFF;
            out |= Math.round(a + (b - a) * amount) << shift;
        }

        return out;
    }

    void clip(int x, int y, int w, int h) {
        Clip outer = clips.peek();
        clips
            .push(
                outer == null
                    ? new Clip(x, y, x + w, y + h)
                    : new Clip(Math.max(x, outer.x0), Math.max(y, outer.y0), Math.min(x + w, outer.x1), Math.min(y + h, outer.y1))
            );
        graphics.enableScissor(x, y, x + w, y + h);
    }

    void unclip() {
        clips.pop();
        graphics.disableScissor();
    }

    boolean hovered(int x, int y, int w, int h) {
        Clip clip = clips.peek();
        return mouseX >= x
            && mouseX < x + w
            && mouseY >= y
            && mouseY < y + h
            && (clip == null || mouseX >= clip.x0 && mouseX < clip.x1 && mouseY >= clip.y0 && mouseY < clip.y1);
    }

    boolean hit(String id, int x, int y, int w, int h, String hint, Press press, Press drag) {
        Clip clip = clips.peek();
        int x0 = x;
        int y0 = y;
        int x1 = x + w;
        int y1 = y + h;
        if (clip != null) {
            x0 = Math.max(x0, clip.x0);
            y0 = Math.max(y0, clip.y0);
            x1 = Math.min(x1, clip.x1);
            y1 = Math.min(y1, clip.y1);
        }

        if (x1 <= x0 || y1 <= y0) {
            return false;
        }
        hits.add(new Hit(id, x0, y0, x1 - x0, y1 - y0, hint, press, drag));
        boolean over = hovered(x, y, w, h);
        if (over && hint != null) {
            this.hint = hint;
        }

        return over;
    }

    List<Hit> hits() {
        return List.copyOf(hits);
    }

    /** Whether something at this height would be seen, so that long lists only draw what shows. */
    boolean visible(int y, int h) {
        Clip clip = clips.peek();
        return clip == null || y < clip.y1 && y + h > clip.y0;
    }

    boolean isArmed(String id) {
        return armed.equals(id) && Util.getMillis() < armedUntil;
    }

    /** The first click asks, a second one within a few seconds does it. */
    void confirm(String id, Runnable action) {
        if (isArmed(id)) {
            armed = "";
            action.run();
        } else {
            armed = id;
            armedUntil = Util.getMillis() + CONFIRM_MILLIS;
        }
    }

    void disarm() {
        armed = "";
    }

    Hit hitAt(double x, double y) {
        for (Hit hit : hits.reversed()) {
            if (hit.contains(x, y)) {
                return hit;
            }
        }

        return null;
    }

    Hit hit(String id) {
        return hits.stream().filter(h -> h.id.equals(id)).findFirst().orElse(null);
    }

    float ease(String key, float target) {
        float now = eased.getOrDefault(key, target);
        now += (float)((target - now) * easeStep);
        if (Math.abs(target - now) < 0.005F) {
            now = target;
        }

        eased.put(key, now);
        return now;
    }

    void jump(String key, float value) {
        eased.put(key, value);
    }

    float hover(String key, boolean over) {
        return ease("hover:" + key, over ? 1.0F : 0.0F);
    }

    void button(String id, String label, int x, int y, int w, int h, String hint, Runnable action) {
        boolean over = hit(id, x, y, w, h, hint, e -> action.run(), null);
        round(x, y, w, h, 3.0, mix(CONTROL, mix(CONTROL_HOVER, accent, 0.35F), hover(id, over)));
        centered(fit(label, w - 4), x + w / 2, y + (h - 8) / 2, TEXT);
    }

    /** For something that cannot be undone. */
    void dangerButton(String id, String label, int x, int y, int w, int h, String hint, Runnable action) {
        boolean sure = isArmed(id);
        boolean over = hit(id, x, y, w, h, sure ? "Click again to do it. Wait to keep it" : hint, e -> confirm(id, action), null);
        round(x, y, w, h, 3.0, sure ? DANGER : mix(CONTROL, DANGER, hover(id, over) * 0.8F));
        String question = font.width("Sure? Click again") <= w - 4 ? "Sure? Click again" : "Sure?";
        centered(sure ? question : fit(label, w - 4), x + w / 2, y + (h - 8) / 2, TEXT);
    }

    /** A small x that becomes "Sure?". Returns its width. */
    int removeButton(String id, int right, int y, String hint, Runnable action) {
        boolean sure = isArmed(id);
        int w = sure ? 34 : 12;
        boolean over = hit(id, right - w, y, w, 12, sure ? "Click again to delete it" : hint, e -> confirm(id, action), null);
        round(right - w, y, w, 12.0, 3.0, sure ? DANGER : mix(CONTROL, DANGER, hover(id, over)));
        centered(sure ? "Sure?" : "x", right - w / 2, y + (sure ? 2 : 1), TEXT);
        return w;
    }

    private record Clip(int x0, int y0, int x1, int y1) {
    }

    record Hit(String id, int x, int y, int w, int h, String hint, Press press, Press drag) {
        boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    interface Press {
        void press(MouseButtonEvent event);
    }
}
