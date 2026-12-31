package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cleans scoreboard text and picks the area and lobby id out of it. */
public final class SidebarText {
    private static final char AREA_SYMBOL = '\u23E3';
    private static final String TAB_AREA = "Area:";
    static final String HOLLOWS = "Crystal Hollows";
    private static final Set<String> HOLLOWS_ZONES = Set.of("Jungle", "Jungle Temple", "Mithril Deposits", "Mines of Divan", "Goblin Holdout",
            "Goblin Queen's Den", "Precursor Remnants", "Lost Precursor City", "Magma Fields", "Khazad-d\u00FBm", "Crystal Nucleus", "Fairy Grotto",
            "Dragon's Lair");
    private static final Pattern FORMATTING = Pattern.compile("(?i)\u00A7[0-9A-Z]");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Cc}\\p{Co}\\p{Cn}\\p{Cs}]");
    /** Hypixel hides emoji inside sidebar lines to keep them unique. */
    private static final Pattern SUPPLEMENTARY = Pattern.compile("[\\x{10000}-\\x{10FFFF}]");
    private static final Pattern LOBBY = Pattern.compile("(?i)\\b(?:mini|mega|m)\\d+[a-z]{0,4}\\b");

    private SidebarText() {
    }

    public static String clean(String raw) {
        String text = SUPPLEMENTARY.matcher(raw).replaceAll("");
        return INVISIBLE.matcher(FORMATTING.matcher(text).replaceAll("")).replaceAll("").strip();
    }

    /**
     * The texts an area gate is compared with: the sidebar line with the area symbol and the tab list's "Area:" line.
     * In a zone of the Crystal Hollows also the name of that place, in case the tab list does not show it.
     * Without either, all sidebar lines, so that a gate still works on servers with another layout.
     */
    public static List<String> gateLines(List<String> sidebar, List<String> tab) {
        List<String> lines = new ArrayList<>();
        area(sidebar).ifPresent(lines::add);
        tab.stream().filter(line -> line.startsWith(TAB_AREA)).map(line -> line.substring(TAB_AREA.length()).strip()).forEach(lines::add);
        if (lines.stream().anyMatch(HOLLOWS_ZONES::contains) && lines.stream().noneMatch(HOLLOWS::equals)) {
            lines.add(HOLLOWS);
        }
        return lines.isEmpty() ? List.copyOf(sidebar) : List.copyOf(lines);
    }

    /** The sidebar line with the area symbol, without the symbol. */
    public static Optional<String> area(List<String> sidebar) {
        return sidebar.stream().filter(line -> line.indexOf(AREA_SYMBOL) >= 0)
                .map(line -> line.substring(line.indexOf(AREA_SYMBOL) + 1).strip()).findFirst();
    }

    /** A lobby id such as m123AB. */
    public static Optional<String> lobby(List<String> sidebar, List<String> tab) {
        List<String> lines = new ArrayList<>(sidebar);
        tab.stream().filter(line -> line.startsWith("Server:")).forEach(lines::add);
        for (String line : lines) {
            Matcher matcher = LOBBY.matcher(line);
            if (matcher.find()) {
                return Optional.of(matcher.group());
            }
        }
        return Optional.empty();
    }
}
