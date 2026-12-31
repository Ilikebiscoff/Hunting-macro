package dev.hollows.patterns;

import com.mojang.blaze3d.platform.InputConstants;
import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.BlockLibrary;
import dev.hollows.patterns.core.OrderRecorder;
import dev.hollows.patterns.core.OrderRecorder.Step;
import dev.hollows.patterns.core.Succession;
import dev.hollowswaypoints.feature.Menu;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Records an order: while it runs, the pick-block key adds the block looked at as the next step. Like block select, it
 * consumes vanilla's clicks at the start of the tick, so nothing is picked, no slot changes and nothing is sent.
 */
public final class OrderRecording {
    static final int WHITE = 0xFFFFFFFF;
    private static final int YELLOW = 0xFFFFE070;
    private static final int HUD_X = 6;
    /** Below the goal lines of Hollows Waypoints. */
    private static final int HUD_Y = 34;
    private static final int LINE = 10;
    private static final int MAX_HUD_WIDTH = 330;
    private static final int HUD_BACKGROUND = 0xA0000000;

    private final PatternController controller;
    private final Menu menu;
    private KeyMapping[] finishKeys = {};
    private KeyMapping undoKey;
    private KeyMapping cancelKey;

    /** Null while nothing is recorded. */
    private OrderRecorder recorder;
    private String structure = "";
    private Consumer<List<Step>> finish;

    OrderRecording(PatternController controller, Menu menu) {
        this.controller = controller;
        this.menu = menu;
    }

    /** These keys are not registered with the game, so they are fixed and do not appear in Options. They only listen. */
    void createKeys(KeyMapping.Category category) {
        finishKeys = new KeyMapping[] {key("finish", InputConstants.KEY_RETURN, category), key("finish_numpad", InputConstants.KEY_NUMPADENTER, category)};
        undoKey = key("undo", InputConstants.KEY_BACKSPACE, category);
        cancelKey = key("cancel", InputConstants.KEY_ESCAPE, category);
    }

    private static KeyMapping key(String name, int key, KeyMapping.Category category) {
        return new KeyMapping("key." + HollowsPatternsClient.ID + ".record_" + name, key, category);
    }

    /**
     * Closes the menu and starts. The menu opens again when the player finishes or cancels.
     *
     * @param name of the structure being recorded, for the HUD
     * @param done takes the steps; not called if the player cancels
     */
    void start(String name, Consumer<List<Step>> done) {
        recorder = new OrderRecorder();
        structure = name;
        finish = done;
        menu.close();
    }

    public boolean isOn() {
        return recorder != null;
    }

    public List<Step> steps() {
        return recorder == null ? List.of() : recorder.steps();
    }

    /** Must run before vanilla and block select handle their keys in the same tick. */
    void startTick(Minecraft client) {
        boolean done = false;
        for (KeyMapping key : finishKeys) {
            done |= clicks(key) > 0;
        }
        int undos = clicks(undoKey);
        // The game has opened its pause menu by now; the Hollows menu replaces it.
        boolean cancelled = clicks(cancelKey) > 0;
        if (recorder == null || client.player == null || client.level == null) {
            return;
        }
        for (KeyMapping key : client.options.keyHotbarSlots) {
            clicks(key);
        }
        for (int i = clicks(client.options.keyPickItem); i > 0; i--) {
            pick(client);
        }
        for (; undos > 0; undos--) {
            recorder.undo();
        }
        if (cancelled) {
            stop();
        } else if (done) {
            finish();
        }
    }

    private static int clicks(KeyMapping key) {
        int clicks = 0;
        while (key != null && key.consumeClick()) {
            clicks++;
        }
        return clicks;
    }

    private void pick(Minecraft client) {
        Optional<Blocks.Target> target = Blocks.target(client);
        if (target.isEmpty()) {
            LocalChat.warn("You are not looking at a block");
            return;
        }
        String block = target.get().id();
        var pos = target.get().pos();
        OrderRecorder.Outcome outcome = client.player.isShiftKeyDown() ? recorder.addAlternative(block)
                : recorder.add(new Succession.Spot(pos.getX(), pos.getY(), pos.getZ()), block);
        String name = BlockIds.shorten(block);
        int steps = recorder.steps().size();
        switch (outcome) {
            case ADDED, ALTERNATIVE_ADDED -> {
            }
            case ADDED_TOO_FAR -> LocalChat.warn("Block " + steps + " is too far from block " + (steps - 1) + ": at most "
                    + (OrderRecorder.MAX_DISTANCE - 1) + " blocks may lie between them. As it is, this order can never match. Backspace takes it back");
            case ALREADY_PICKED -> LocalChat.warn("That block already has a number");
            case ALREADY_ALTERNATIVE -> LocalChat.warn("Block " + steps + " may already be " + name);
            case NO_STEP_YET -> LocalChat.warn("Pick a block first, then sneak + middle-click what else it could be");
            case FULL -> LocalChat.warn("An order can have at most " + OrderRecorder.MAX_STEPS + " blocks");
        }
        if (outcome.compareTo(OrderRecorder.Outcome.ALREADY_PICKED) < 0) {
            controller.identify(List.of(block), BlockLibrary.Source.MIDDLE_CLICK, "");
        }
    }

    private void finish() {
        if (recorder.steps().size() < 2) {
            LocalChat.warn("Pick at least 2 blocks. Esc cancels");
            return;
        }
        finish.accept(recorder.steps());
        stop();
    }

    private void stop() {
        leaveWorld();
        menu.open();
    }

    void leaveWorld() {
        recorder = null;
        finish = null;
    }

    /** Breaks a text at spaces. */
    private static List<String> wrap(Font font, String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.width(longer) > maxWidth) {
                lines.add(line);
                line = word;
            } else {
                line = longer;
            }
        }
        lines.add(line);
        return lines;
    }

    void drawHud(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (recorder == null || client.getDebugOverlay().showDebugScreen()) {
            return;
        }
        List<Step> steps = recorder.steps();
        List<String> lines = new ArrayList<>();
        lines.add("Structure: " + structure);
        int count = steps.size();
        lines.addAll(wrap(client.font, "Recording: " + count + (count == 1 ? " block" : " blocks")
                + " (middle-click each block in order; Enter = finish, Backspace = undo last, Esc = cancel)", MAX_HUD_WIDTH));
        lines.add(steps.isEmpty() ? "Sneak + middle-click: the last block could also be this one" : "Last: " + count + " "
                + String.join(" or ", steps.getLast().blocks().stream().map(BlockIds::shorten).toList()));
        int width = lines.stream().mapToInt(client.font::width).max().orElse(0);
        graphics.fill(HUD_X - 3, HUD_Y - 3, HUD_X + width + 3, HUD_Y + lines.size() * LINE + 1, HUD_BACKGROUND);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(client.font, lines.get(i), HUD_X, HUD_Y + i * LINE, i == 0 || i == lines.size() - 1 ? YELLOW : WHITE);
        }
    }
}
