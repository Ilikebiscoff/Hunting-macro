package dev.hollows.debugdump;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.fabricmc.loader.api.FabricLoader;

/** Where one dump writes its files: loose files with a timestamp prefix, or a timestamped bundle folder. */
record DumpFiles(Path directory, String prefix) {
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    static DumpFiles loose() throws IOException {
        return new DumpFiles(Files.createDirectories(root()), stamp() + "-");
    }

    static DumpFiles bundle() throws IOException {
        return new DumpFiles(Files.createDirectories(root().resolve(stamp() + "-all")), "");
    }

    Path path(String name) {
        return directory.resolve(prefix + name);
    }

    Path write(String name, String content) throws IOException {
        return Files.writeString(path(name), content, StandardCharsets.UTF_8);
    }

    private static Path root() {
        return FabricLoader.getInstance().getConfigDir().resolve(DebugDump.FOLDER);
    }

    private static String stamp() {
        return LocalDateTime.now().format(STAMP);
    }
}
