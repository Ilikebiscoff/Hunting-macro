package com.nablzz.addons.safety;

import com.nablzz.addons.AvoidModule;
import com.nablzz.addons.Feature;
import com.nablzz.addons.NablzzScreen;
import com.nablzz.addons.NablzzScreen.TableLine;
import com.nablzz.addons.Ui;
import net.minecraft.client.Minecraft;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** The "Safety" module of the settings screen: one place for every macro. */
public final class SafetyModule implements Feature {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    static String time(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(TIME);
    }

    @Override
    public String id() {
        return "safety";
    }

    @Override
    public String name() {
        return "Safety";
    }

    @Override
    public String description() {
        return "Stops every macro and alerts you when something unexpected happens.";
    }

    @Override
    public String category() {
        return "Tools";
    }

    @Override
    public boolean hasRunButton() {
        return false;
    }

    @Override
    public boolean isRunning() {
        return false;
    }

    @Override
    public String status() {
        return SafetySettings.enabled ? "On" : "Off";
    }

    @Override
    public void init() {
        // Safety.init() registers everything, before the features
    }

    @Override
    public void start(Minecraft mc) {
    }

    /** "Stop everything" also calls off a macro that was waiting to carry on after a reconnect. */
    @Override
    public void stop(Minecraft mc) {
        Safety.RECONNECT.cancel();
    }

    @Override
    public void saveSettings() {
        SafetySettings.save();
    }

    @Override
    public void report(Consumer<String> out) {
        Safety.report(out);
    }

    @Override
    public void buildScreen(NablzzScreen.Builder ui) {
        ui.tab("Detection", "D");
        ui.section("Safety (all macros)");
        ui.toggle("Watch running macros", "When something on this page happens, every macro stops and you get an alert.",
                () -> SafetySettings.enabled, v -> SafetySettings.enabled = v);
        ui.info("Detections", "How many of the detections below are on.", () -> {
            int on = 0;
            for (Safety.Event e : Safety.Event.values()) if (SafetySettings.on(e)) on++;
            return on + " of " + Safety.Event.values().length + " on";
        });
        ui.section("Stop when");
        for (Safety.Event e : Safety.Event.values()) {
            ui.toggle(e.label, e.hint, () -> SafetySettings.on(e), v -> SafetySettings.set(e, v));
        }
        ui.section("Sensitivity");
        ui.dslider("Teleport distance", "Being moved less than this by the server is a normal correction and is ignored.",
                0.5, 20, 0.5, () -> SafetySettings.minBlocks, v -> SafetySettings.minBlocks = v, "%.1f blocks");
        ui.islider("Small corrections", "This many small corrections within 10 seconds count as a teleport. 0 = never.",
                0, 30, () -> SafetySettings.smallMoves, v -> SafetySettings.smallMoves = v, "");
        ui.islider("Camera turn", "Being turned less than this by the server is ignored.",
                1, 180, () -> SafetySettings.minDegrees, v -> SafetySettings.minDegrees = v, " deg");
        ui.islider("Low health", "Stop below this share of your health.",
                1, 95, () -> SafetySettings.lowHealth, v -> SafetySettings.lowHealth = v, "%");

        ui.tab("Alert", "A");
        ui.section("When a macro was stopped");
        ui.note("You always get a line in chat that says what happened and which macro was running.");
        ui.toggle("Sound", "Play a sound.", () -> SafetySettings.sound, v -> SafetySettings.sound = v);
        ui.islider("Volume", "How loud the sound is.", 0, 100, () -> SafetySettings.soundVolume, v -> SafetySettings.soundVolume = v, "%");
        ui.islider("Repeat", "How often the sound plays, once a second. Any key stops it.",
                1, 20, () -> SafetySettings.soundRepeats, v -> SafetySettings.soundRepeats = v, "x");
        ui.toggle("Banner on screen", "A big message until you press a key, 10 seconds at most.", () -> SafetySettings.banner, v -> SafetySettings.banner = v);
        ui.button("Test the alert", "Closes this page and shows an alert.", "Test", false, () -> {
            ui.closeScreen();
            Safety.testAlert();
        });

        ui.tab("Panic", "K");
        ui.section("Panic key");
        ui.info("Key", "Change it in Options > Controls > Key Binds.", Safety::panicKeyName, Ui.TEXT);
        ui.note("Stops every macro at once and lets go of all keys. It also works while a chest or menu is open, but not in chat or while you type in a text box.");
        ui.button("Stop everything", "The same as the panic key.", "Panic", true, Safety::panic);

        ui.tab("Reconnect", "R");
        ui.section("After a lost connection");
        ui.toggle("Reconnect and carry on", "Join the server again after a plain lost connection and start the macro that was running.",
                () -> SafetySettings.reconnect, v -> SafetySettings.reconnect = v);
        ui.islider("Tries", "How often it tries before it gives up. The wait grows from 10 seconds to 2 minutes.",
                1, 30, () -> SafetySettings.reconnectTries, v -> SafetySettings.reconnectTries = v, "");
        ui.info("Now", "What the reconnect is doing.", Safety.RECONNECT::status);
        ui.note("Never after a kick or ban, when the account logged in somewhere else, or when you left yourself.");

        ui.tab("Avoid players", "P");
        AvoidModule.addRows(ui);

        ui.tab("History", "H");
        ui.section("Last events");
        ui.table(new String[]{"Time", "What", "Macro", "Details"}, new double[]{1, 1.6, 1.6, 3}, new boolean[4],
                "Nothing happened yet.", SafetyModule::lines);
        ui.confirmButton("Clear the list", "Removes every line.", "Clear", Safety.LOG::clear);
    }

    private static List<TableLine> lines() {
        List<TableLine> out = new ArrayList<>();
        for (EventLog.Entry e : Safety.LOG.list()) {
            out.add(new TableLine(new String[]{time(e.time()), e.what(), e.macro().isEmpty() ? "-" : e.macro(), e.detail()}, Ui.TEXT,
                    e.what() + ": " + e.detail()));
        }
        return out;
    }
}
