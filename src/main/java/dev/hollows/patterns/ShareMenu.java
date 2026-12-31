package dev.hollows.patterns;

import dev.hollows.patterns.core.BlockIds;
import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.ShareBundle;
import dev.hollows.patterns.core.ShareCodec;
import dev.hollows.patterns.core.ShareMerge;
import dev.hollows.patterns.core.ShareText;
import dev.hollows.patterns.core.SharedBlock;
import dev.hollowswaypoints.feature.Outcome;
import dev.hollowswaypoints.feature.PatternFeatures.Share;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** What the Share page shows. Nothing here goes over the network, and what comes in is only ever read as data. */
final class ShareMenu implements Share {
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneId.systemDefault());

    private final Sharing sharing;

    ShareMenu(Sharing sharing) {
        this.sharing = sharing;
    }

    private PatternController controller() {
        return sharing.controller();
    }

    @Override
    public List<Item> items() {
        return controller().patterns().stream().map(pattern -> new Item(pattern.fullName(), pattern.fullName(), pattern.color(), "")).toList();
    }

    @Override
    public int blockCount() {
        return controller().library().toShare().size();
    }

    private ShareBundle bundle(Choice choice) {
        return sharing.bundle(controller().patterns().stream().filter(pattern -> choice.structures().contains(pattern.fullName())).toList(),
                choice.blocks(), choice.settings());
    }

    @Override
    public Outcome copyCode(Choice choice) {
        return sharing.copyCode(bundle(choice));
    }

    @Override
    public Outcome copyText(Choice choice) {
        return sharing.copyReadable(bundle(choice));
    }

    @Override
    public Outcome saveFile(Choice choice, String name) {
        return sharing.saveFile(bundle(choice), name);
    }

    @Override
    public String folder() {
        return Sharing.FOLDER;
    }

    @Override
    public List<SharedFile> files() {
        return sharing.files().stream().map(file -> new SharedFile(file.name(), file.name(),
                FILE_DATE.format(Instant.ofEpochMilli(file.modified())))).toList();
    }

    @Override
    public Preview paste() {
        return preview(sharing.readClipboard(), "the clipboard");
    }

    @Override
    public Preview readFile(String fileId) {
        return sharing.files().stream().filter(file -> file.name().equals(fileId)).findFirst()
                .map(file -> preview(sharing.readFile(file.path()), file.name()))
                .orElseGet(() -> failed("That file is gone"));
    }

    private static Preview failed(String error) {
        return new Preview(Optional.of(error), "", List.of(), List.of(), false, false, List.of(), null);
    }

    /** The ids are positions in the bundle, because a file may name two patterns alike. */
    private Preview preview(ShareCodec.Decoded decoded, String source) {
        if (decoded.bundle().isEmpty()) {
            return failed(decoded.error());
        }
        ShareBundle bundle = decoded.bundle().get();
        List<String> notes = new ArrayList<>(decoded.problems());
        if (bundle.patterns().stream().anyMatch(PatternDef::isUncalibrated)) {
            notes.add("UNCALIBRATED means a guess that nobody has compared with the real structure");
        }
        bundle.settings().ifPresent(shared -> {
            List<String> changes = ShareMerge.settingsChanges(controller().settings(), shared);
            notes.add(changes.isEmpty() ? "Settings: the same as yours" : "Settings that differ:");
            notes.addAll(changes);
        });
        List<Item> items = IntStream.range(0, bundle.patterns().size()).mapToObj(i -> {
            PatternDef pattern = bundle.patterns().get(i);
            return new Item(Integer.toString(i), pattern.fullName(), pattern.color(), note(pattern));
        }).toList();
        List<String> details = new ArrayList<>();
        for (PatternDef pattern : bundle.patterns()) {
            details.add(pattern.fullName() + ": " + ShareText.rules(pattern));
            details.addAll(ShareText.groups(pattern));
        }
        if (!bundle.blocks().isEmpty()) {
            details.add("Identified blocks: " + BlockIds.join(bundle.blocks().stream().map(SharedBlock::block).toList()));
        }
        return new Preview(Optional.empty(), bundle.describe() + " from " + source, notes, items, !bundle.blocks().isEmpty(),
                bundle.settings().isPresent(), details, bundle);
    }

    /** The area, and whether the player already has the name. */
    private String note(PatternDef pattern) {
        return isMine(pattern) ? "you have this" : named(pattern).isPresent() ? "name taken" : pattern.area();
    }

    private Optional<PatternDef> named(PatternDef pattern) {
        return controller().patterns().stream().filter(own -> own.fullName().equalsIgnoreCase(pattern.fullName())).findFirst();
    }

    private boolean isMine(PatternDef pattern) {
        return named(pattern).filter(own -> own.withEnabled(false).withTarget(own.target(), 0, "").equals(pattern.withEnabled(false).withTarget(own.target(), 0, "")))
                .isPresent();
    }

    @Override
    public Outcome apply(Preview preview, Choice choice, boolean replace) {
        ShareBundle bundle = (ShareBundle) preview.content();
        ShareBundle chosen = new ShareBundle(
                IntStream.range(0, bundle.patterns().size()).filter(i -> choice.structures().contains(Integer.toString(i))).mapToObj(bundle.patterns()::get)
                        // A second copy of the same helps nobody.
                        .filter(pattern -> replace || !isMine(pattern)).toList(),
                choice.blocks() ? bundle.blocks() : List.of(), choice.settings() ? bundle.settings() : Optional.empty(), bundle.targets());
        if (!choice.structures().isEmpty() && chosen.patterns().isEmpty() && chosen.blocks().isEmpty() && chosen.settings().isEmpty()) {
            return new Outcome(true, "You have all of these already");
        }
        return sharing.apply(chosen, replace);
    }
}
