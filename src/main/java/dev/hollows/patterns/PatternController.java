package dev.hollows.patterns;

import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.BlockLibrary;
import dev.hollows.patterns.core.ColumnScan;
import dev.hollows.patterns.core.Marker;
import dev.hollows.patterns.core.MarkerBook;
import dev.hollows.patterns.core.Match;
import dev.hollows.patterns.core.OrderChain;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.PatternJson;
import dev.hollows.patterns.core.PatternScan;
import dev.hollows.patterns.core.SafeFile;
import dev.hollows.patterns.core.SectionCells;
import dev.hollows.patterns.core.Settings;
import dev.hollows.patterns.core.ShareBundle;
import dev.hollows.patterns.core.ShareMerge;
import dev.hollows.patterns.core.StarterPatterns;
import dev.hollows.patterns.core.TargetDef;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owns the patterns, waypoints, block library and scanner. Everything here runs on the client thread, except the search itself. */
public final class PatternController {
    private static final Logger LOGGER = LoggerFactory.getLogger(HollowsPatternsClient.ID);
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final int COPIES_PER_TICK = 24;
    private static final long NANOS_PER_TICK = 2_000_000;
    private static final int TEST_COPIES_PER_TICK = 128;
    private static final long TEST_NANOS_PER_TICK = 8_000_000;
    private static final int SIDEBAR_TICKS = 10;
    private static final int SAVE_TICKS = 40;
    private static final int SEARCH_TICKS = 40;
    /** While chunks keep streaming in, search what is there now and then instead of waiting for the end. */
    private static final int BUSY_SEARCH_TICKS = 200;
    private static final int RESCAN_CHUNKS = 3;
    /** After a server switch the old sidebar lingers for a moment and would name the wrong lobby. */
    private static final int LOBBY_DELAY_TICKS = 60;

    /** How long the numbers stay that a test from the editor shows. */
    private static final int TEST_ORDER_TICKS = 60 * 20;

    /** A "Test now" run. */
    private static final class TestRun {
        final List<PatternDef> patterns;
        final SectionIndex index;
        final List<String> report;
        final boolean addsWaypoints;
        boolean searching;

        TestRun(List<PatternDef> patterns, List<String> report, boolean addsWaypoints) {
            this.patterns = patterns;
            this.index = new SectionIndex(patterns);
            this.report = report;
            this.addsWaypoints = addsWaypoints;
        }
    }

    private final Path directory;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "hollows-patterns search");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final MarkerBook book = new MarkerBook(System::currentTimeMillis);
    private final BlockLibrary library = new BlockLibrary(System::currentTimeMillis);
    private Settings settings = Settings.DEFAULT;
    private List<TargetDef> targets = StarterPatterns.targets();
    /** Structures of a target carry its look and area; see {@link TargetDef#dress}. */
    private List<PatternDef> patterns = StarterPatterns.all();
    /** The patterns to search and draw: complete, and switched on together with their target. */
    private List<PatternDef> active = List.of();

    private Sidebar sidebar = Sidebar.EMPTY;
    private SectionIndex live = new SectionIndex(List.of());
    private List<PatternDef> openPatterns = List.of();
    private boolean searchNeeded;
    private boolean searching;
    private int ticksSinceSearch;
    private int ticks;
    private int levelTicks;
    private TestRun test;
    private List<String> report = List.of();
    private List<OrderChain> testOrders = List.of();
    private int testOrdersEnd;
    /** What to number in the world, chosen once per tick. */
    private List<OrderChain> orders = List.of();
    /** Changes when the player leaves the world; a search started before that is cancelled. */
    private volatile int session;

    public PatternController(Path directory) {
        this.directory = directory;
    }

    // ---- files ----

    void load() {
        Optional<String> text = read("patterns.json");
        if (text.isPresent()) {
            PatternJson.Loaded loaded = PatternJson.read(text.get());
            settings = loaded.settings();
            targets = loaded.targets();
            patterns = loaded.patterns();
            keepIfBad("patterns.json", loaded.problems());
            if (!loaded.hasTargets()) {
                migrate(text.get());
            }
        } else {
            savePatterns();
        }
        read("waypoints.json").ifPresent(json -> keepIfBad("waypoints.json", book.load(json) ? List.of() : List.of("not readable")));
        read("identified-blocks.json").ifPresent(json -> keepIfBad("identified-blocks.json", library.load(json)));
        rebuildIndex();
    }

    /** The file is from before there were targets: adds them, and keeps everything of the player's. */
    private void migrate(String original) {
        write("patterns-before-targets.json", original);
        List<PatternDef> migrated = StarterPatterns.migrate(patterns);
        targets = TargetDef.complete(StarterPatterns.targets(), migrated);
        patterns = migrated;
        savePatterns();
    }

    private Optional<String> read(String name) {
        try {
            return SafeFile.read(directory.resolve(name));
        } catch (IOException e) {
            LOGGER.warn("Could not read {}", name, e);
            return Optional.empty();
        }
    }

    /** The next save would drop whatever could not be read, so the original is copied to a .bad file first. */
    private void keepIfBad(String name, List<String> problems) {
        if (problems.isEmpty()) {
            return;
        }
        problems.forEach(problem -> LOGGER.warn("{}: {}", name, problem));
        try {
            LOGGER.warn("Kept a copy of the original as {}", SafeFile.backUp(directory.resolve(name)));
        } catch (IOException e) {
            LOGGER.warn("Could not back up {}", name, e);
        }
    }

    private boolean write(String name, String text) {
        try {
            SafeFile.write(directory.resolve(name), text);
            return true;
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", name, e);
            return false;
        }
    }

    private boolean savePatterns() {
        return write("patterns.json", PatternJson.write(settings, targets, patterns));
    }

    void saveChanges() {
        book.takeUnsaved().ifPresent(json -> write("waypoints.json", json));
        library.takeUnsaved().ifPresent(json -> write("identified-blocks.json", json));
    }

    /** Writes the block library as text and says where, or that it failed. */
    String exportLibrary() {
        String name = "identified-blocks-" + LocalDateTime.now().format(FILE_TIME) + ".txt";
        return write(name, library.export()) ? "Saved " + directory.resolve(name) : "Export failed, see latest.log";
    }

    // ---- what the screens and commands use ----

    public Settings settings() {
        return settings;
    }

    void setSettings(Settings changed) {
        boolean farther = changed.distance() > settings.distance();
        settings = changed;
        savePatterns();
        if (farther) {
            enqueueLoaded(live, 0);
        }
    }

    public List<PatternDef> patterns() {
        return patterns;
    }

    public List<TargetDef> targets() {
        return targets;
    }

    /** Switched on, and so is its target if it has one. */
    boolean isOn(PatternDef pattern) {
        return pattern.enabled() && TargetDef.of(pattern, targets).map(TargetDef::enabled).orElse(true);
    }

    /** @param before null to add a target. Its structures follow a new name, colour or area. */
    void saveTarget(TargetDef before, TargetDef after) {
        List<TargetDef> changed = new ArrayList<>(targets);
        if (before == null) {
            changed.add(after);
        } else {
            changed.set(targets.indexOf(before), after);
        }
        targets = List.copyOf(changed);
        setPatterns(patterns.stream().map(pattern -> {
            if (before == null || !before.owns(pattern)) {
                return pattern;
            }
            PatternDef moved = pattern.withTarget(after.name(), after.color(), after.area());
            book.restyle(pattern.fullName(), moved);
            return moved;
        }).toList());
    }

    /** With all its structures and their waypoints. */
    void deleteTarget(TargetDef target) {
        targets = targets.stream().filter(other -> !other.equals(target)).toList();
        patterns.stream().filter(target::owns).forEach(pattern -> book.dropPattern(pattern.fullName()));
        setPatterns(patterns.stream().filter(pattern -> !target.owns(pattern)).toList());
    }

    /** Adds a copy, switched off, right after the original. */
    void duplicate(PatternDef pattern) {
        List<PatternDef> changed = new ArrayList<>(patterns);
        changed.addAll(patterns.indexOf(pattern) + 1, ShareMerge.renamed(List.of(pattern), patterns));
        setPatterns(changed);
    }

    /** By full name; for a structure, its own name will do if no other has it. */
    Optional<PatternDef> find(String name) {
        List<PatternDef> named = patterns.stream().filter(pattern -> pattern.name().equalsIgnoreCase(name.strip())).toList();
        return patterns.stream().filter(pattern -> pattern.fullName().equalsIgnoreCase(name.strip())).findFirst()
                .or(() -> named.size() == 1 ? Optional.of(named.getFirst()) : Optional.empty());
    }

    void toggle(PatternDef pattern) {
        List<PatternDef> changed = new ArrayList<>(patterns);
        changed.set(patterns.indexOf(pattern), pattern.withEnabled(!pattern.enabled()));
        setPatterns(changed);
    }

    void add(PatternDef pattern) {
        List<PatternDef> changed = new ArrayList<>(patterns);
        changed.add(pattern);
        setPatterns(changed);
    }

    void replace(PatternDef before, PatternDef after) {
        PatternDef dressed = TargetDef.dress(after, targets);
        if (before.sameRules(dressed)) {
            book.restyle(before.fullName(), dressed);
        } else {
            book.dropPattern(before.fullName());
        }
        List<PatternDef> changed = new ArrayList<>(patterns);
        changed.set(patterns.indexOf(before), after);
        setPatterns(changed);
    }

    void delete(PatternDef pattern) {
        book.dropPattern(pattern.fullName());
        setPatterns(patterns.stream().filter(other -> !other.equals(pattern)).toList());
    }

    private boolean setPatterns(List<PatternDef> changed) {
        targets = TargetDef.complete(targets, changed);
        patterns = changed.stream().map(pattern -> TargetDef.dress(pattern, targets)).toList();
        testOrders = List.of();
        boolean saved = savePatterns();
        rebuildIndex();
        return saved;
    }

    /**
     * Takes over what the player chose in the import preview. Parts that the bundle does not have stay as they are.
     * Imported patterns are always switched off, and the scanner's master switch is never touched.
     *
     * @param replace false: add to the player's own, true: throw the player's own away first
     * @return what was done, in one line
     */
    String importShared(ShareBundle chosen, boolean replace) {
        List<String> done = new ArrayList<>();
        boolean saved = true;
        if (!chosen.patterns().isEmpty()) {
            List<PatternDef> own = replace ? List.of() : patterns;
            List<PatternDef> added = ShareMerge.renamed(chosen.patterns(), own);
            if (replace) {
                patterns.forEach(pattern -> book.dropPattern(pattern.fullName()));
                targets = List.of();
            }
            // Structures of a target that the player has too join it and take its settings.
            targets = Stream.concat(targets.stream(), chosen.targets().stream()
                    .filter(target -> targets.stream().noneMatch(mine -> mine.name().equalsIgnoreCase(target.name())))).toList();
            List<PatternDef> changed = new ArrayList<>(own);
            changed.addAll(added);
            saved = setPatterns(changed);
            long renamed = IntStream.range(0, added.size())
                    .filter(i -> !added.get(i).name().equals(chosen.patterns().get(i).name())).count();
            done.add(added.size() + (added.size() == 1 ? " pattern" : " patterns") + ", switched off" + (renamed == 0 ? "" : ", " + renamed + " renamed"));
        }
        if (!chosen.blocks().isEmpty()) {
            done.add(library.addShared(chosen.blocks(), replace) + " new identified blocks");
            saveChanges();
        }
        if (chosen.settings().isPresent()) {
            setSettings(chosen.settings().get().withEnabled(settings.enabled()));
            done.add("settings");
        }
        return (saved ? "Imported " : "Could not save, see latest.log. Imported until you quit: ") + String.join("; ", done);
    }

    /** Waypoints of patterns that are switched on. Those of the others are kept, but hidden. */
    public List<Marker> markers() {
        return book.of(active.stream().map(PatternDef::fullName).collect(Collectors.toSet()));
    }

    /** The blocks to number in the world, near the player. */
    List<OrderChain> orders() {
        return orders;
    }

    private void chooseOrders(Minecraft client) {
        if (!settings.enabled() || !settings.showOrder()) {
            orders = List.of();
            return;
        }
        Set<String> names = active.stream().filter(PatternDef::showOrder).map(PatternDef::fullName).collect(Collectors.toSet());
        List<OrderChain> all = new ArrayList<>(ticks < testOrdersEnd ? testOrders : List.of());
        markers().stream().filter(marker -> !marker.order().isEmpty() && names.contains(marker.pattern()))
                .forEach(marker -> all.add(new OrderChain(marker.color(), marker.order())));
        orders = OrderChain.nearest(all, client.player.getX(), client.player.getEyeY(), client.player.getZ(), settings.orderDistance(), settings.maxOrderBlocks());
    }

    void removeMarker(Marker marker) {
        book.remove(marker);
    }

    int clearMarkers() {
        testOrders = List.of();
        int shown = markers().size();
        book.clear();
        return shown;
    }

    public BlockLibrary library() {
        return library;
    }

    /** Adds blocks to the library, noting the current area. */
    void identify(List<String> blocks, BlockLibrary.Source source, String pattern) {
        library.identify(blocks, source, pattern, sidebar.area());
    }

    /** What the search is doing, for the player; empty if nothing is switched on. */
    String status() {
        if (active.isEmpty()) {
            return "";
        }
        if (!settings.enabled()) {
            return "Structure search is off";
        }
        String place = sidebar.area().isEmpty() ? "" : " " + sidebar.area();
        if (levelTicks > 0 && active.stream().noneMatch(pattern -> pattern.isAreaOpen(sidebar.gateLines()))) {
            return place.isEmpty() ? "Structures: waiting for the Crystal Hollows" : "Structures: nothing to look for in" + place;
        }
        int found = markers().size();
        return "Scanning" + place + ", " + (found == 0 ? "no" : found) + (found == 1 ? " structure" : " structures") + " found";
    }

    /** The result of the last test, or what it is doing. */
    public List<String> report() {
        return report;
    }

    public boolean isTesting() {
        return test != null;
    }

    // ---- scanning ----

    private void rebuildIndex() {
        active = patterns.stream().filter(pattern -> isOn(pattern) && pattern.isComplete()).toList();
        SectionIndex fresh = new SectionIndex(active);
        if (!fresh.covers(live)) {
            live = fresh;
            enqueueLoaded(live, 0);
        }
        searchNeeded = true;
    }

    private void enqueueLoaded(SectionIndex index, int nearChunks) {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null && client.player != null) {
            int view = client.options.getEffectiveRenderDistance() + 3;
            index.enqueueLoaded(client.level, client.player, settings.distance(), view, nearChunks);
        }
    }

    void chunkLoaded(ChunkPos pos) {
        live.enqueue(pos);
    }

    void chunkUnloaded(ChunkPos pos) {
        live.unload(pos);
    }

    void leaveWorld() {
        session++;
        saveChanges();
        book.leave();
        sidebar = Sidebar.EMPTY;
        openPatterns = List.of();
        levelTicks = 0;
        searching = false;
        test = null;
        testOrders = List.of();
        orders = List.of();
        live = new SectionIndex(active);
        searchNeeded = false;
    }

    void stop() {
        leaveWorld();
        worker.shutdownNow();
    }

    void tick(Minecraft client) {
        if (client.level == null || client.player == null) {
            // Not a disconnect event: work queued from there can be dropped while the client shuts the connection down.
            if (levelTicks > 0) {
                leaveWorld();
            }
            return;
        }
        ticks++;
        levelTicks++;
        ticksSinceSearch++;
        if (ticks % SIDEBAR_TICKS == 0) {
            sidebar = Sidebar.read(client);
            if (levelTicks > LOBBY_DELAY_TICKS) {
                sidebar.lobby().ifPresent(this::enterLobby);
            }
        }
        if (ticks % SAVE_TICKS == 0) {
            saveChanges();
        }
        if (settings.enabled()) {
            tickLive(client);
        }
        if (test != null) {
            tickTest(client);
        }
        chooseOrders(client);
    }

    private void enterLobby(String id) {
        if (!id.equals(book.lobbyId())) {
            book.enter(id);
            searchNeeded = true;
        }
    }

    private void tickLive(Minecraft client) {
        List<PatternDef> open = active.stream().filter(pattern -> pattern.isAreaOpen(sidebar.gateLines())).toList();
        searchNeeded |= !open.equals(openPatterns);
        openPatterns = open;
        if (open.isEmpty()) {
            return;
        }
        if (levelTicks % (settings.rescanSeconds() * 20) == 0) {
            enqueueLoaded(live, RESCAN_CHUNKS);
        }
        live.step(client.level, client.player, settings.distance(), COPIES_PER_TICK, NANOS_PER_TICK);
        searchNeeded |= live.takeChanged();
        if (searchNeeded && !searching && ticksSinceSearch >= (live.isIdle() ? SEARCH_TICKS : BUSY_SEARCH_TICKS)) {
            searchNeeded = false;
            searching = true;
            ticksSinceSearch = 0;
            search(open, live, results -> {
                searching = false;
                // A pattern that was edited or switched off meanwhile no longer equals the one searched for.
                results.stream().filter(result -> active.contains(result.pattern())).forEach(result -> addMatches(client, result));
            });
        }
    }

    /** Runs on the worker; {@code done} runs on the client thread, unless the player has left by then. */
    private void search(List<PatternDef> wanted, SectionIndex index, Consumer<List<PatternScan.Result>> done) {
        List<SectionCells> snapshot = index.snapshot();
        Map<PatternDef, List<ColumnScan.Found>> columns = wanted.stream().filter(PatternDef::isColumn)
                .collect(Collectors.toMap(Function.identity(), index::columns, (a, b) -> a));
        int started = session;
        worker.execute(() -> {
            List<PatternScan.Result> results = new ArrayList<>();
            try {
                for (PatternDef pattern : wanted) {
                    results.add(pattern.isColumn() ? ColumnScan.result(pattern, columns.get(pattern))
                            : PatternScan.run(pattern, snapshot, () -> session != started));
                }
            } catch (RuntimeException | OutOfMemoryError e) {
                LOGGER.error("Pattern search failed", e);
            }
            Minecraft.getInstance().execute(() -> {
                if (session == started) {
                    done.accept(results);
                }
            });
        });
    }

    /** @return how many matches are in range */
    private int addMatches(Minecraft client, PatternScan.Result result) {
        int inRange = 0;
        for (Match match : result.matches()) {
            if (match.box().centerDistance(client.player.getX(), client.player.getY(), client.player.getZ()) > settings.distance()) {
                continue;
            }
            inRange++;
            switch (book.offer(match, settings.maxPerPattern())) {
                case ADDED -> {
                    library.confirm(match, sidebar.area(), book.lobbyId());
                    announce(match);
                }
                case GROWN -> library.confirm(match, sidebar.area(), book.lobbyId());
                case KNOWN, REMOVED_BY_PLAYER, FULL -> {
                }
            }
        }
        return inRange;
    }

    private void announce(Match match) {
        PatternDef pattern = match.pattern();
        String place = " at " + match.box().center() + " (" + match.blocks() + " blocks";
        if (pattern.target().isEmpty()) {
            LocalChat.info("Found " + pattern.label() + place + ", pattern: " + pattern.name() + ")");
        } else if (markers().stream().anyMatch(marker -> marker.pattern().equals(pattern.fullName()) && marker.box().equals(match.box()))) {
            // Otherwise another structure of the target already has a waypoint there.
            LocalChat.info("Possible spawn structure: " + pattern.label() + place + "); not a confirmed boss");
        }
    }

    // ---- test now ----

    /** Reads all loaded chunks once and marks what the enabled patterns match. Deleted waypoints may come back. */
    void testAll() {
        List<String> lines = new ArrayList<>();
        List<PatternDef> wanted = new ArrayList<>();
        for (PatternDef pattern : active) {
            if (pattern.isAreaOpen(sidebar.gateLines())) {
                wanted.add(pattern);
            } else {
                lines.add(pattern.fullName() + ": not searched, the area is \"" + sidebar.area() + "\" and must contain \"" + pattern.area() + "\"");
            }
        }
        if (!settings.enabled()) {
            finishTest(List.of("The structure search is switched off"));
        } else if (wanted.isEmpty()) {
            finishTest(lines.isEmpty() ? List.of(patterns.stream().anyMatch(this::isOn)
                    ? "Every structure that is switched on is still empty. Record its blocks first" : "No structure is switched on") : lines);
        } else {
            book.forgetRemoved();
            startTest(new TestRun(wanted, lines, true));
        }
    }

    /** Tries out a pattern from the editor. Ignores its area and toggle, and adds no waypoints. */
    void testDraft(PatternDef pattern) {
        startTest(new TestRun(List.of(TargetDef.dress(pattern, targets)), new ArrayList<>(), false));
    }

    private void startTest(TestRun run) {
        if (Minecraft.getInstance().player == null) {
            return;
        }
        test = run;
        report = List.of("Testing...");
        enqueueLoaded(run.index, 0);
    }

    private void tickTest(Minecraft client) {
        TestRun run = test;
        if (run.searching) {
            return;
        }
        ClientLevel level = client.level;
        run.index.step(level, client.player, settings.distance(), TEST_COPIES_PER_TICK, TEST_NANOS_PER_TICK);
        if (!run.index.isIdle()) {
            return;
        }
        run.searching = true;
        search(run.patterns, run.index, results -> {
            if (test != run) {
                return;
            }
            testOrders = run.addsWaypoints ? List.of() : results.stream().filter(result -> result.pattern().showOrder())
                    .flatMap(result -> result.matches().stream().filter(match -> !match.order().isEmpty())
                            .map(match -> new OrderChain(result.pattern().color(), match.order()))).toList();
            testOrdersEnd = ticks + TEST_ORDER_TICKS;
            for (PatternScan.Result result : results) {
                int inRange = run.addsWaypoints && active.contains(result.pattern()) ? addMatches(client, result) : result.matches().size();
                run.report.addAll(describe(result, inRange));
            }
            run.report.add("Read " + run.index.scannedChunks() + " loaded chunks");
            finishTest(run.report);
        });
    }

    private void finishTest(List<String> lines) {
        test = null;
        report = List.copyOf(lines);
        report.forEach(LocalChat::info);
    }

    private static List<String> describe(PatternScan.Result result, int inRange) {
        PatternDef pattern = result.pattern();
        List<String> found = new ArrayList<>();
        for (int g = 0; g < pattern.groups().size(); g++) {
            found.add(pattern.groups().get(g).describe() + " x" + result.found()[g]);
        }
        List<String> lines = new ArrayList<>();
        lines.add(pattern.fullName() + ": " + inRange + (inRange == 1 ? " match" : " matches") + ", " + (pattern.isColumn()
                ? result.clusters() + " x " + pattern.column().steps().get(pattern.column().anchor()).text() + " compared" : result.clusters()
                + (result.clusters() == 1 ? " cluster" : " clusters") + "; blocks: " + String.join(", ", found)));
        if (result.matches().isEmpty()) {
            result.nearMisses().forEach(miss -> lines.add("  Not a match: " + miss));
        } else {
            result.matches().stream().limit(3).forEach(match -> lines.add("  " + match.blocks() + " blocks at " + match.box().center() + ": "
                    + BlockIds.join(match.histogram().keySet())));
        }
        return lines;
    }
}
