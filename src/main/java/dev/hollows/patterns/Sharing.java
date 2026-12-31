package dev.hollows.patterns;

import dev.hollows.patterns.core.PatternDef;
import dev.hollows.patterns.core.SafeFile;
import dev.hollows.patterns.core.Settings;
import dev.hollows.patterns.core.ShareBundle;
import dev.hollows.patterns.core.ShareCodec;
import dev.hollows.patterns.core.ShareText;
import dev.hollowswaypoints.feature.Outcome;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sharing by clipboard and by files in one folder. The player carries both to other people; nothing here goes over the
 * network, and what comes in is only ever read as data.
 */
final class Sharing {
    private static final Logger LOGGER = LoggerFactory.getLogger(HollowsPatternsClient.ID);
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final String EXTENSION = ".hpat.json";
    static final String FOLDER = "config/hollows-patterns/shared";
    static final int LONG_CODE = 20_000;
    private static final int DISCORD_MESSAGE = 2000;
    private static final int MAX_FILES = 500;
    private static final int MAX_FILE_NAME = 40;

    record SharedFile(Path path, long size, long modified) {
        String name() {
            return path.getFileName().toString();
        }
    }

    private final PatternController controller;
    private final Path folder;

    Sharing(PatternController controller, Path folder) {
        this.controller = controller;
        this.folder = folder;
    }

    PatternController controller() {
        return controller;
    }

    /** What the export command shares: all patterns and identified blocks, but no settings. */
    ShareBundle everything() {
        return bundle(controller.patterns(), true, false);
    }

    ShareBundle bundle(List<PatternDef> patterns, boolean blocks, boolean settings) {
        return new ShareBundle(patterns, blocks ? controller.library().toShare() : List.of(),
                settings ? Optional.of(controller.settings()) : Optional.<Settings>empty(), controller.targets());
    }

    // ---- out ----

    Outcome copyCode(ShareBundle bundle) {
        Optional<String> refusal = ShareCodec.refusal(bundle);
        if (refusal.isPresent()) {
            return new Outcome(false, refusal.get());
        }
        String code = ShareCodec.toCode(bundle);
        if (code.length() > ShareCodec.MAX_CODE) {
            return new Outcome(false, "The code would be too long (" + code.length() + " characters). Save a file instead");
        }
        if (!copy(code)) {
            return new Outcome(false, "Could not write to the clipboard. Save a file instead");
        }
        String done = "Copied a share code to the clipboard: " + bundle.describe() + ", " + code.length() + " characters";
        if (code.length() > LONG_CODE) {
            return new Outcome(false, done + ". That is very long, so a file is the better way");
        }
        return new Outcome(true, done + (code.length() > DISCORD_MESSAGE ? ". Too long for one Discord message (2000)" : ""));
    }

    Outcome copyReadable(ShareBundle bundle) {
        if (bundle.isEmpty()) {
            return new Outcome(false, "Nothing to copy: choose something first");
        }
        String text = ShareText.readable(bundle);
        if (!copy(text)) {
            return new Outcome(false, "Could not write to the clipboard");
        }
        return new Outcome(true, "Copied a readable summary, " + text.length() + " characters"
                + (text.length() > DISCORD_MESSAGE ? ". Too long for one Discord message (2000)" : "") + ". It cannot be imported");
    }

    /** The game does not say whether copying worked, so this looks. Line ends may change on the way. */
    private static boolean copy(String text) {
        var keyboard = Minecraft.getInstance().keyboardHandler;
        keyboard.setClipboard(text);
        return keyboard.getClipboard().replaceAll("\\s+", "").equals(text.replaceAll("\\s+", ""));
    }

    Outcome saveFile(ShareBundle bundle, String name) {
        Optional<String> refusal = ShareCodec.refusal(bundle);
        if (refusal.isPresent()) {
            return new Outcome(false, refusal.get());
        }
        return write(bundle, name).map(file -> new Outcome(true, "Saved " + bundle.describe() + " to " + FOLDER + "/" + file.getFileName()))
                .orElseGet(() -> new Outcome(false, "Could not save the file, see latest.log"));
    }

    private Optional<Path> write(ShareBundle bundle, String name) {
        String start = fileName(name) + "-" + LocalDateTime.now().format(FILE_TIME);
        try {
            Path file = folder.resolve(start + EXTENSION);
            for (int number = 2; Files.exists(file); number++) {
                file = folder.resolve(start + "-" + number + EXTENSION);
            }
            SafeFile.write(file, ShareCodec.toJson(bundle));
            return Optional.of(file);
        } catch (IOException e) {
            LOGGER.warn("Could not save a shared file", e);
            return Optional.empty();
        }
    }

    /** Letters, digits, - and _ only, so that a name cannot lead out of the folder. */
    static String fileName(String name) {
        String safe = name.strip().replaceFirst("(?i)(\\.hpat)?\\.json$", "").replaceAll("[^A-Za-z0-9_-]+", "-").replaceAll("^-+|-+$", "");
        safe = safe.substring(0, Math.min(safe.length(), MAX_FILE_NAME));
        return safe.isEmpty() ? "patterns" : safe;
    }

    // ---- in ----

    ShareCodec.Decoded readClipboard() {
        return ShareCodec.readCode(Minecraft.getInstance().keyboardHandler.getClipboard(), Blocks.known());
    }

    /** The files in the shared folder, newest first. Creates the folder, so that the player can find it. */
    List<SharedFile> files() {
        List<SharedFile> files = new ArrayList<>();
        try {
            Files.createDirectories(folder);
            try (Stream<Path> paths = Files.list(folder)) {
                for (Path path : paths.filter(Sharing::isCandidate).limit(MAX_FILES).toList()) {
                    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                    files.add(new SharedFile(path, attributes.size(), attributes.lastModifiedTime().toMillis()));
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not list the shared folder", e);
        }
        files.sort(Comparator.comparingLong(SharedFile::modified).reversed().thenComparing(SharedFile::name));
        return files;
    }

    private static boolean isCandidate(Path path) {
        String name = path.getFileName().toString();
        return !name.startsWith(".") && !name.endsWith(".bad") && !name.endsWith(".tmp") && Files.isRegularFile(path);
    }

    ShareCodec.Decoded readFile(Path file) {
        byte[] content;
        try (InputStream in = Files.newInputStream(file)) {
            content = in.readNBytes(ShareCodec.MAX_JSON_BYTES + 1);
        } catch (IOException e) {
            LOGGER.warn("Could not open a shared file", e);
            return new ShareCodec.Decoded(Optional.empty(), "Could not open the file, see latest.log", List.of(), false);
        }
        ShareCodec.Decoded decoded = ShareCodec.readFile(content, Blocks.known());
        // No copy of an oversized file: it could fill the disk.
        if (decoded.damaged() && content.length <= ShareCodec.MAX_JSON_BYTES) {
            try {
                Path copy = SafeFile.backUp(file);
                return new ShareCodec.Decoded(decoded.bundle(), decoded.error() + ". Kept a copy as " + copy.getFileName(), decoded.problems(), true);
            } catch (IOException e) {
                LOGGER.warn("Could not back up a damaged shared file", e);
            }
        }
        return decoded;
    }

    /** Before a Replace the player's own patterns and blocks are saved as a shared file, so that it can be undone. */
    Outcome apply(ShareBundle chosen, boolean replace) {
        if (chosen.isEmpty()) {
            return new Outcome(false, "Nothing is chosen");
        }
        String backup = "";
        ShareBundle own = bundle(controller.patterns(), true, true);
        if (replace) {
            Optional<Path> file = write(own, "before-replace");
            if (file.isEmpty()) {
                return new Outcome(false, "Nothing was changed: could not save a backup of your own patterns first, see latest.log");
            }
            backup = ". Your old ones are in " + file.get().getFileName();
        }
        return new Outcome(true, controller.importShared(chosen, replace) + backup);
    }
}
