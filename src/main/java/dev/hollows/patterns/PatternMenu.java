package dev.hollows.patterns;

import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.Marker;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.StarterPatterns;
import dev.hollows.patterns.core.Succession;
import dev.hollows.patterns.core.TargetDef;
import dev.hollowswaypoints.feature.Form;
import dev.hollowswaypoints.feature.Outcome;
import dev.hollowswaypoints.feature.PatternFeatures;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Gives the menu what it shows of the structure search, and carries out what the player clicks there. */
final class PatternMenu implements PatternFeatures {
    private static final String OTHERS = "";

    private final PatternController controller;
    private final BlockSelect select;
    private final ShareMenu share;
    private final BlockLibrary library = new LibraryMenu();
    private final BlockPicker picker = new PickerMenu();
    private Form newForm;

    PatternMenu(PatternController controller, BlockSelect select, Sharing sharing) {
        this.controller = controller;
        this.select = select;
        this.share = new ShareMenu(sharing);
    }

    // ---- Home ----

    private static Optional<Boss> boss(TargetDef target) {
        return switch (target.name().toLowerCase(Locale.ROOT)) {
            case "key guardian" -> Optional.of(Boss.GUARDIAN);
            case "corleone", "boss corleone" -> Optional.of(Boss.CORLEONE);
            default -> Optional.empty();
        };
    }

    private List<TargetDef> targetsOf(Boss boss) {
        return controller.targets().stream().filter(target -> boss(target).filter(boss::equals).isPresent()).toList();
    }

    @Override
    public boolean isBossOn(Boss boss) {
        return targetsOf(boss).stream().anyMatch(TargetDef::enabled);
    }

    @Override
    public void setBossOn(Boss boss, boolean on) {
        targetsOf(boss).stream().filter(target -> target.enabled() != on).forEach(target -> controller.saveTarget(target, target.withEnabled(on)));
        if (on) {
            setSearchOn(true);
        }
    }

    @Override
    public void setBossColor(Boss boss, int color) {
        targetsOf(boss).stream().filter(target -> target.color() != (color & 0xFFFFFF))
                .forEach(target -> controller.saveTarget(target, new TargetDef(target.name(), color & 0xFFFFFF, target.enabled(), target.area())));
    }

    @Override
    public Optional<Integer> chosenBossColor(Boss boss) {
        return targetsOf(boss).stream().map(TargetDef::color)
                .filter(color -> StarterPatterns.targets().stream().noneMatch(shipped -> boss(shipped).filter(boss::equals).isPresent() && shipped.color() == color))
                .findFirst();
    }

    @Override
    public void useShippedStructures(Boss boss) {
        setBossOn(boss, true);
        List<PatternDef> own = controller.patterns().stream().filter(pattern -> targetsOf(boss).stream().anyMatch(target -> target.owns(pattern)))
                .filter(PatternDef::isComplete).toList();
        if (own.stream().noneMatch(PatternDef::enabled)) {
            List<PatternDef> shipped = own.stream().filter(pattern -> !pattern.column().note().isEmpty()).toList();
            // Somebody who has recorded over the shipped ones means those.
            (shipped.isEmpty() ? own : shipped).forEach(controller::toggle);
        }
    }

    @Override
    public boolean seesThroughWalls() {
        return controller.settings().throughWalls();
    }

    @Override
    public void setSeesThroughWalls(boolean on) {
        if (on != seesThroughWalls()) {
            controller.setSettings(controller.settings().withThroughWalls(on));
        }
    }

    @Override
    public String status() {
        return controller.status();
    }

    private static String id(Marker marker) {
        return marker.pattern() + "@" + marker.box().center();
    }

    @Override
    public List<Find> finds() {
        if (!controller.settings().enabled()) {
            return List.of();
        }
        return controller.markers().stream().map(marker -> new Find(id(marker), marker.label(),
                marker.color(), marker.box().centerX(), marker.box().centerY(), marker.box().centerZ())).toList();
    }

    @Override
    public void deleteFind(String id) {
        controller.markers().stream().filter(marker -> id(marker).equals(id)).findFirst().ifPresent(controller::removeMarker);
    }

    @Override
    public void deleteAllFinds() {
        controller.clearMarkers();
    }

    // ---- Structures ----

    @Override
    public List<Group> groups() {
        List<Group> groups = new ArrayList<>();
        for (TargetDef target : controller.targets()) {
            groups.add(new Group(target.name(), target.name(), target.color(), target.enabled(), boss(target),
                    structures(controller.patterns().stream().filter(target::owns).toList())));
        }
        groups.add(new Group(OTHERS, "Other structures", 0xFFFFFF, true, Optional.empty(),
                structures(controller.patterns().stream().filter(pattern -> pattern.target().isEmpty()).toList())));
        return groups;
    }

    private static List<Structure> structures(List<PatternDef> patterns) {
        return patterns.stream().map(pattern -> new Structure(pattern.fullName(), pattern.name(), pattern.enabled(), pattern.isComplete(),
                pattern.column().note().isEmpty() ? "" : "not tested in game")).toList();
    }

    private Optional<TargetDef> target(String id) {
        return controller.targets().stream().filter(target -> target.name().equals(id)).findFirst();
    }

    private Optional<PatternDef> pattern(String id) {
        return controller.patterns().stream().filter(pattern -> pattern.fullName().equals(id)).findFirst();
    }

    @Override
    public void setGroupOn(String groupId, boolean on) {
        target(groupId).ifPresent(target -> controller.saveTarget(target, target.withEnabled(on)));
    }

    @Override
    public void setStructureOn(String structureId, boolean on) {
        pattern(structureId).filter(pattern -> pattern.enabled() != on).ifPresent(pattern -> {
            controller.toggle(pattern);
            if (on) {
                target(pattern.target()).filter(target -> !target.enabled()).ifPresent(target -> controller.saveTarget(target, target.withEnabled(true)));
                setSearchOn(true);
            }
        });
    }

    @Override
    public void recordBlocks(String structureId) {
        pattern(structureId).ifPresent(pattern -> {
            StructureForm form = StructureForm.edit(controller, select, pattern);
            newForm = form;
            form.record();
        });
    }

    @Override
    public Form editStructure(String structureId) {
        return StructureForm.edit(controller, select, pattern(structureId).orElseThrow());
    }

    @Override
    public Form newStructure(String groupId) {
        return StructureForm.create(controller, select, target(groupId).orElse(null));
    }

    @Override
    public Form editGroup(String groupId) {
        TargetDef target = target(groupId).orElseThrow();
        return new TargetForm(controller, target, boss(target).isEmpty());
    }

    @Override
    public Form newGroup() {
        return new TargetForm(controller, null, true);
    }

    @Override
    public boolean isSearchOn() {
        return controller.settings().enabled();
    }

    @Override
    public void setSearchOn(boolean on) {
        if (on != isSearchOn()) {
            controller.setSettings(controller.settings().withEnabled(on));
        }
    }

    @Override
    public void searchNow() {
        controller.testAll();
    }

    @Override
    public boolean isSearching() {
        return controller.isTesting();
    }

    @Override
    public List<String> searchReport() {
        return controller.report();
    }

    // ---- Settings ----

    @Override
    public int searchDistance() {
        return controller.settings().distance();
    }

    @Override
    public void setSearchDistance(int blocks) {
        controller.setSettings(controller.settings().withDistance(blocks));
    }

    @Override
    public boolean showsNumbers() {
        return controller.settings().showOrder();
    }

    @Override
    public void setShowsNumbers(boolean on) {
        controller.setSettings(controller.settings().withShowOrder(on));
    }

    @Override
    public Share share() {
        return share;
    }

    @Override
    public BlockLibrary library() {
        return library;
    }

    @Override
    public BlockPicker picker() {
        return picker;
    }

    @Override
    public Optional<Form> takeNewForm() {
        Optional<Form> form = Optional.ofNullable(newForm);
        newForm = null;
        // Unchanged means that the player cancelled the recording.
        return form.filter(Form::isChanged);
    }

    private final class LibraryMenu implements BlockLibrary {
        private dev.hollows.patterns.core.BlockLibrary.Order order = dev.hollows.patterns.core.BlockLibrary.Order.COUNT;

        @Override
        public List<Entry> entries() {
            return controller.library().entries(order).stream().map(entry -> new Entry(entry.block(), BlockIds.shorten(entry.block()),
                    "x" + entry.count() + (entry.areas().isEmpty() ? "" : " " + String.join(", ", entry.areas())))).toList();
        }

        @Override
        public String order() {
            return order.label();
        }

        @Override
        public void nextOrder() {
            order = order.next();
        }

        @Override
        public void delete(String entryId) {
            controller.library().delete(entryId);
        }

        @Override
        public void clear() {
            controller.library().clear();
        }

        @Override
        public Outcome export() {
            String text = controller.exportLibrary();
            return new Outcome(text.startsWith("Saved"), text);
        }
    }

    private final class PickerMenu implements BlockPicker {
        @Override
        public boolean isOn() {
            return select.isOn();
        }

        @Override
        public void setOn(boolean on) {
            select.setOn(on);
        }

        @Override
        public String role() {
            return Succession.roleName(select.role());
        }

        @Override
        public void nextRole() {
            select.nextRole();
        }

        @Override
        public int roles() {
            return controller.settings().roles();
        }

        @Override
        public void nextRoleCount() {
            controller.setSettings(controller.settings().withRoles(roles() == Succession.MAX_ROLES ? Succession.MIN_ROLES : roles() + 1));
        }

        @Override
        public List<Pick> picks() {
            return select.succession().picks().stream().map(pick -> new Pick(
                    String.join(" or ", pick.blocks().stream().map(BlockIds::shorten).toList()), Succession.roleName(pick.role()),
                    Succession.roleColor(pick.role()))).toList();
        }

        @Override
        public void nextRoleOf(int pick) {
            select.succession().setRole(pick, (select.succession().picks().get(pick).role() + 1) % roles());
        }

        @Override
        public void moveUp(int pick) {
            select.succession().moveUp(pick);
        }

        @Override
        public void mergeUp(int pick) {
            select.succession().mergeUp(pick);
        }

        @Override
        public void remove(int pick) {
            select.succession().remove(pick);
        }

        @Override
        public void mergeRole() {
            select.succession().mergeRole(select.role());
        }

        @Override
        public void clear() {
            select.succession().clear();
        }

        @Override
        public Optional<Form> createStructure() {
            return select.createPattern().map(pattern -> StructureForm.edit(controller, select, pattern));
        }

        @Override
        public void recordNew() {
            select.recording().start("new structure", steps -> newForm = StructureForm.recorded(controller, select, steps));
        }
    }
}
