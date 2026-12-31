package com.nablzz.addons.book;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.nablzz.addons.Feature;
import com.nablzz.addons.NablzzAddons;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.NablzzScreen.TableLine;
import com.nablzz.addons.Ui;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Book Combiner: buys nothing, sells nothing, only combines enchanted books from an input chest and stores the results.
 * /book opens its settings. Also /book catalogue | start [runs] | stop | pause | profit.
 * While it runs END stops and HOME pauses (they work inside menus too).
 */
public final class BookFeature implements Feature {
    static final Logger LOG = LoggerFactory.getLogger("nablzz-books");

    private static final int[] BOOKS_PER_RUN = {2, 4, 8, 16, 32, 64};
    private static final int[] MIN_STOCK = {0, 16, 64, 256, 1024, 4096};
    private static final int[] MIN_DAILY = {0, 1, 5, 20, 100, 500};
    private static final String SETUP = "Setup", CATALOGUE = "Catalogue";

    private static int runLimit;
    private static String search = "";
    private static boolean showProfit, endWasDown, homeWasDown;
    /** /book catalogue: the next time the settings open, the catalogue is the first tab. */
    private static boolean catalogueFirst;

    // the tables are only rebuilt when something changed
    private static String profitKey = "", catalogueKey = "";
    private static List<TableLine> profitLines = List.of(), catalogueLines = List.of();

    // ---- Feature ------------------------------------------------------------------------------------------

    @Override
    public String id() {
        return "book";
    }

    @Override
    public String name() {
        return "Book Combiner";
    }

    @Override
    public String description() {
        return "Combines enchanted books from a chest in the anvil and stores the results.";
    }

    @Override
    public String island() {
        return "Anywhere";
    }

    @Override
    public String category() {
        return "Macros";
    }

    @Override
    public boolean moves() {
        return false;
    }

    @Override
    public void init() {
        Config.load();

        // Every frame: run the macro (fast reactions + smooth turns) and draw the HUD.
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("nablzzaddons", "book_hud"), BookFeature::hud);
        ClientTickEvents.END_CLIENT_TICK.register(BookFeature::tick); // still runs when the HUD is hidden (F1)

        ClientReceiveMessageEvents.GAME.register((msg, overlay) -> {
            if (!overlay) Macro.onChat(msg.getString());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> Macro.stop("Disconnected.", false)));

        ClientCommandRegistrationCallback.EVENT.register((d, reg) -> d.register(ClientCommands.literal("book")
                .executes(c -> run(() -> NablzzAddons.openGui("book")))
                .then(ClientCommands.literal("start")
                        .executes(c -> run(() -> Macro.start(0)))
                        .then(ClientCommands.argument("runs", IntegerArgumentType.integer(1))
                                .executes(c -> run(() -> Macro.start(IntegerArgumentType.getInteger(c, "runs"))))))
                .then(ClientCommands.literal("catalogue").executes(c -> run(() -> {
                    catalogueFirst = true;
                    NablzzAddons.openGui("book");
                })))
                .then(ClientCommands.literal("stop").executes(c -> run(() -> Macro.stop("Stopped.", true))))
                .then(ClientCommands.literal("pause").executes(c -> run(Macro::togglePause)))
                .then(ClientCommands.literal("profit").executes(c -> run(() -> {
                    Bazaar.refresh();
                    showProfit = true;
                })))));
    }

    private static int run(Runnable r) {
        r.run();
        return 1;
    }

    @Override
    public boolean isRunning() {
        return Macro.running();
    }

    @Override
    public String status() {
        return !Macro.running() ? "Stopped" : Macro.paused() ? "Paused" : Macro.status;
    }

    /** The first step runs on the next frame, so the settings screen that called this has time to close. */
    @Override
    public void start(Minecraft mc) {
        Macro.start(runLimit);
    }

    @Override
    public void stop(Minecraft mc) {
        Macro.stop("Stopped.", true);
    }

    @Override
    public void saveSettings() {
        Config.save();
    }

    @Override
    public Map<String, Double> sessionCounters() {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("Books", (double) Macro.totalBooks());
        m.put("Coins (est.)", Macro.totalCoins());
        return m;
    }

    @Override
    public String sessionMain() {
        return "Books";
    }

    @Override
    public void report(Consumer<String> out) {
        Config c = Config.I;
        out.accept("state: " + status() + ", last: " + Macro.status + ", books " + Macro.made() + ", coins " + Books.coins(Macro.coins()));
        String problem = Macro.problem();
        if (!problem.isEmpty()) out.accept("not ready: " + problem);
        out.accept("book: " + (c.enchant.isEmpty() ? "none" : c.enchant) + ", level " + (c.startLevel > 0 ? Books.roman(c.startLevel) : "lowest")
                + ", " + c.booksPerRun + " per run, anvil " + (c.usePlacedAnvil ? "placed" : "/anvil"));
        out.accept("input " + Config.show(c.input) + ", output " + Config.show(c.output) + ", anvil " + Config.show(c.anvil));
        out.accept("timing: " + Timing.describe() + ", turn " + c.turnMs + ", click " + c.clickGapMs + ", shift " + c.shiftClickMs
                + ", combine +" + c.combineDelayMs + ", timeout " + c.timeoutMs);
        out.accept("prices: " + (Bazaar.ready() ? "loaded" : "none") + (Bazaar.error.isEmpty() ? "" : " (" + Bazaar.error + ")")
                + ", " + (c.useOrders ? "orders" : "instant") + ", guard " + c.profitGuard + " min " + Books.coins(c.minProfit)
                + ", learned limits " + c.anvilCap);
    }

    // ---- loop ---------------------------------------------------------------------------------------------

    private static void tick(Minecraft mc) {
        Macro.frame();
        if (mc.player == null) return;
        if (showProfit && Bazaar.ready()) {
            showProfit = false;
            printProfit();
        }
        // END / HOME read straight from the keyboard so they also work inside chest menus
        if (!(mc.gui.screen() instanceof ChatScreen)) {
            boolean end = InputConstants.isKeyDown(InputConstants.KEY_END);
            boolean home = InputConstants.isKeyDown(InputConstants.KEY_HOME);
            if (end && !endWasDown) Macro.stop("Stopped (END).", true);
            if (home && !homeWasDown) Macro.togglePause();
            endWasDown = end;
            homeWasDown = home;
        }
    }

    private static void printProfit() {
        Config c = Config.I;
        if (c.enchant.isEmpty()) {
            Macro.say("§cPick a book in /book first.");
            return;
        }
        int shown = 0;
        for (int lvl = 1; lvl <= 10; lvl++) {
            Bazaar.Craft cr = Bazaar.craft(lvl);
            if (cr == null) continue;
            shown++;
            Macro.say("§6" + c.enchant + " " + route(cr) + "§7: cost " + Books.coins(cr.cost()) + ", sells " + Books.coins(cr.value())
                    + (cr.profit() >= 0 ? " §a= " : " §c= ") + Books.coins(cr.profit()));
        }
        if (shown == 0) Macro.say("§cNo Bazaar prices for " + c.enchant + ".");
    }

    private static void hud(GuiGraphicsExtractor g, DeltaTracker dt) {
        Macro.frame();
        if (!Macro.running() || !Config.I.hud) return;
        Ui.alpha = 1f;
        String a = "§dBook Combiner §7" + (Macro.paused() ? "§e(paused)" : Macro.status);
        String b = "§f" + Macro.made() + " books §7| §6" + Books.coins(Macro.coins()) + " §7| "
                + Books.coins(Macro.coins() / Macro.hours()) + "/h";
        int w = Math.max(Ui.tw(a), Ui.tw(b)) + 12;
        Ui.rr(g, 4, 4, w, 28, 4, 0xB0101218);
        Ui.textShadow(g, a, 10, 8, 0xFFFFFFFF);
        Ui.textShadow(g, b, 10, 19, 0xFFFFFFFF);
    }

    // ---- settings -----------------------------------------------------------------------------------------

    @Override
    public void buildScreen(NablzzScreen.Builder ui) {
        boolean first = catalogueFirst;
        catalogueFirst = false;
        if (first) catalogueTab(ui);
        dashboardTab(ui);
        setupTab(ui);
        if (!first) catalogueTab(ui);
        speedTab(ui);
    }

    private static void dashboardTab(NablzzScreen.Builder ui) {
        Config c = Config.I;
        ui.tab("Dashboard", "D");
        ui.section("Overview");
        ui.hero(() -> {
            if (Macro.running()) return Macro.paused() ? "Paused" : Macro.status;
            String problem = Macro.problem();
            return problem.isEmpty() ? "Ready. " + Macro.status : problem;
        }, "Book combiner");
        ui.tiles(() -> {
            double hours = Math.max(1, c.lifeMs) / 3_600_000.0;
            boolean any = Macro.running() || Macro.made() > 0;
            return new String[][]{
                    {"" + Macro.made(), "Books this session"},
                    {Books.coins(Macro.coins()), "Coins this session"},
                    {any ? Books.coins(Macro.coins() / Macro.hours()) : "0", "Coins / hour"},
                    {"" + c.lifeBooks, "Books in total"},
                    {Books.coins(c.lifeCoins), "Coins in total"},
                    {String.format(Locale.ROOT, "%.1f", c.lifeBooks / hours), "Books / hour in total"},
            };
        });
        ui.nums("Stop after", "Stops after this many books are made. 0 = go on until the input chest is empty.", new String[]{"runs"},
                new java.util.function.IntSupplier[]{() -> runLimit}, new java.util.function.IntConsumer[]{v -> runLimit = Math.max(0, v)});
        ui.button("Pause", "Pauses or resumes. The same as the HOME key.", "Pause / resume", false, Macro::togglePause);

        ui.section("Profit per run");
        ui.info("Prices", "Where the profit comes from.", () -> priceState() + (c.useOrders ? "orders" : "instant") + ", -" + c.taxPct + "% tax");
        ui.table(new String[]{"Levels", "Cost", "Sells for", "Profit"}, new double[]{2, 2, 2, 2}, new boolean[]{false, true, true, true},
                "Pick a book that is sold on the Bazaar.", BookFeature::profitTable);

        ui.section("How it works");
        ui.note("Stand where you can reach both chests. Each run takes books of one level from the input chest, combines them in the anvil "
                + "and puts the result in the output chest. /anvil needs a Booster Cookie; a placed anvil does not.");
        ui.note("While it runs: END stops, HOME pauses, also inside menus. It waits while this screen is open.");
    }

    private static void setupTab(NablzzScreen.Builder ui) {
        Config c = Config.I;
        ui.tab(SETUP, "S");
        ui.section("Book");
        ui.text("Book", "The enchantment, for example Ultimate Wise. The catalogue can fill this in.", () -> c.enchant, v -> {
            String t = Config.titleCase(v);
            if (!t.equals(c.enchant)) c.startLevel = 0; // a different book: take its lowest level
            c.enchant = t;
        }, 150, "Ultimate Wise");
        String[] amounts = new String[BOOKS_PER_RUN.length];
        for (int i = 0; i < amounts.length; i++) amounts[i] = BOOKS_PER_RUN[i] + " books";
        ui.choice("Books per run", "How many books go into one result. 16 books = 4 levels higher.", amounts,
                () -> index(BOOKS_PER_RUN, c.booksPerRun), i -> {
                    c.booksPerRun = BOOKS_PER_RUN[i];
                    c.startLevel = 0;
                });
        String[] levels = Books.ROMAN.clone();
        levels[0] = "lowest";
        ui.choice("Take level", "Level of the books it takes. Lowest = the lowest level with enough books.", levels,
                () -> c.startLevel, i -> c.startLevel = i);
        ui.info("Result", "What one run makes.", () -> c.startLevel == 0 ? "+" + Books.steps(c.booksPerRun) + " levels"
                : Books.roman(c.startLevel) + " to " + Books.roman(Math.min(10, c.startLevel + Books.steps(c.booksPerRun))));

        ui.section("Places");
        ui.note("Close this screen, look at the block, open the screen again and press Set.");
        place(ui, "Input chest", "The chest with the books.", () -> c.input, p -> c.input = p);
        place(ui, "Output chest", "The chest for the results.", () -> c.output, p -> c.output = p);
        ui.choice("Anvil", "/anvil needs a Booster Cookie. Placed = the anvil block you set below.", new String[]{"/anvil", "placed"},
                () -> c.usePlacedAnvil ? 1 : 0, i -> c.usePlacedAnvil = i == 1);
        place(ui, "Placed anvil", "An anvil you can reach from the same spot.", () -> c.anvil, p -> {
            c.anvil = p;
            c.usePlacedAnvil = true;
        });

        ui.section("Profit");
        ui.toggle("Profit guard", "Stops when a run would make less than the minimum profit.", () -> c.profitGuard, v -> c.profitGuard = v);
        ui.text("Minimum profit", "Coins per run, for example 50k or 1m.", () -> String.valueOf((long) c.minProfit), v -> {
            Double n = coins(v);
            if (n != null) c.minProfit = n; // keep the old value until it is a number
        }, 80, "0");
        ui.choice("Prices", "Instant = instant buy and instant sell. Orders = buy order and sell offer.", new String[]{"instant", "orders"},
                () -> c.useOrders ? 1 : 0, i -> c.useOrders = i == 1);
    }

    private static void place(NablzzScreen.Builder ui, String label, String hint, Supplier<int[]> get, Consumer<int[]> set) {
        ui.info(label, hint, () -> Config.show(get.get()), Ui.TEXT);
        ui.button("", "Uses the block you are looking at.", "Set " + label.toLowerCase(Locale.ROOT), false, () -> {
            HitResult h = Minecraft.getInstance().hitResult; // opening a screen does not move the crosshair
            if (h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK) {
                set.accept(Config.arr(b.getBlockPos()));
                ui.markDirty();
                ui.flash(label + " set.");
            } else {
                ui.flash("Look at the block first: close this screen, aim, open it again.");
            }
        });
    }

    private static void catalogueTab(NablzzScreen.Builder ui) {
        Config c = Config.I;
        ui.tab(CATALOGUE, "C");
        ui.section("Filters");
        ui.text("Search", "Part of the name of a book.", () -> search, v -> search = v, 150, "name");
        ui.choice("Sort by", "The best books come first.", Bazaar.SORTS, () -> c.catSort, i -> c.catSort = i);
        ui.choice("Stock at least", "Books of the needed level for sale right now.", labels(MIN_STOCK), () -> index(MIN_STOCK, c.catMinStock), i -> c.catMinStock = MIN_STOCK[i]);
        ui.choice("Sells per day at least", "How many of the results are sold per day.", labels(MIN_DAILY), () -> index(MIN_DAILY, c.catMinDaily), i -> c.catMinDaily = MIN_DAILY[i]);
        ui.toggle("Hide losses", "Hides books that lose coins.", () -> c.catHideLoss, v -> c.catHideLoss = v);
        ui.toggle("Hide drop-only books", "Over 100% return usually means the anvil cannot make that level.", () -> c.catHideSuspicious, v -> c.catHideSuspicious = v);
        ui.choice("Prices", "Instant = instant buy and instant sell. Orders = buy order and sell offer.", new String[]{"instant", "orders"},
                () -> c.useOrders ? 1 : 0, i -> c.useOrders = i == 1);
        ui.confirmButton("Learned anvil limits", "Forgets the levels the anvil refused to combine.", "Reset", () -> {
            c.anvilCap.clear();
            ui.markDirty();
            ui.flash("Learned limits reset.");
        });

        ui.section("Books");
        ui.info("Shown", "Each book once: the best way to its highest level.", () -> {
            int n = catalogueTable(ui).size();
            return Bazaar.ready() ? n + " of " + Bazaar.lastTotal + " books, " + c.anvilCap.size() + " learned limits" : priceState();
        });
        ui.note("Click a book to use it. Profit / day = profit x runs per day the market can take.");
        ui.tableOpenTab(SETUP, new String[]{"Book", "Profit", "ROI", "Cost", "Stock", "Buys / day", "Sells / day", "Profit / day"},
                new double[]{3.2, 1.3, 1, 1.3, 1, 1, 1, 1.3}, new boolean[]{false, true, true, true, true, true, true, true},
                "No books match. Lower the filters or show losses.", () -> catalogueTable(ui));
    }

    private static void speedTab(NablzzScreen.Builder ui) {
        Config c = Config.I;
        ui.tab("Speed", "T");
        ui.section("Timing");
        ui.toggle("Auto timing", "Learns your ping and the delay the anvil needs.", () -> c.autoTiming, v -> c.autoTiming = v);
        ui.info("Learned", "What auto timing uses now.", Timing::describe);
        ui.islider("Turn time", "Time to turn to a chest or the anvil.", 50, 500, () -> c.turnMs, v -> c.turnMs = v, " ms");
        ui.islider("Click gap", "Time between two clicks.", 0, 200, () -> c.clickGapMs, v -> c.clickGapMs = v, " ms");
        ui.islider("Shift-click gap", "Time between two books moved with shift-click.", 0, 200, () -> c.shiftClickMs, v -> c.shiftClickMs = v, " ms");
        ui.islider("Combine delay", "Extra wait before the anvil is clicked.", 0, 500, () -> c.combineDelayMs, v -> c.combineDelayMs = v, " ms");
        ui.section("Display");
        ui.toggle("HUD", "Shows books and coins in the corner while it runs.", () -> c.hud, v -> c.hud = v);
        ui.toggle("Sound when done", "Plays a sound when it finishes. The Safety section has the alarm for problems.", () -> c.sound, v -> c.sound = v);
    }

    // ---- tables -------------------------------------------------------------------------------------------

    /** Empty when the prices are there, otherwise why not. */
    private static String priceState() {
        if (Bazaar.ready()) return "";
        return (Bazaar.error.isEmpty() ? "Loading Bazaar prices" : Bazaar.error) + " ";
    }

    private static List<TableLine> profitTable() {
        Bazaar.refresh();
        Config c = Config.I;
        String key = Bazaar.version() + "|" + c.enchant + "|" + c.booksPerRun + "|" + c.useOrders + "|" + c.taxPct;
        if (key.equals(profitKey)) return profitLines;
        List<TableLine> out = new ArrayList<>();
        for (int lvl = 1; lvl <= 10; lvl++) {
            Bazaar.Craft cr = Bazaar.craft(lvl);
            if (cr == null) continue;
            out.add(new TableLine(new String[]{route(cr), Books.coins(cr.cost()), Books.coins(cr.value()), Books.coins(cr.profit())},
                    new int[]{0, Ui.MUTED, 0, cr.profit() >= 0 ? Ui.GOOD : Ui.BAD}, ""));
        }
        profitKey = key;
        profitLines = out;
        return out;
    }

    private static List<TableLine> catalogueTable(NablzzScreen.Builder ui) {
        Bazaar.refresh();
        Config c = Config.I;
        String key = System.identityHashCode(ui) + "|" + Bazaar.version() + "|" + c.enchant + "|" + c.useOrders + "|" + c.taxPct + "|" + c.catSort + "|" + c.catMinStock
                + "|" + c.catMinDaily + "|" + c.catHideLoss + "|" + c.catHideSuspicious + "|" + c.anvilCap + "|" + search;
        if (key.equals(catalogueKey)) return catalogueLines;
        List<TableLine> out = new ArrayList<>();
        String want = Books.norm(search), chosen = Books.norm(c.enchant);
        for (Bazaar.Craft cr : Bazaar.catalogue()) {
            String name = Books.norm(cr.enchant());
            if (!name.contains(want)) continue;
            int profit = cr.profit() >= 0 ? Ui.GOOD : Ui.BAD;
            out.add(new TableLine(new String[]{
                    cr.enchant() + " " + route(cr) + " x" + cr.books(), Books.coins(cr.profit()), String.format(Locale.ROOT, "%.0f%%", cr.roi()),
                    Books.coins(cr.cost()), Books.coins(cr.inStock()), Books.coins(cr.inPerDay()), Books.coins(cr.outPerDay()), Books.coins(cr.profitPerDay())},
                    new int[]{name.equals(chosen) ? Ui.accent : cr.suspicious() ? Ui.WARN : 0, profit, profit, Ui.MUTED,
                            cr.inStock() >= cr.books() ? 0 : Ui.WARN, Ui.MUTED, cr.outPerDay() >= 1 ? 0 : Ui.WARN, Ui.GOOD},
                    cr.suspicious() ? "Over 100% return: the anvil can probably not make this level." : "", () -> choose(ui, cr)));
        }
        catalogueKey = key;
        catalogueLines = out;
        return out;
    }

    private static void choose(NablzzScreen.Builder ui, Bazaar.Craft cr) {
        Config c = Config.I;
        c.enchant = cr.enchant();
        c.startLevel = cr.from();
        c.booksPerRun = cr.books();
        ui.markDirty();
        ui.flash("Selected " + cr.enchant() + ": " + cr.books() + "x " + route(cr) + ", " + Books.coins(cr.profit()) + " per run");
    }

    private static String route(Bazaar.Craft cr) {
        return Books.roman(cr.from()) + "→" + Books.roman(Math.min(10, cr.to()));
    }

    // ---- small helpers ------------------------------------------------------------------------------------

    /** Position of the value in the options (the last one that is not above it). */
    private static int index(int[] options, int value) {
        int at = 0;
        for (int i = 0; i < options.length; i++) if (options[i] <= value) at = i;
        return at;
    }

    private static String[] labels(int[] options) {
        String[] out = new String[options.length];
        for (int i = 0; i < out.length; i++) out[i] = options[i] == 0 ? "any" : "" + options[i];
        return out;
    }

    /** "50k" -> 50000, "" -> 0, null when it is not a number. */
    static Double coins(String text) {
        String t = text.trim().toLowerCase(Locale.ROOT).replace(",", "");
        double times = 1;
        if (t.endsWith("k")) times = 1_000;
        else if (t.endsWith("m")) times = 1_000_000;
        if (times > 1) t = t.substring(0, t.length() - 1);
        if (t.isBlank()) return times > 1 ? null : (Double) 0.0;
        try {
            double v = Double.parseDouble(t) * times;
            return Double.isFinite(v) ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
