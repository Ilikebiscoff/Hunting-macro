package dev.hollows.patterns;

import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.BlockLibrary;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.Succession;
import dev.hollowswaypoints.feature.Menu;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

/**
 * Block select mode: the pick-block key adds the block looked at to a succession, and the number keys choose the role.
 *
 * <p>Vanilla's pick-block and hotbar keys send packets, so their clicks are consumed here at the start of the tick,
 * before {@code Minecraft.handleKeybinds} looks at them. While the mode is off, no key is touched.
 */
public final class BlockSelect {
    private static final long HIGHLIGHT_NANOS = 3_000_000_000L;
    private static final int HUD_X = 6;
    /** Below the goal lines of Hollows Waypoints. */
    private static final int HUD_Y = 34;
    private static final int HUD_BACKGROUND = 0x80000000;

    /** The block picked last, while it is still highlighted. */
    record Highlight(BlockPos pos, int color) {
    }

    private final PatternController controller;
    private final Succession succession = new Succession();
    private final OrderRecording recording;
    private boolean on;
    private int role;
    private Highlight highlight;
    private long highlightEnd;

    BlockSelect(PatternController controller, Menu menu) {
        this.controller = controller;
        this.recording = new OrderRecording(controller, menu);
    }

    public boolean isOn() {
        return on;
    }

    void setOn(boolean on) {
        this.on = on;
        LocalChat.info(on ? "Block select is on. Middle-click adds a block, sneak + middle-click adds an alternative to the last one, 1-"
                + controller.settings().roles() + " choose the role" : "Block select is off");
    }

    public OrderRecording recording() {
        return recording;
    }

    public Succession succession() {
        return succession;
    }

    int role() {
        return Math.min(role, controller.settings().roles() - 1);
    }

    void nextRole() {
        role = (role() + 1) % controller.settings().roles();
    }

    /** Must run before vanilla handles its keys in the same tick. */
    void startTick(Minecraft client) {
        recording.startTick(client);
        if (!on || client.player == null || client.level == null) {
            return;
        }
        for (int i = 0; i < controller.settings().roles(); i++) {
            while (consume(client.options.keyHotbarSlots[i])) {
                role = i;
            }
        }
        while (consume(client.options.keyPickItem)) {
            pick(client);
        }
    }

    private static boolean consume(KeyMapping key) {
        return key.consumeClick();
    }

    private void pick(Minecraft client) {
        Optional<Blocks.Target> target = Blocks.target(client);
        if (target.isEmpty()) {
            LocalChat.warn("You are not looking at a block");
            return;
        }
        BlockPos pos = target.get().pos();
        String block = target.get().id();
        Succession.Spot spot = new Succession.Spot(pos.getX(), pos.getY(), pos.getZ());
        boolean alternative = client.player.isShiftKeyDown() && succession.addAlternative(block, spot);
        if (!alternative && !succession.add(role(), block, spot)) {
            LocalChat.warn("The succession is full (" + Succession.MAX_PICKS + " picks)");
            return;
        }
        controller.identify(List.of(block), BlockLibrary.Source.MIDDLE_CLICK, "");
        Succession.Pick pick = succession.picks().getLast();
        highlight = new Highlight(pos, Succession.roleColor(pick.role()));
        highlightEnd = System.nanoTime() + HIGHLIGHT_NANOS;
        LocalChat.info("Pick " + succession.picks().size() + " (" + Succession.roleName(pick.role()) + "): "
                + String.join(" or ", pick.blocks().stream().map(BlockIds::shorten).toList()));
    }

    Optional<Highlight> highlight() {
        if (highlight != null && System.nanoTime() - highlightEnd > 0) {
            highlight = null;
        }
        return Optional.ofNullable(highlight);
    }

    void leaveWorld() {
        highlight = null;
        recording.leaveWorld();
    }

    /** Saves the succession as a new pattern, switched off. */
    Optional<PatternDef> createPattern() {
        Optional<PatternDef> pattern = succession.toPattern(controller.patterns().stream().map(PatternDef::fullName).toList());
        pattern.ifPresent(created -> {
            controller.add(created);
            controller.library().usedFor(created.allBlocks(), created.fullName());
        });
        return pattern;
    }

    void drawHud(GuiGraphicsExtractor graphics) {
        recording.drawHud(graphics);
        Minecraft client = Minecraft.getInstance();
        if (!on || recording.isOn() || client.getDebugOverlay().showDebugScreen()) {
            return;
        }
        String start = "Block select  ";
        String end = " picks: " + succession.picks().size() + (succession.picks().isEmpty() ? "" : " (" + succession.order() + ")");
        int roles = controller.settings().roles();
        int roleWidth = 11;
        int width = client.font.width(start) + roles * roleWidth + client.font.width(end);
        graphics.fill(HUD_X - 3, HUD_Y - 3, HUD_X + width + 3, HUD_Y + 11, HUD_BACKGROUND);
        graphics.text(client.font, start, HUD_X, HUD_Y, OrderRecording.WHITE);
        int x = HUD_X + client.font.width(start);
        for (int i = 0; i < roles; i++) {
            int color = 0xFF000000 | Succession.roleColor(i);
            if (i == role()) {
                graphics.fill(x - 2, HUD_Y - 2, x + roleWidth - 3, HUD_Y + 10, color);
            }
            graphics.text(client.font, Succession.roleName(i), x, HUD_Y, i == role() ? 0xFF000000 : color, false);
            x += roleWidth;
        }
        graphics.text(client.font, end, x, HUD_Y, OrderRecording.WHITE);
    }
}
