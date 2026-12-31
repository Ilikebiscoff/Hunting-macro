package dev.hollows.debugdump.util;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure string helpers. No Minecraft types, so they can be unit tested. */
public final class TextUtil {
    public static final List<String> HIGHLIGHTS = List.of("Key Guardian", "Guardian", "Corleone", "Team Treasurite");
    public static final char AREA_SYMBOL = '\u23E3';

    private static final Pattern FORMATTING = Pattern.compile("(?i)\u00A7[0-9A-Z]");
    /** Format, control, private-use, unassigned and lone-surrogate characters; servers use them as padding. */
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Cc}\\p{Co}\\p{Cn}\\p{Cs}]");
    /** Supplementary-plane characters: Hypixel hides emoji inside sidebar lines to keep them unique. */
    private static final Pattern SUPPLEMENTARY = Pattern.compile("[\\x{10000}-\\x{10FFFF}]");
    private static final Pattern LOBBY = Pattern.compile("(?i)\\b(?:mini|mega|m)\\d+[a-z]{0,4}\\b");

    private TextUtil() {
    }

    /** Removes section-sign formatting codes and invisible characters, then trims. */
    public static String strip(String raw) {
        if (raw == null) {
            return "";
        }
        String noCodes = FORMATTING.matcher(raw).replaceAll("");
        return INVISIBLE.matcher(noCodes).replaceAll("").strip();
    }

    /** {@link #strip} plus removal of the emoji that Hypixel hides in sidebar lines. */
    public static String stripSidebar(String raw) {
        return raw == null ? "" : strip(SUPPLEMENTARY.matcher(raw).replaceAll(""));
    }

    /** The most specific highlight contained in the (stripped) name, if any. */
    public static Optional<String> highlight(String name) {
        String haystack = strip(name).toLowerCase(Locale.ROOT);
        return HIGHLIGHTS.stream().filter(h -> haystack.contains(h.toLowerCase(Locale.ROOT))).findFirst();
    }

    /** Lobby id such as m123AB or mini12A from cleaned sidebar or tab-list lines. */
    public static Optional<String> findLobby(List<String> lines) {
        for (String line : lines) {
            Matcher matcher = LOBBY.matcher(line);
            if (matcher.find()) {
                return Optional.of(matcher.group());
            }
        }
        return Optional.empty();
    }

    /** The first line holding the area symbol, without the symbol. */
    public static Optional<String> findArea(List<String> lines) {
        return lines.stream()
                .filter(line -> line.indexOf(AREA_SYMBOL) >= 0)
                .map(line -> line.substring(line.indexOf(AREA_SYMBOL) + 1).strip())
                .findFirst();
    }

    /** One RFC 4180 CSV row, without the line terminator. */
    public static String csvRow(Object... cells) {
        StringBuilder row = new StringBuilder();
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) {
                row.append(',');
            }
            row.append(csvCell(cells[i]));
        }
        return row.toString();
    }

    private static String csvCell(Object value) {
        if (value == null) {
            return "";
        }
        String text = value instanceof Double d ? num(d) : value.toString();
        boolean quote = text.indexOf(',') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
        return quote ? '"' + text.replace("\"", "\"\"") + '"' : text;
    }

    /** Two decimals with a dot, whatever the system locale. */
    public static String num(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    public static String fmt(String format, Object... args) {
        return String.format(Locale.ROOT, format, args);
    }
}
