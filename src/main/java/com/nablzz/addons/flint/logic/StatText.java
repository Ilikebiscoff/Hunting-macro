package com.nablzz.addons.flint.logic;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds stat values in the text of the SkyBlock stats menu. */
public final class StatText {
    private StatText() {}

    public enum Stat {
        SPREAD("Mining Spread"), FORTUNE("Mining Fortune"), SPEED("Speed");

        public final String label;
        final Pattern pattern;

        Stat(String label) {
            this.label = label;
            // the name must stand alone ("Speed" is not "Mining Speed"), then icons or a colon, then the number
            pattern = Pattern.compile("^[^\\p{L}\\d+]*" + label + "[^\\p{L}\\d+-]*([\\d,]+(?:\\.\\d+)?)(?:%|\\s|$|/)");
        }
    }

    /** Values found in the lines. Descriptions such as "Every 100 Mining Spread ..." do not match. */
    public static Map<Stat, Double> parse(List<String> lines) {
        Map<Stat, Double> out = new EnumMap<>(Stat.class);
        for (String raw : lines) {
            String line = raw.replaceAll("§.", "").strip();
            for (Stat s : Stat.values()) {
                if (out.containsKey(s)) continue;
                Matcher m = s.pattern.matcher(line);
                if (m.find()) out.put(s, Double.parseDouble(m.group(1).replace(",", "")));
            }
        }
        return out;
    }
}
