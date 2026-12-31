package dev.hollows.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Hollows Waypoints must not send anything, press anything or change the world, so the calls that could do so must not appear. */
class NoNetworkSourceTest {
    /** The rest of Nablzz Addons does act in the game. */
    private static final List<Path> SOURCES = List.of(Path.of("src/main/java/dev"), Path.of("src/main/java/com/nablzz/addons/hollows"));
    private static final Pattern FORBIDDEN = Pattern.compile("\\.send\\(|sendCommand|sendChat|sendUnsigned|sendPacket|sendUnattended"
            + "|Serverbound|ClientPlayNetworking\\b|getConnection\\(\\)|\\.gameMode\\b|setBlock\\w*\\(|removeBlock|destroyBlock"
            + "|setDeltaMovement|\\.setPos\\(|setXRot|setYRot|\\.setDown\\(|\\.click\\(|startUseItem|startAttack|\\.swing\\("
            + "|io\\.netty|ObjectInputStream|ScriptEngine|ClassLoader|Class\\.forName|openUri|openPath|openFile|Desktop"
            + "|java\\.net\\.|java\\.net\\b|HttpClient|Socket|URLConnection|\\bURI\\b|\\bURL\\b|nio\\.channels"
            // Shared files are data: nothing may be run, loaded or opened because of them.
            + "|ProcessBuilder|Runtime\\.getRuntime");

    @Test
    void theCheckFindsWhatItLooksFor() {
        for (String line : List.of("connection.send(packet);", "player.connection.sendCommand(\"x\");", "player.connection.sendChat(code);",
                "ClientPlayNetworking.send(payload);", "import java.net.URI;", "new Socket(host, 80)", "HttpClient.newHttpClient()",
                "new ProcessBuilder(name)", "Util.getPlatform().openUri(link)", "Class.forName(name)")) {
            assertTrue(FORBIDDEN.matcher(line).find(), line);
        }
    }

    @Test
    void sourcesContainNoSendingOrActingCalls() throws IOException {
        List<String> hits = new ArrayList<>();
        for (Path source : SOURCES) {
            int files = 0;
            try (Stream<Path> paths = Files.walk(source)) {
                for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
                    files++;
                    for (String line : Files.readAllLines(path)) {
                        if (FORBIDDEN.matcher(line).find()) {
                            hits.add(path.getFileName() + ": " + line.strip());
                        }
                    }
                }
            }
            assertTrue(files > 0, "sources found in " + source);
        }
        assertEquals(List.of(), hits);
    }
}
