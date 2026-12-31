package com.nablzz.addons.flint;

import com.nablzz.addons.Updater;
import com.nablzz.addons.flint.path.Pos;
import com.nablzz.addons.movement.Movement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** The report behind {@code /flint dev}: everything needed to find out what went wrong, copied to the clipboard. */
final class Dev {
    private Dev() {}

    static void copy(Minecraft mc) {
        String r = report(mc);
        mc.keyboardHandler.setClipboard(r);
        Chat.msg("Report copied (" + r.length() + " characters). Paste it in the chat with Claude.");
    }

    static String report(Minecraft mc) {
        Macro m = Macro.INSTANCE;
        StringBuilder b = new StringBuilder();
        line(b, "Nablzz Addons", Updater.versionInfo() + ", Minecraft " + net.minecraft.SharedConstants.getCurrentVersion().name());
        line(b, "Status", m.status() + (m.running() ? "" : " (not running)") + ", ran " + m.ranMs() / 1000 + " s, " + mc.getFps() + " fps");
        LocalPlayer p = mc.player;
        if (p == null) return b.append("Not in a world.\n").toString();

        line(b, "Position", String.format("%.1f %.1f %.1f, yaw %.0f pitch %.0f, on ground %s, health %.0f/%.0f", p.getX(), p.getY(), p.getZ(),
                p.getYRot(), p.getXRot(), p.onGround(), p.getHealth(), p.getMaxHealth()));
        line(b, "Place", Sidebar.place(mc) + ", tab area \"" + Sidebar.area(mc) + "\", in the mines box "
                + Config.inMines(p.getX(), p.getY(), p.getZ()) + ", " + (int) new com.nablzz.addons.flint.path.Point(p.getX(), p.getY(), p.getZ()).distance(Macro.entrance())
                + " blocks from the entrance point");
        List<String> side = Sidebar.lines(mc);
        line(b, "Sidebar", "\"" + Sidebar.title(mc) + "\" " + (side == null ? "none" : side.toString()));
        b.append("Hotbar     ");
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty()) b.append(i + 1).append('=').append(Items.id(st).isEmpty() ? st.getItem().toString() : Items.id(st)).append(' ');
        }
        b.append(", ").append(p.getInventory().getFreeSlot() < 0 ? "inventory full" : "has free slots").append('\n');

        b.append('\n');
        line(b, "Stats", m.stats.result + "; using spread " + Config.spread + ", fortune " + Config.fortune + ", speed " + Config.speed);
        line(b, "Mining", m.miner.stats());
        line(b, "Target", m.miner.target() + ", " + m.miner.inReach() + " in reach");
        line(b, "Flint", m.flintLeft(p) + " left in loaded chunks (" + m.gravel() + " gravel), about " + m.flintMined() + " mined");
        line(b, "Respawn", m.respawn());
        line(b, "Sword", m.boost.stats());

        b.append('\n');
        line(b, "Path", m.walk.stats());
        if (m.walk.stand() != null) line(b, "Stand", m.walk.stand().feet() + ", " + m.walk.stand().targets().size() + " targets");
        line(b, "Route", m.route.size() + " points");
        line(b, "Movement", Movement.mode(FlintFeature.ID) + ", " + m.hops + " teleports " + m.mover.status());
        line(b, "Ground", ground(mc, p));

        b.append('\n');
        line(b, "Players", m.players.inMines() + " in the mines, on the avoid list here: " + (Players.listed(mc) != null) + "; last look: " + m.lookedFor());
        line(b, "Swaps", m.swaps + ", cooldown " + m.cooldownLeft() + " s, reasons " + m.reasonsLeft());

        b.append("\nSettings\n").append(Config.json());
        b.append("\n\nEvents\n");
        for (String e : Chat.recent()) b.append(e).append('\n');
        return b.toString();
    }

    private static void line(StringBuilder b, String name, String value) {
        b.append(String.format("%-13s", name)).append(value).append('\n');
    }

    /** The 5x5 cells around the feet as the pathfinder sees them, for three heights. */
    private static String ground(Minecraft mc, LocalPlayer p) {
        WorldView v = Macro.INSTANCE.world;
        WorldView.Grid g = v.grid();
        String names = "?.#_|~";
        StringBuilder b = new StringBuilder("(? unknown, . air, # solid, _ low, | tall, ~ fluid, g gravel)");
        var c = new Pos(p.blockPosition().getX(), p.blockPosition().getY(), p.blockPosition().getZ());
        for (int z = -2; z <= 2; z++) {
            b.append("\n           ");
            for (int y = -1; y <= 1; y++) {
                for (int x = -2; x <= 2; x++)
                    b.append(g.gravel(c.x() + x, c.y() + y, c.z() + z) ? 'g' : names.charAt(g.type(c.x() + x, c.y() + y, c.z() + z)));
                b.append("   ");
            }
        }
        return b.toString();
    }
}
