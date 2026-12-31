package dev.hollows.patterns.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/** File access that never leaves a half-written file behind. */
public final class SafeFile {
    private SafeFile() {
    }

    /** Empty if the file does not exist. Bytes that are not UTF-8 become replacement characters. */
    public static Optional<String> read(Path file) throws IOException {
        return Files.exists(file) ? Optional.of(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)) : Optional.empty();
    }

    /** Writes a temporary file next to the target, then swaps it in. */
    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, text);
        try {
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Keeps a copy of a file that could not be read completely, before it gets overwritten. */
    public static Path backUp(Path file) throws IOException {
        Path copy = file.resolveSibling(file.getFileName() + ".bad");
        return Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
    }
}
