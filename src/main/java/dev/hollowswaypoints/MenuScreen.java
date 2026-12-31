package dev.hollowswaypoints;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/** The full menu of Hollows Waypoints: tabs on top, a page that scrolls, and a line that explains what the mouse is on. */
public final class MenuScreen extends Screen {
    /** Between the parts of a page. */
    static final int GAP = 5;
    private static final int DIM = 0x60000000;
    private static final int WINDOW = 0xF5181A21;
    private static final int BAR = 0xFF121319;
    private static final int SCROLL_BACK = 0xFF22252F;
    private static final int SCROLL_THUMB = 0xFF4A5164;
    private static final int MAX_WIDTH = 400;
    private static final int MAX_HEIGHT = 300;
    private static final int MARGIN = 6;
    private static final int TABS = 24;
    private static final int HEADER = 20;
    private static final int HEADER_BUTTON = 50;
    private static final int FOOT = 14;
    private static final int SCROLL_STEP = 28;

    private final MenuPages pages;
    private final Ui ui;
    private int windowX;
    private int windowY;
    private int windowW;
    private int windowH;
    private float scrollTarget;
    private int maxScroll;
    private Object shown;
    private Ui.Hit dragging;

    MenuScreen(MenuPages pages) {
        super(Component.literal("Hollows Waypoints"));
        this.pages = pages;
        pages.open();
        ui = pages.ui;
        ui.focus = this::setFocused;
    }

    @Override
    protected void init() {
        windowW = Math.min(width - 2 * MARGIN, MAX_WIDTH);
        windowH = Math.min(height - 2 * MARGIN, MAX_HEIGHT);
        windowX = (width - windowW) / 2;
        windowY = (height - windowH) / 2;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        graphics.fill(0, 0, width, height, DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        ui.begin(graphics, mouseX, mouseY, delta, pages.config.accent.color, minecraft.getWindow().getGuiScale());
        SubPage sub = pages.sub();
        Object now = sub != null ? sub : pages.tab();
        if (now != shown) {
            shown = now;
            scrollToTop();
        }
        ui.round(windowX, windowY, windowW, windowH, 7.0, WINDOW);
        tabs();
        int y = windowY + TABS;
        if (sub != null) {
            header(sub, y);
            y += HEADER;
        } else if (pages.tab() == MenuPages.Tab.SETTINGS) {
            pages.search().drawBox(ui, windowX + 7, y + 3, windowW - 14);
            y += HEADER;
        }
        body(windowX, y, windowW, windowY + windowH - FOOT - y);
        ui.text(ui.fit(ui.hint != null ? ui.hint : footer(sub), windowW - 16), windowX + 8, windowY + windowH - FOOT + 3, Ui.MUTED);
        if (getFocused() != null && focusedField() == null) {
            // The field is gone or scrolled away, and typing into it unseen would be worse.
            setFocused(null);
        }
    }

    private String footer(SubPage sub) {
        if (sub != null) {
            return "Esc goes back";
        }
        return pages.guiKey.isUnbound() ? "Esc closes" : "Esc or " + pages.guiKey.getTranslatedKeyMessage().getString() + " closes";
    }

    private void tabs() {
        MenuPages.Tab[] all = MenuPages.Tab.values();
        ui.round(windowX, windowY, windowW, TABS, 7.0, BAR);
        ui.fill(windowX, windowY + TABS - 7, windowW, 7, BAR);
        int text = 0;
        for (MenuPages.Tab tab : all) {
            text += font.width(tab.title);
        }
        int x = windowX + 4;
        for (int i = 0; i < all.length; i++) {
            MenuPages.Tab tab = all[i];
            // Every tab gets the same share of the room that the texts leave.
            int w = i == all.length - 1 ? windowX + windowW - 4 - x : font.width(tab.title) + (windowW - 8 - text) / all.length;
            String id = "tab:" + tab.title;
            boolean over = ui.hit(id, x, windowY + 3, w, TABS - 5, tab.hint, e -> pages.setTab(tab), null);
            float active = ui.ease(id, tab == pages.tab() ? 1.0F : 0.0F);
            float lit = Math.max(active, ui.hover(id, over) * 0.4F);
            if (lit > 0.0F) {
                ui.round(x + 1, windowY + 3, w - 2, TABS - 6, 4.0, Ui.mix(BAR, Ui.mix(BAR, ui.accent, 0.3F), lit));
            }
            if (active > 0.0F) {
                double line = (w - 14) * active;
                ui.round(x + (w - line) / 2, windowY + TABS - 6, line, 2.0, 1.0, ui.accent);
            }
            ui.centered(tab.title, x + w / 2, windowY + 7, Ui.mix(Ui.MUTED, Ui.TEXT, lit));
            x += w;
        }
    }

    private void header(SubPage sub, int y) {
        int left = windowX + 7;
        int right = windowX + windowW - 7;
        if (sub.isChanged()) {
            ui.dangerButton("back", "Back", left, y + 3, HEADER_BUTTON, 14, "Goes back without saving", pages::back);
        } else {
            ui.button("back", "Back", left, y + 3, HEADER_BUTTON, 14, "Back to " + pages.tab().title, pages::back);
        }
        if (sub.action() != null) {
            right -= HEADER_BUTTON;
            ui.button("save", sub.action(), right, y + 3, HEADER_BUTTON, 14, "Keeps your changes and goes back", () -> {
                if (sub.act()) {
                    pages.back();
                } else {
                    // The reason is at the top.
                    scrollToTop();
                }
            });
            right -= 6;
        }
        left += HEADER_BUTTON + 7;
        ui.text(ui.fit(sub.title(), right - left), left, y + 6, Ui.TEXT);
    }

    private void body(int x, int y, int w, int h) {
        scrollTarget = Math.clamp(scrollTarget, 0.0F, (float) maxScroll);
        float scroll = ui.ease("scroll", scrollTarget);
        ui.clip(x, y, w, h);
        int blockY = y + 3 - Math.round(scroll);
        int first = blockY;
        List<Block> blocks = pages.blocks();
        for (Block block : blocks) {
            blockY += block.draw(ui, x + 7, blockY, w - 18, y, y + h) + GAP;
        }
        if (blocks.isEmpty()) {
            ui.centered("Nothing found", x + w / 2, y + h / 2 - 4, Ui.MUTED);
        }
        maxScroll = Math.max(0, blockY - first - h);
        if (maxScroll > 0) {
            scrollbar(x + w - 7, y + 2, h - 4, scroll);
        }
        ui.unclip();
    }

    private void scrollbar(int x, int y, int h, float scroll) {
        int thumb = Math.max(14, h * h / (h + maxScroll));
        Ui.Press move = e -> scrollTarget = (float) ((e.y() - y - thumb / 2.0) / (h - thumb) * maxScroll);
        boolean over = ui.hit("scrollbar", x - 2, y, 8, h, "Drag, or use the mouse wheel", move, move);
        ui.round(x, y, 4.0, h, 2.0, SCROLL_BACK);
        ui.round(x, y + (h - thumb) * Math.min(1.0F, scroll / maxScroll), 4.0, thumb, 2.0, Ui.mix(SCROLL_THUMB, ui.accent, ui.hover("scrollbar", over)));
    }

    private void scrollToTop() {
        scrollTo(0);
    }

    private Control.Field focusedField() {
        return ui.fields.stream().filter(field -> field.box == getFocused()).findFirst().orElse(null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        setFocused(null);
        Ui.Hit hit = ui.hitAt(event.x(), event.y());
        if (hit == null) {
            return false;
        }
        dragging = hit;
        hit.press().press(event);
        if (hit.drag() == null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging == null || dragging.drag() == null) {
            return false;
        }
        dragging.drag().press(event);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = null;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        scrollTarget = Math.clamp((float) (scrollTarget - scrollY * SCROLL_STEP), 0.0F, (float) maxScroll);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        SubPage sub = pages.sub();
        if (event.isEscape() && sub != null) {
            if (sub.isChanged()) {
                ui.confirm("back", pages::back);
            } else {
                pages.back();
            }
            return true;
        }
        if (event.isEscape() && pages.isSearching()) {
            pages.search().box.setValue("");
            return true;
        }
        Control.Field field = focusedField();
        if (field != null && !event.isEscape()) {
            if (field.key(event)) {
                return true;
            }
            if (event.isCycleFocus()) {
                int next = ui.fields.indexOf(field) + (event.hasShiftDown() ? -1 : 1);
                setFocused(ui.fields.get(Math.floorMod(next, ui.fields.size())).box);
                return true;
            }
            return field.box.keyPressed(event);
        }
        if (pages.guiKey.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // For the game test.

    /** Where a control was in the last frame: x, y, width and height; or null. */
    public int[] find(String id) {
        Ui.Hit hit = ui.hit(id);
        return hit == null ? null : new int[]{hit.x(), hit.y(), hit.w(), hit.h()};
    }

    public List<String> controls() {
        return ui.hits().stream().map(Ui.Hit::id).toList();
    }

    /** The controls of the last frame that have no hint, or one that does not fit. */
    public List<String> badHints() {
        return ui.hits().stream().filter(hit -> hit.hint() == null || hit.hint().isBlank() || font.width(hit.hint()) > windowW - 16)
                .map(hit -> hit.id() + ": " + hit.hint()).distinct().toList();
    }

    public int maxScroll() {
        return maxScroll;
    }

    public void scrollTo(int offset) {
        scrollTarget = offset;
        ui.jump("scroll", offset);
    }

    /** The window: x, y, width and height. */
    public int[] window() {
        return new int[]{windowX, windowY, windowW, windowH};
    }

    /** What is open in place of the page, or null. */
    public String subTitle() {
        return pages.sub() == null ? null : pages.sub().title();
    }
}
