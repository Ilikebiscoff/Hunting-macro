package com.nablzz.addons.flint;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The flint macro may only act through the player's own keys and mouse. This keeps shortcuts from creeping in. */
class RealInputTest {
    private static List<Path> sources() throws IOException {
        try (var s = Files.walk(Path.of("src/main/java/com/nablzz/addons/flint"))) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    @Test
    void noPacketsAndNoDirectDigging() throws IOException {
        List<String> banned = List.of("Serverbound", "connection.send(", "startDestroyBlock", "continueDestroyBlock", "destroyBlock(",
                "stopDestroyBlock", "gameMode.useItem", "gameMode.attack", "setYRot(", "setXRot(", "setDeltaMovement(", "setPos(",
                "teleportTo(", "setSprinting(", "jumpFromGround(");
        assertFalse(sources().isEmpty());
        for (Path p : sources()) {
            String code = Files.readString(p);
            for (String b : banned) assertFalse(code.contains(b), p + " uses " + b);
        }
    }

    @Test
    void onlyAimTurnsTheCamera() throws IOException {
        for (Path p : sources())
            if (Files.readString(p).contains(".turn(")) assertEquals("Aim.java", p.getFileName().toString());
    }
}
