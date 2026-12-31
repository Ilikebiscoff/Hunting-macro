package dev.hollowswaypoints;

import dev.hollows.debugdump.DebugDump;
import dev.hollowswaypoints.feature.Form;
import dev.hollowswaypoints.feature.Outcome;
import dev.hollowswaypoints.feature.PatternFeatures;
import dev.hollowswaypoints.feature.PatternFeatures.Boss;
import dev.hollowswaypoints.feature.PatternFeatures.Share;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Everything on the menu. Lives as long as the game, so that whatever the player left open is still open next time. */
final class MenuPages {
    enum Tab {
        HOME("Home", "The bosses and what was found"),
        STRUCTURES("Structures", "What the bosses may spawn at"),
        HUNT("Hunt", "How many to find in one lobby"),
        SHARE("Share", "Swap structures with friends"),
        SETTINGS("Settings", "Looks, distance and alerts");

        final String title;
        final String hint;

        Tab(String title, String hint) {
            this.title = title;
            this.hint = hint;
        }
    }

    private static final List<String> COLOR_NAMES = List.of("Green", "Pink", "Yellow", "Aqua", "Orange", "Red", "Blue", "White");
    private static final List<String> COLORS = List.of("#55FF55", "#FF55FF", "#FFFF55", "#55FFFF", "#FFAA00", "#FF5555", "#5599FF", "#FFFFFF");
    private static final String NEXT_COLOR = "Click for the next colour";
    private static final String DEFAULT_FILE = "my-structures";
    private static final int MAX_DUMP_ENTITIES = 256;

    final Config config;
    private final QuickSettings quick;
    final KeyMapping guiKey;
    private final KeyMapping toggleKey;
    private final WaypointStore store;
    private final LobbyHunt hunt;
    private final PatternFeatures patterns;
    private final DebugDump debug;
    private final Runnable save;

    /** Made when the menu opens for the first time, because it needs the game's font. */
    Ui ui;
    private Control.Field search;
    private Tab tab = Tab.HOME;
    private final Map<Tab, SubPage> open = new EnumMap<>(Tab.class);
    private final Map<Tab, List<Block>> pages = new EnumMap<>(Tab.class);
    /** The cards of the Structures page by id. */
    private final Map<String, Card> structureCards = new HashMap<>();
    private final List<Block> advanced = new ArrayList<>();
    private final List<Block> beforeMobs = new ArrayList<>();
    /** Targets have no equals, so each has its own card. */
    private final Map<Config.Target, Card> mobCards = new HashMap<>();
    private final List<Block> afterMobs = new ArrayList<>();
    private boolean advancedOpen;

    private String waypointError;
    private String exactError;
    private String mobError;
    private int newMobColor = 2;
    /** What the player chose not to share, so that new structures are included. */
    private final Set<String> notShared = new HashSet<>();
    private boolean shareBlocks = true;
    private boolean shareSettings;
    private Outcome shared;
    private Outcome imported;
    private List<Share.SharedFile> files = List.of();
    private Outcome exported;
    private int entityRadius;
    private int blockRadius = DebugDump.DEFAULT_BLOCK_RADIUS;

    MenuPages(Config config, QuickSettings quick, WaypointStore store, LobbyHunt hunt, PatternFeatures patterns, DebugDump debug, KeyMapping guiKey,
              KeyMapping toggleKey, Runnable save) {
        this.config = config;
        this.quick = quick;
        this.store = store;
        this.hunt = hunt;
        this.patterns = patterns;
        this.debug = debug;
        this.guiKey = guiKey;
        this.toggleKey = toggleKey;
        this.save = save;
    }

    /** Called when the menu opens. */
    void open() {
        if (ui == null) {
            ui = new Ui(Minecraft.getInstance().font);
            search = new Control.Field(ui, "Search", "Search all settings", 40, null);
            search.hint("Type a word, such as colour");
            pages.put(Tab.HOME, homePage());
            pages.put(Tab.HUNT, huntPage());
            pages.put(Tab.SHARE, sharePage());
            pages.put(Tab.SETTINGS, settingsPage());
            fillAdvanced();
        }
        ui.disarm();
        files = patterns.share().files();
        patterns.takeNewForm().ifPresent(this::showOnStructures);
    }

    Tab tab() {
        return tab;
    }

    void setTab(Tab chosen) {
        tab = chosen;
        search.box.setValue("");
        ui.disarm();
        if (tab == Tab.SHARE) {
            files = patterns.share().files();
        }
    }

    /** The field on the Settings page that searches every page. */
    Control.Field search() {
        return search;
    }

    boolean isSearching() {
        return tab == Tab.SETTINGS && sub() == null && !search.text().isBlank();
    }

    /** What is open in place of the current page, or null. */
    SubPage sub() {
        SubPage sub = open.get(tab);
        if (sub != null && sub.isOver()) {
            open.remove(tab);
            return null;
        }
        return sub;
    }

    void back() {
        open.remove(tab);
        ui.disarm();
    }

    private void show(Form form) {
        open.put(tab, new FormPage(form, ui, () -> config.exactNumbers));
    }

    private void showOnStructures(Form form) {
        setTab(Tab.STRUCTURES);
        show(form);
    }

    List<Block> blocks() {
        SubPage sub = sub();
        if (sub != null) {
            return sub.blocks();
        }
        if (isSearching()) {
            return Stream.of(pages.get(Tab.HOME), structuresPage(), pages.get(Tab.HUNT), pages.get(Tab.SHARE), pages.get(Tab.SETTINGS), advanced)
                    .flatMap(List::stream).filter(block -> block.matches(search.text())).toList();
        }
        if (tab == Tab.STRUCTURES) {
            return structuresPage();
        }
        if (tab == Tab.SETTINGS && advancedOpen) {
            return Stream.concat(pages.get(tab).stream(), advanced.stream()).toList();
        }
        return pages.get(tab);
    }

    private <T> Consumer<T> saving(Consumer<T> change) {
        return value -> {
            change.accept(value);
            save.run();
        };
    }

    private static String key(KeyMapping mapping) {
        return mapping.isUnbound() ? "not set" : mapping.getTranslatedKeyMessage().getString();
    }

    // ---- Home ----

    private List<Block> homePage() {
        Control.Field name = new Control.Field(ui, "Waypoint name", "Name", 40, null);
        name.hint("What to call this spot");
        return List.of(
                new BossTiles(tile(Config.BuiltIn.GUARDIAN, Boss.GUARDIAN), tile(Config.BuiltIn.CORLEONE, Boss.CORLEONE)),
                new Notice("status", () -> new Outcome(config.enabled, status()), null, null, null),
                new Notice("structures", this::searchNotice, () -> quick.searchedBosses().equals(quick.onBosses()) ? "Turn off" : "Turn on",
                        "Looks for places they may spawn, not tested in game",
                        () -> quick.setSearchOn(!quick.searchedBosses().equals(quick.onBosses()))),
                new Card("See through walls", "Off = only what you could see yourself")
                        .side(new Control.Toggle("See through walls", quick::seesThroughWalls, quick::setSeesThroughWalls).hint("Shows bosses and structures behind blocks")),
                new Card("Found here", this::foundText).show(
                        new Control.Items("Found list", "", this::found).hint("Deletes it. A boss that is nearby comes back"),
                        new Control.When(() -> !found().isEmpty(), new Control.Button("Clear all", () -> {
                            store.clear();
                            patterns.deleteAllFinds();
                        }).danger().hint("Deletes everything on this list"))),
                new Card("Add a waypoint", "Mark the spot where you stand").more(false, name, Control.Message.error(() -> waypointError),
                        new Control.Button("Add where I stand", () -> addHere(name)).hint("Puts a waypoint at your feet")));
    }

    private BossTiles.Tile tile(Config.BuiltIn builtIn, Boss boss) {
        return new BossTiles.Tile(builtIn.mob, () -> config.target(builtIn) == null ? Ui.TEXT : config.target(builtIn).rgb(), () -> quick.isOn(boss),
                () -> quick.setOn(boss, !quick.isOn(boss)));
    }

    private String status() {
        if (!config.enabled) {
            return "Hidden. Press " + key(toggleKey) + " to show waypoints";
        }
        if (quick.onBosses().isEmpty()) {
            return "Both are off. Click a boss to look for it";
        }
        return quick.searchedBosses().isEmpty() ? "Looking for bosses near you" : patterns.status();
    }

    /** So that nobody takes a boss that is on for a search of its structures. */
    private Outcome searchNotice() {
        return quick.onBosses().isEmpty() ? null
                : new Outcome(!quick.searchedBosses().isEmpty(), "Structure search: " + quick.searchState());
    }

    private record Spot(double distance, Control.Item item) {
    }

    private List<Control.Item> found() {
        List<Spot> spots = new ArrayList<>();
        store.all().stream().filter(config::shows).forEach(w ->
                spots.add(spot("w:" + w.name() + " " + w.coords(), w.name(), w.auto() ? "seen" : "", w.color(), w.x(), w.y(), w.z(), () -> store.remove(w))));
        patterns.finds().forEach(find ->
                spots.add(spot("s:" + find.id(), find.name(), "possible", find.color(), find.x(), find.y(), find.z(), () -> patterns.deleteFind(find.id()))));
        return spots.stream().sorted(Comparator.comparingDouble(Spot::distance)).map(Spot::item).toList();
    }

    private static Spot spot(String id, String name, String tag, int color, double x, double y, double z, Runnable remove) {
        LocalPlayer player = Minecraft.getInstance().player;
        double distance = player == null ? 0 : Math.sqrt(player.distanceToSqr(x, y, z));
        String at = (int) Math.floor(x) + " " + (int) Math.floor(y) + " " + (int) Math.floor(z);
        return new Spot(distance, new Control.Item(id, name, tag, 0xFF000000 | color, at + "  " + Math.round(distance) + "m", remove));
    }

    private String foundText() {
        int count = found().size();
        return count == 0 ? "Nothing yet. Fly around to load more of the map" : count == 1 ? "1 place" : count + " places, nearest first";
    }

    private void addHere(Control.Field name) {
        LocalPlayer player = Minecraft.getInstance().player;
        waypointError = name.text().isBlank() ? "Give it a name" : null;
        if (waypointError == null && player != null) {
            store.add(new Waypoint(name.text().strip(), player.getX(), player.getY(), player.getZ(), HollowsWaypoints.MANUAL_COLOR, false));
            name.box.setValue("");
        }
    }

    // ---- Structures ----

    private List<Block> structuresPage() {
        List<Block> page = new ArrayList<>();
        page.add(structureCards.computeIfAbsent("search", id -> new Card("Search for structures", "A match is a possible spawn, not proof")
                .side(new Control.Toggle("Search for structures", patterns::isSearchOn, patterns::setSearchOn).hint("Off = nothing is searched"))));
        for (PatternFeatures.Group group : patterns.groups()) {
            // The one without an id is for structures of nobody, which most players never have.
            if (!group.id().isEmpty() || !group.structures().isEmpty()) {
                page.add(structureCards.computeIfAbsent("group:" + group.id(), id -> groupCard(group.id(), group.name())));
            }
        }
        page.add(structureCards.computeIfAbsent("now", id -> new Card("Search now", "Looks through everything around you once").show(
                new Control.Button("Search now", () -> patterns.isSearching() ? "Searching..." : "Search now", patterns::searchNow)
                        .hint("Only what your game has loaded"),
                Control.Message.note(() -> String.join("\n", patterns.searchReport())))));
        return page;
    }

    private PatternFeatures.Group group(String id) {
        return patterns.groups().stream().filter(group -> group.id().equals(id)).findFirst()
                .orElseGet(() -> new PatternFeatures.Group(id, "", 0, false, Optional.empty(), List.of()));
    }

    private Card groupCard(String id, String name) {
        Card card = new Card("group:" + id, name, () -> {
            PatternFeatures.Group group = group(id);
            long on = group.structures().stream().filter(PatternFeatures.Structure::on).count();
            return group.on() ? on + " of " + group.structures().size() + " on" : group.boss().isPresent() ? "Off, see Home" : "Off";
        }).titleColor(() -> 0xFF000000 | group(id).color());
        List<Control> controls = new ArrayList<>(List.of(new Control.Entries("Structures of " + name, () -> group(id).structures().stream()
                .map(s -> new Control.Entry(s.id(), s.name(), s.ready() ? s.note() : "no blocks yet", s.on(), on -> setStructureOn(id, s.id(), on),
                        () -> patterns.recordBlocks(s.id()), () -> show(patterns.editStructure(s.id())))).toList())));
        Control add = new Control.Button("add:" + id, () -> "Add structure", () -> show(patterns.newStructure(id))).hint("A new one, for you to record");
        if (id.isEmpty() || group(id).boss().isPresent()) {
            controls.add(add);
        } else {
            card.side(new Control.Toggle("group:" + id, () -> group(id).on(), on -> patterns.setGroupOn(id, on)).hint("Look for this group"));
            controls.add(new Control.Row(add, new Control.Button("group:" + id, () -> "Edit group", () -> show(patterns.editGroup(id)))
                    .hint("Name, colour, area or delete")));
        }
        return card.more(true, controls.toArray(Control[]::new));
    }

    /** Its boss goes on with it, or the switch would do nothing. */
    private void setStructureOn(String groupId, String structureId, boolean on) {
        patterns.setStructureOn(structureId, on);
        group(groupId).boss().filter(boss -> on).ifPresent(boss -> {
            config.setOn(BossColors.builtIn(boss), true);
            save.run();
        });
    }

    // ---- Hunt ----

    private List<Block> huntPage() {
        return List.of(
                new Card("Goal", "How many you want in one lobby").show(
                        goal("Key Guardians", () -> config.goalGuardians, v -> config.goalGuardians = v),
                        goal("Corleones", () -> config.goalCorleones, v -> config.goalCorleones = v)),
                new Card("This lobby", "Found here so far").show(
                        new Control.Info("Key Guardian", () -> quick.progress(Boss.GUARDIAN)),
                        new Control.Info("Corleone", () -> quick.progress(Boss.CORLEONE)),
                        new Control.Info("Lobby", () -> hunt.lobbyId() == null ? "unknown" : hunt.lobbyId())),
                new Card("Lobbies you visited", "Last 24 hours. KG = Key Guardian, BC = Boss Corleone").show(
                        new Control.Items("Lobby list", "None yet", this::lobbies),
                        new Control.Button("Clear lobby history", hunt::clearHistory).danger().hint("The lobby you are in now stays")));
    }

    private Control goal(String name, IntSupplier value, IntConsumer set) {
        Consumer<Integer> saved = saving(set::accept);
        return new Control.Slider(name, 0.0, Config.MAX_GOAL, 1.0, v -> v == 0.0 ? "any" : String.valueOf((int) v), value::getAsInt,
                v -> saved.accept((int) v)).hint("Any = you don't care how many");
    }

    private List<Control.Item> lobbies() {
        return hunt.recent().stream().map(v -> new Control.Item(v.id(), v.id(), v.current() ? ui.accent : Ui.TEXT,
                "KG " + v.guardians() + "  BC " + v.corleones() + "  "
                        + (v.current() ? "here now" : LobbyHunt.ago(System.currentTimeMillis() - v.lastVisited())), null)).toList();
    }

    // ---- Share ----

    private List<Block> sharePage() {
        Share share = patterns.share();
        Control.Field name = new Control.Field(ui, "File name", DEFAULT_FILE, 40, null);
        name.hint("The date and time are added");
        return List.of(
                new Card("Give to a friend", this::shareText).show(
                        new Control.Row(new Control.Button("Copy code", () -> shared = share.copyCode(choice())).hint("Then paste it in Discord"),
                                new Control.Button("Save file", () -> {
                                    shared = share.saveFile(choice(), name.text().isBlank() ? DEFAULT_FILE : name.text());
                                    files = share.files();
                                }).hint("Saves it in " + share.folder())),
                        new Control.Message(() -> shared)),
                new Card("Get from a friend", "Copy their code first. You see what it holds before anything changes").show(
                        new Control.Button("Paste code", () -> preview(share.paste())).hint("Reads the code you copied"),
                        new Control.Message(() -> imported)),
                new Card("Shared files", () -> "In " + share.folder()).more(false,
                        new Control.Links("Files", "No files there yet", () -> files.stream().map(file ->
                                new Control.Link(file.id(), file.name(), file.details(), () -> preview(share.readFile(file.id())))).toList())
                                .hint("Shows what this file holds"),
                        new Control.Button("Look again", () -> files = share.files()).hint("After you put a file there")),
                new Card("What to share", "Everything unless you untick it").more(false,
                        new Control.Ticks("Share", this::shareTicks).hint("Ticked = your friend gets it"), name,
                        new Control.Button("Copy as text", () -> shared = share.copyText(choice())).hint("To read only, cannot be pasted back")));
    }

    private String shareText() {
        Share.Choice choice = choice();
        int count = choice.structures().size();
        return count + (count == 1 ? " structure" : " structures") + (choice.blocks() ? ", identified blocks" : "")
                + (choice.settings() ? ", search settings" : "");
    }

    private Share.Choice choice() {
        Share share = patterns.share();
        Set<String> chosen = new HashSet<>();
        share.items().stream().map(Share.Item::id).filter(id -> !notShared.contains(id)).forEach(chosen::add);
        return new Share.Choice(chosen, shareBlocks && share.blockCount() > 0, shareSettings);
    }

    private List<Control.Tick> shareTicks() {
        Share share = patterns.share();
        List<Control.Tick> ticks = new ArrayList<>(share.items().stream().map(item -> new Control.Tick("out:" + item.id(), item.name(),
                0xFF000000 | item.color(), item.note(), !notShared.contains(item.id()), on -> {
                    if (on) {
                        notShared.remove(item.id());
                    } else {
                        notShared.add(item.id());
                    }
                })).toList());
        ticks.add(new Control.Tick("out-blocks", "Identified blocks", Ui.TEXT, "" + share.blockCount(), shareBlocks, on -> shareBlocks = on));
        ticks.add(new Control.Tick("out-settings", "Search settings", Ui.TEXT, "", shareSettings, on -> shareSettings = on));
        return ticks;
    }

    private void preview(Share.Preview preview) {
        if (preview.error().isPresent()) {
            imported = new Outcome(false, preview.error().get());
            return;
        }
        imported = null;
        setTab(Tab.SHARE);
        open.put(tab, new ImportPage(patterns.share(), preview, outcome -> imported = outcome));
    }

    // ---- Settings ----

    private List<Block> settingsPage() {
        Consumer<Integer> saveDistance = saving(v -> config.showDistance = v);
        Consumer<Float> saveSize = saving(v -> config.labelSize = v);
        return List.of(
                new Card("Show waypoints", () -> "The same as pressing " + key(toggleKey))
                        .side(new Control.Toggle("Show waypoints", () -> config.enabled, saving(v -> config.enabled = v)).hint("Hides or shows every mark in the world")),
                new Card("Distance", "Farther away is hidden").more(false,
                        new Control.Slider("Bosses and own waypoints", Config.MIN_SHOW_DISTANCE, Config.MAX_SHOW_DISTANCE, 10.0, v -> (int) v + " blocks",
                                () -> config.showDistance, v -> saveDistance.accept((int) v)).hint("1000 covers the whole Crystal Hollows"),
                        new Control.Slider("Structures", PatternFeatures.MIN_SEARCH_DISTANCE, PatternFeatures.MAX_SEARCH_DISTANCE, 10.0, v -> (int) v + " blocks",
                                patterns::searchDistance, v -> patterns.setSearchDistance((int) v)).hint("Also how far it searches")),
                new Card("Colours", "Of the bosses and this menu").more(false,
                        bossColor(Config.BuiltIn.GUARDIAN, Boss.GUARDIAN), bossColor(Config.BuiltIn.CORLEONE, Boss.CORLEONE),
                        new Control.Choice("Menu", List.of("Green", "Blue", "Pink", "Orange", "Purple"),
                                Arrays.stream(Config.Accent.values()).mapToInt(a -> a.color).toArray(), () -> config.accent.ordinal(),
                                this.<Integer>saving(v -> config.accent = Config.Accent.values()[v])::accept).hint(NEXT_COLOR)),
                new Card("Waypoint look", "Beam, box, text size and numbers").more(false,
                        new Control.Toggle("Beam", () -> config.beam, saving(v -> config.beam = v)).hint("The tall line at bosses and own waypoints"),
                        new Control.Toggle("Box", () -> config.box, saving(v -> config.box = v)).hint("The cube at bosses and own waypoints"),
                        new Control.Slider("Text size", Config.MIN_LABEL_SIZE, Config.MAX_LABEL_SIZE, 0.1, v -> String.format(Locale.ROOT, "%.1fx", v),
                                () -> config.labelSize, v -> saveSize.accept((float) v)).hint("At bosses and own waypoints"),
                        new Control.Toggle("Numbers on blocks", patterns::showsNumbers, patterns::setShowsNumbers).hint("Shows the order on a found structure")),
                new Card("Goal counter", "Shows your goal while you play")
                        .side(new Control.Toggle("Goal counter", () -> config.hud, saving(v -> config.hud = v)).hint("Only shows once you set a goal"))
                        .more(false, new Control.Choice("Corner", List.of("Top left", "Top right"), null, () -> config.counterPosition.ordinal(),
                                this.<Integer>saving(v -> config.counterPosition = Config.Corner.values()[v])::accept).hint("Click to move it")),
                new Card("Goal alert", "Tells you when a lobby has all you want")
                        .side(new Control.Toggle("Goal alert", () -> config.goalAlert, saving(v -> config.goalAlert = v)).hint("A message on your screen"))
                        .more(false, new Control.Toggle("Play a sound", () -> config.alertSound, saving(v -> config.alertSound = v))
                                .hint("Only with the goal alert on")),
                new Card("Keys", "Change them in Options > Controls > Key Binds").more(false,
                        new Control.Info("Open this menu", () -> key(guiKey)), new Control.Info("Show or hide waypoints", () -> key(toggleKey))),
                new Card("Start over", "Puts these settings and the goal back").more(false,
                        new Control.Button("Reset settings", this::reset).danger().hint("Structures, waypoints and lobbies stay")),
                new Card("Advanced", "For tinkerers. You never need this to play")
                        .side(new Control.Toggle("Advanced", () -> advancedOpen, on -> advancedOpen = on).hint("Shows more settings below")));
    }

    private static int[] swatches() {
        return COLORS.stream().mapToInt(Config::parseColor).toArray();
    }

    private static int colorIndex(Config.Target target) {
        return target == null || target.color == null ? -1 : COLORS.indexOf(target.color.toUpperCase(Locale.ROOT));
    }

    private void setColor(Config.Target target, int index) {
        target.color = COLORS.get(index);
        store.recolor(target.label(), target.rgb());
        save.run();
    }

    private Control bossColor(Config.BuiltIn builtIn, Boss boss) {
        return new Control.Choice(builtIn.mob, COLOR_NAMES, swatches(), () -> colorIndex(config.target(builtIn)), index -> {
            if (config.target(builtIn) != null) {
                setColor(config.target(builtIn), index);
            }
            patterns.setBossColor(boss, Config.parseColor(COLORS.get(index)));
        }).hint(NEXT_COLOR);
    }

    private void reset() {
        config.reset();
        config.targets.forEach(target -> store.recolor(target.label(), target.rgb()));
        save.run();
        patterns.setSeesThroughWalls(config.throughWalls);
        fillAdvanced();
    }

    // ---- Settings, Advanced ----

    /** Again whenever the mobs change. Cards that are there already are kept as they are, folded or not. */
    private void fillAdvanced() {
        if (beforeMobs.isEmpty()) {
            fillBeforeMobs();
            fillAfterMobs();
        }
        mobCards.keySet().retainAll(config.targets);
        advanced.clear();
        advanced.addAll(beforeMobs);
        config.targets.forEach(target -> advanced.add(mobCards.computeIfAbsent(target, this::mobCard)));
        advanced.addAll(afterMobs);
    }

    private void fillBeforeMobs() {
        beforeMobs.add(new Card("Exact numbers", "Shows block ids and limits when you edit a structure")
                .side(new Control.Toggle("Exact numbers", () -> config.exactNumbers, saving(v -> config.exactNumbers = v))
                        .hint("Then press Edit on the Structures page")));
        beforeMobs.add(new Card("Structure groups", "For a boss or area of your own").more(false,
                new Control.Button("Edit Key Guardian group", () -> editBossGroup(Boss.GUARDIAN)).hint("Name, colour and area"),
                new Control.Button("Edit Corleone group", () -> editBossGroup(Boss.CORLEONE)).hint("Name, colour and area"),
                new Control.Button("New group", () -> showOnStructures(patterns.newGroup())).hint("It then shows on the Structures page"),
                new Control.Button("New structure without a group", () -> showOnStructures(patterns.newStructure(""))).hint("With its own label and colour")));
        beforeMobs.add(pickerCard());
        beforeMobs.add(libraryCard());
        beforeMobs.add(exactWaypointCard());
    }

    private void fillAfterMobs() {
        afterMobs.add(addMobCard());
        afterMobs.add(dumpCard());
    }

    private void editBossGroup(Boss boss) {
        showOnStructures(patterns.groups().stream().filter(group -> group.boss().filter(boss::equals).isPresent()).findFirst()
                .map(group -> patterns.editGroup(group.id())).orElseGet(patterns::newGroup));
    }

    private Card pickerCard() {
        PatternFeatures.BlockPicker picker = patterns.picker();
        return new Card("Block picker", "Makes a structure from blocks you middle-click").more(false,
                new Control.Button("Record a new structure", picker::recordNew).hint("Pick its blocks in order, then name it"),
                new Control.Toggle("Pick blocks by letter", picker::isOn, picker::setOn).hint("Blocks with one letter count as the same"),
                new Control.Row(new Control.Button("Next letter", () -> "Next is " + picker.role(), picker::nextRole).hint("The letter for the next block"),
                        new Control.Button("Letters", () -> picker.roles() + " letters", picker::nextRoleCount).hint("How many different letters")),
                new Control.Picks("Picked blocks", picker),
                new Control.Row(new Control.Button("Make it", () -> picker.createStructure().ifPresent(this::showOnStructures)).hint("Saves the picks as a structure, switched off"),
                        new Control.Button("Join letter", () -> "Join all " + picker.role(), picker::mergeRole).hint("One pick for all blocks of this letter"),
                        new Control.Button("Clear picks", picker::clear).danger().hint("Forgets the picked blocks")));
    }

    private Card libraryCard() {
        PatternFeatures.BlockLibrary library = patterns.library();
        return new Card("Block library", () -> library.entries().size() + " blocks identified so far").more(false,
                new Control.Row(new Control.Button("Sort", () -> "Sort: " + library.order(), library::nextOrder).hint("Click for another order"),
                        new Control.Button("Export", () -> exported = library.export()).hint("Saves the list to a file"),
                        new Control.Button("Clear library", library::clear).danger().hint("Forgets every block and match")),
                new Control.Message(() -> exported),
                new Control.Items("Library", "None yet. Record a structure to fill it", () -> library.entries().stream().map(entry ->
                        new Control.Item("b:" + entry.id(), entry.name(), Ui.TEXT, entry.details(), () -> library.delete(entry.id()))).toList())
                        .hint("Forgets this block"));
    }

    private Card exactWaypointCard() {
        Control.Field name = new Control.Field(ui, "Exact name", "Name", 40, null);
        name.hint("What to call this spot");
        Control.Field[] at = Stream.of("X", "Y", "Z").map(axis -> new Control.Field(ui, axis, axis, 16, null)).toArray(Control.Field[]::new);
        for (Control.Field axis : at) {
            axis.hint("The " + axis.name + " coordinate");
        }
        return new Card("Waypoint at coordinates", "Mark a spot that somebody told you").more(false,
                name, new Control.Row(at), Control.Message.error(() -> exactError),
                new Control.Row(new Control.Button("Use my position", () -> {
                    LocalPlayer player = Minecraft.getInstance().player;
                    if (player != null) {
                        at[0].box.setValue(Integer.toString(player.getBlockX()));
                        at[1].box.setValue(Integer.toString(player.getBlockY()));
                        at[2].box.setValue(Integer.toString(player.getBlockZ()));
                    }
                }).hint("Fills in where you stand now"), new Control.Button("Add waypoint", () -> {
                    exactError = FormCheck.waypoint(name.text(), at[0].text(), at[1].text(), at[2].text());
                    if (exactError == null) {
                        store.add(new Waypoint(name.text().strip(), FormCheck.number(at[0].text()), FormCheck.number(at[1].text()),
                                FormCheck.number(at[2].text()), HollowsWaypoints.MANUAL_COLOR, false));
                        name.box.setValue("");
                        for (Control.Field axis : at) {
                            axis.box.setValue("");
                        }
                    }
                }).hint("Shows on the Home page too")));
    }

    private Card mobCard(Config.Target target) {
        List<Control> controls = new ArrayList<>(List.of(new Control.Names(ui, "Names for " + target.label(), "Another name", () -> target.matches, typed -> {
            String error = FormCheck.match(config, typed);
            if (error == null) {
                target.matches.add(typed.strip());
                save.run();
            }
            return error;
        }, saving(target.matches::remove))));
        Card card = new Card("mob:" + target.label(), "Mob: " + target.label(), () -> "Looks for: " + String.join(", ", target.matches)).titleColor(target::rgb);
        if (target.builtIn == null) {
            card.side(new Control.Toggle("mob:" + target.label(), () -> target.enabled, saving(on -> target.enabled = on)).hint("Mark this mob"));
            controls.add(new Control.Choice("Colour of " + target.label(), COLOR_NAMES, swatches(), () -> colorIndex(target), v -> setColor(target, v))
                    .hint(NEXT_COLOR));
            controls.add(new Control.Button("Delete " + target.label(), () -> "Delete this mob", () -> {
                config.targets.remove(target);
                save.run();
                fillAdvanced();
            }).danger().hint("Spots already marked stay until cleared"));
        }
        return card.more(false, controls.toArray(Control[]::new));
    }

    private Card addMobCard() {
        Control.Field match = new Control.Field(ui, "Name to look for", "Name above its head", 40, null);
        match.hint("Part of the name is enough");
        Control.Field label = new Control.Field(ui, "Label", "Label", 40, null);
        label.hint("The text at the waypoint");
        return new Card("Mark another mob", "By the name above its head").more(false, match, label,
                new Control.Choice("New mob colour", COLOR_NAMES, swatches(), () -> newMobColor, v -> newMobColor = v).hint(NEXT_COLOR),
                Control.Message.error(() -> mobError),
                new Control.Button("Add mob", () -> {
                    mobError = FormCheck.target(config, match.text().strip(), label.text().strip());
                    if (mobError == null) {
                        config.targets.add(new Config.Target(null, match.text().strip(), label.text().strip(), COLORS.get(newMobColor)));
                        match.box.setValue("");
                        label.box.setValue("");
                        save.run();
                        fillAdvanced();
                    }
                }).hint("Marks it from now on"));
    }

    private Card dumpCard() {
        return new Card("Debug files", () -> "Writes what your game knows to " + DebugDump.FOLDER).more(false,
                Control.Message.note(debug::lastMessage),
                new Control.Row(new Control.Button("Everything", debug::all).hint("One file for each kind below"),
                        new Control.Button("Scoreboard", debug::scoreboard).hint("The sidebar and tab list")),
                new Control.Slider("Entity distance", 0, MAX_DUMP_ENTITIES, 8, v -> v == 0 ? "all" : (int) v + " blocks", () -> entityRadius,
                        v -> entityRadius = (int) v).hint("Which entities to write"),
                new Control.Row(new Control.Button("Entities", () -> debug.entities(entityRadius)).hint("The mobs and items around you"),
                        new Control.Button("Chunks", debug::chunks).hint("Which parts of the map are loaded")),
                new Control.Slider("Block distance", 1, DebugDump.MAX_BLOCK_RADIUS, 1, v -> (int) v + " blocks", () -> blockRadius,
                        v -> blockRadius = (int) v).hint("Bigger takes longer"),
                new Control.Button("Blocks", () -> debug.blocks(blockRadius)).hint("The blocks around you"),
                new Control.Toggle("Track entities", debug::isTracking, debug::setTracking).hint("Writes down every mob that comes and goes"));
    }
}
