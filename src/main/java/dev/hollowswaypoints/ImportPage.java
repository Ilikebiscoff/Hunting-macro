package dev.hollowswaypoints;

import dev.hollowswaypoints.feature.Outcome;
import dev.hollowswaypoints.feature.PatternFeatures.Share;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** What a friend's code holds. Nothing changes before the player presses one of the two buttons. */
final class ImportPage implements SubPage {
    private final Share share;
    private final Share.Preview preview;
    private final Consumer<Outcome> done;
    private final Set<String> chosen = new HashSet<>();
    private final List<Block> blocks = new ArrayList<>();
    private boolean blockIds;
    private boolean settings;
    private Outcome problem;
    private boolean over;

    /** @param done told what happened after an import that worked */
    ImportPage(Share share, Share.Preview preview, Consumer<Outcome> done) {
        this.share = share;
        this.preview = preview;
        this.done = done;
        preview.items().forEach(item -> chosen.add(item.id()));
        blockIds = preview.hasBlocks();
        blocks.add(new Card("import", "Choose what to add", preview::summary).show(
                new Control.Message(() -> problem),
                new Control.Ticks("Import", this::ticks).hint("Untick what you do not want"),
                new Control.Row(new Control.Button("Add to mine", () -> apply(false)).hint("Keeps yours. New ones start switched off"),
                        new Control.Button("Replace mine", () -> apply(true)).danger().hint("Saves yours to a file, then uses only these"))));
        if (!preview.notes().isEmpty()) {
            blocks.add(new Card("import:notes", "Good to know", () -> "").show(Control.Message.note(() -> String.join("\n", preview.notes()))));
        }
        blocks.add(new Card("import:details", "Details", () -> "What these structures look for")
                .more(false, Control.Message.note(() -> String.join("\n", preview.details()))));
    }

    private List<Control.Tick> ticks() {
        List<Control.Tick> ticks = new ArrayList<>(preview.items().stream().map(item -> new Control.Tick("in:" + item.id(), item.name(),
                0xFF000000 | item.color(), item.note(), chosen.contains(item.id()), on -> {
                    if (on) {
                        chosen.add(item.id());
                    } else {
                        chosen.remove(item.id());
                    }
                })).toList());
        if (preview.hasBlocks()) {
            ticks.add(new Control.Tick("in-blocks", "Identified blocks", Ui.TEXT, "", blockIds, on -> blockIds = on));
        }
        if (preview.hasSettings()) {
            ticks.add(new Control.Tick("in-settings", "Search settings", Ui.TEXT, "changes yours", settings, on -> settings = on));
        }
        return ticks;
    }

    private void apply(boolean replace) {
        Outcome outcome = share.apply(preview, new Share.Choice(Set.copyOf(chosen), blockIds, settings), replace);
        if (outcome.good()) {
            over = true;
            done.accept(outcome);
        } else {
            problem = outcome;
        }
    }

    @Override
    public String title() {
        return "From a friend";
    }

    @Override
    public List<Block> blocks() {
        return blocks;
    }

    @Override
    public boolean isChanged() {
        return false;
    }

    @Override
    public boolean isOver() {
        return over;
    }

    @Override
    public String action() {
        return null;
    }

    @Override
    public boolean act() {
        return false;
    }
}
