package dev.hollowswaypoints;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class Config {
    public static final int MAX_GOAL = 2;
    static final float MIN_LABEL_SIZE = 0.5F;
    static final float MAX_LABEL_SIZE = 2.0F;
    public static final int MIN_SHOW_DISTANCE = 50;
    public static final int MAX_SHOW_DISTANCE = 1000;
    public boolean enabled = true;
    public boolean throughWalls = true;
    public int goalGuardians = 0;
    public int goalCorleones = 0;
    public boolean goalAlert = true;
    public boolean alertSound = true;
    public boolean hud = true;
    public Corner counterPosition = Corner.TOP_LEFT;
    public boolean beam = true;
    public boolean box = true;
    public float labelSize = 1.0F;
    public int showDistance = 1000;
    public Accent accent = Accent.GREEN;
    /** Whether the menu shows block ids and exact numbers of structures. */
    public boolean exactNumbers = false;
    public List<Target> targets = new ArrayList<>(
        List.of(
            new Target(BuiltIn.GUARDIAN, "Key Guardian", "Key Guardian", "#55FF55"),
            new Target(BuiltIn.CORLEONE, "Boss Corleone", "Boss Corleone", "#FF55FF")
        )
    );

    Target find(String displayedName) {
        String name = displayedName.replaceAll("§.", "").toLowerCase(Locale.ROOT);

        for (Target target : targets) {
            if (target.isIn(name)) {
                return target;
            }
        }

        return null;
    }

    Target target(BuiltIn builtIn) {
        return targets.stream().filter(target -> target.builtIn == builtIn).findFirst().orElse(null);
    }

    boolean isOn(BuiltIn builtIn) {
        Target target = target(builtIn);
        return target != null && target.enabled;
    }

    void setOn(BuiltIn builtIn, boolean on) {
        Target target = target(builtIn);
        if (target == null && on) {
            // The player had deleted it.
            target = new Config().target(builtIn);
            targets.add(target);
        }
        if (target != null) {
            target.enabled = on;
        }
    }

    /** False for a mob that was marked before its boss was switched off. */
    boolean shows(Waypoint waypoint) {
        return !waypoint.auto() || targets.stream().noneMatch(target -> !target.enabled && target.label.equals(waypoint.name()));
    }

    String labelOf(BuiltIn builtIn) {
        return targets.stream().filter(t -> t.builtIn == builtIn).map(Target::label).findFirst().orElse(builtIn.mob);
    }

    boolean hasGoal() {
        return goalGuardians > 0 || goalCorleones > 0;
    }

    void reset() {
        Config defaults = new Config();

        try {
            for (Field field : Config.class.getFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.set(this, field.get(defaults));
                }
            }
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    void sanitize() {
        Config defaults = new Config();
        goalGuardians = Math.clamp((long)goalGuardians, 0, MAX_GOAL);
        goalCorleones = Math.clamp((long)goalCorleones, 0, MAX_GOAL);
        showDistance = Math.clamp((long)showDistance, MIN_SHOW_DISTANCE, MAX_SHOW_DISTANCE);
        labelSize = Float.isNaN(labelSize) ? defaults.labelSize : Math.clamp(labelSize, MIN_LABEL_SIZE, MAX_LABEL_SIZE);
        if (counterPosition == null) {
            counterPosition = defaults.counterPosition;
        }

        if (accent == null) {
            accent = defaults.accent;
        }

        if (targets == null) {
            targets = defaults.targets;
        }

        targets = new ArrayList<>(targets);
        targets.removeIf(t -> t == null || t.label == null || t.label.isBlank());
        targets.forEach(Target::sanitize);
        targets.removeIf(t -> t.matches.isEmpty());

        for (BuiltIn builtIn : BuiltIn.values()) {
            markBuiltIn(builtIn);
        }
    }

    private void markBuiltIn(BuiltIn builtIn) {
        Target first = null;

        for (Target target : targets) {
            if (target.builtIn != builtIn) {
                continue;
            }
            if (first == null) {
                first = target;
            } else {
                target.builtIn = null;
            }
        }

        if (first != null) {
            return;
        }
        Target found = find(builtIn.mob);
        if (found != null && found.builtIn == null) {
            found.builtIn = builtIn;
        }
    }

    static int parseColor(String hex) {
        try {
            return 0xFF000000 | Integer.parseInt(hex.replace("#", ""), 16);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    public enum Accent {
        GREEN(-11742095),
        BLUE(-11758593),
        PINK(-36939),
        ORANGE(-26052),
        PURPLE(-5736193);

        final int color;

        Accent(int color) {
            this.color = color;
        }
    }

    enum BuiltIn {
        GUARDIAN("Key Guardian"),
        CORLEONE("Boss Corleone");

        final String mob;

        BuiltIn(String mob) {
            this.mob = mob;
        }
    }

    public enum Corner {
        TOP_LEFT,
        TOP_RIGHT;
    }

    public static final class Target {
        List<String> matches = new ArrayList<>();
        String label;
        String color;
        BuiltIn builtIn;
        /** Missing in files from before 1.5.0, which leaves it on. */
        boolean enabled = true;
        private String match;

        private Target() {
        }

        Target(BuiltIn builtIn, String match, String label, String color) {
            this.builtIn = builtIn;
            matches.add(match);
            this.label = label;
            this.color = color;
        }

        String label() {
            return label;
        }

        int rgb() {
            return Config.parseColor(color);
        }

        private boolean isIn(String lowerCaseName) {
            return matches.stream().anyMatch(m -> lowerCaseName.contains(m.toLowerCase(Locale.ROOT)));
        }

        private void sanitize() {
            List<String> all = new ArrayList<>();
            if (matches != null) {
                all.addAll(matches);
            }

            all.add(match);
            match = null;
            matches = new ArrayList<>(all.stream().filter(Objects::nonNull).map(String::strip).filter(m -> !m.isEmpty()).distinct().toList());
            if (matches.isEmpty() && builtIn != null) {
                matches.add(builtIn.mob);
            }
        }
    }
}
