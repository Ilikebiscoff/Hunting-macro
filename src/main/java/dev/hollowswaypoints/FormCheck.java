package dev.hollowswaypoints;

import java.util.Locale;

final class FormCheck {
    private static final double MAX_COORDINATE = 3.0E7;
    private static final int MIN_MATCH = 2;

    private FormCheck() {
    }

    static String waypoint(String name, String x, String y, String z) {
        if (name.isBlank()) {
            return "Give it a name";
        } else {
            String[] axes = new String[]{"X", "Y", "Z"};
            String[] values = new String[]{x, y, z};

            for (int i = 0; i < 3; i++) {
                String value = values[i].strip();
                if (value.isEmpty()) {
                    return axes[i] + " is empty";
                }

                if (!value.matches("[+-]?\\d{1,12}(\\.\\d{0,12})?")) {
                    return axes[i] + " is not a number";
                }

                if (Math.abs(number(value)) > MAX_COORDINATE) {
                    return axes[i] + " is outside the world";
                }
            }

            return null;
        }
    }

    static double number(String text) {
        return Double.parseDouble(text.strip());
    }

    static String match(Config config, String match) {
        String text = match.strip();
        if (text.isEmpty()) {
            return "Type a name to look for";
        } else if (text.length() < MIN_MATCH) {
            return "That name is too short";
        } else {
            for (Config.Target target : config.targets) {
                if (target.matches.stream().anyMatch(text::equalsIgnoreCase)) {
                    return "Already used by " + target.label();
                }
            }

            return null;
        }
    }

    static String target(Config config, String match, String label) {
        String matchError = match(config, match);
        if (matchError != null) {
            return matchError;
        } else {
            String text = label.strip().toLowerCase(Locale.ROOT);
            if (text.isEmpty()) {
                return "Give it a label";
            } else {
                boolean taken = config.targets.stream().anyMatch(t -> t.label().toLowerCase(Locale.ROOT).equals(text));
                return taken ? "That label is taken" : null;
            }
        }
    }
}
