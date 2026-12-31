package dev.hollowswaypoints;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

/** The big switches at the top of the Home page, side by side. */
final class BossTiles implements Block {
    private static final int HEIGHT = 40;
    private static final int GAP = 6;
    private static final int OFF = 0xFF2A2D37;

    record Tile(String name, IntSupplier color, BooleanSupplier on, Runnable flip) {
    }

    private final List<Tile> tiles;

    BossTiles(Tile... tiles) {
        this.tiles = List.of(tiles);
    }

    @Override
    public int draw(Ui ui, int x, int y, int w, int visibleTop, int visibleBottom) {
        int each = (w - GAP * (tiles.size() - 1)) / tiles.size();
        for (int i = 0; i < tiles.size() && y < visibleBottom && y + HEIGHT > visibleTop; i++) {
            Tile tile = tiles.get(i);
            int left = x + i * (each + GAP);
            boolean on = tile.on.getAsBoolean();
            String id = "boss:" + tile.name;
            boolean over = ui.hit(id, left, y, each, HEIGHT, on ? "Click to stop looking for it" : "Click to look for it", e -> tile.flip.run(), null);
            float lit = ui.ease(id, on ? 1.0F : 0.0F);
            int color = tile.color.getAsInt();
            float hover = ui.hover(id, over);
            ui.round(left, y, each, HEIGHT, 6.0, Ui.mix(OFF, color, lit * 0.75F + hover * 0.15F));
            ui.round(left + 1.5, y + 1.5, each - 3, HEIGHT - 3, 5.0, Ui.mix(OFF, color, lit * 0.16F + hover * 0.05F));
            ui.centered(ui.fit(tile.name, each - 8), left + each / 2, y + 9, on ? Ui.TEXT : Ui.MUTED);
            ui.centered(on ? "ON" : "OFF", left + each / 2, y + 23, on ? color : Ui.MUTED);
        }
        return HEIGHT;
    }
}
