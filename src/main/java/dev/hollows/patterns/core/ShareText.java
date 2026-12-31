package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** Cleans text that came from another player, and writes a share as text for people. */
public final class ShareText {
    /** Control characters, line separators, invisible and direction-changing characters, and broken surrogates. */
    private static final Pattern UNWANTED = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}\\p{Cs}\\p{Co}\\p{Cn}]");
    private static final Pattern FORMATTING = Pattern.compile("\u00A7.?");

    private ShareText() {
    }

    /** One line without formatting codes, at most {@code max} characters long. */
    public static String clean(String text, int max) {
        // Looking further would let a huge text cost time; codes can at most hide a few characters.
        String start = text.length() > max * 8 ? text.substring(0, max * 8) : text;
        String plain = FORMATTING.matcher(UNWANTED.matcher(start.replaceAll("[\\t\\r\\n]", " ")).replaceAll("")).replaceAll("");
        String line = plain.replaceAll("\\s+", " ").strip();
        if (line.length() <= max) {
            return line;
        }
        int end = Character.isHighSurrogate(line.charAt(max - 1)) ? max - 1 : max;
        return line.substring(0, end).strip();
    }

    /** A summary to paste into Discord: a code block, so that nothing in it formats or pings. */
    public static String readable(ShareBundle bundle) {
        List<String> lines = new ArrayList<>();
        lines.add("Hollows Patterns: " + bundle.describe());
        int number = 0;
        for (PatternDef pattern : bundle.patterns()) {
            lines.add("");
            lines.add(++number + ". " + pattern.fullName());
            lines.add("   " + rules(pattern));
            lines.addAll(groups(pattern).stream().map(line -> "   " + line).toList());
        }
        if (!bundle.blocks().isEmpty()) {
            lines.add("");
            lines.add("Identified blocks: " + BlockIds.join(bundle.blocks().stream().map(SharedBlock::block).toList()));
        }
        bundle.settings().ifPresent(settings -> {
            lines.add("");
            lines.add("Settings: distance " + settings.distance() + ", through walls " + (settings.throughWalls() ? "on" : "off"));
        });
        return "```\n" + String.join("\n", lines).replace('`', '\'') + "\n```";
    }

    /** Area and limits in one line. */
    public static String rules(PatternDef pattern) {
        String area = "Area: " + (pattern.area().isEmpty() ? "anywhere" : pattern.area());
        if (pattern.isColumn()) {
            ColumnDef c = pattern.column();
            return area + " | column of " + c.steps().size() + " blocks, " + c.required() + " required, X " + c.minX() + " to " + c.maxX() + ", Z " + c.minZ()
                    + " to " + c.maxZ() + ", Y " + pattern.minY() + " to " + pattern.maxY() + ", waypoint at " + c.offsetX() + " " + c.offsetY() + " " + c.offsetZ()
                    + " from step 1" + (c.note().isEmpty() ? "" : " | " + c.note());
        }
        return area + " | size " + pattern.minBlocks()
                + (pattern.maxBlocks() == 0 ? "+" : "-" + pattern.maxBlocks()) + ", length up to " + pattern.maxExtent()
                + ", Y " + pattern.minY() + " to " + pattern.maxY() + ", gap " + pattern.gap();
    }

    /** The steps of the order with their blocks: "Order: 1 granite, 2 vine or oak_leaves". */
    public static String order(PatternDef pattern) {
        return "Order: " + String.join(", ", IntStream.range(0, pattern.sequence().size()).mapToObj(i -> (i + 1) + " "
                + String.join(" or ", pattern.stepBlocks(i).stream().map(BlockIds::shorten).toList())).toList());
    }

    /** One line per block group, then what must not be there and the order; or the steps of a column. */
    public static List<String> groups(PatternDef pattern) {
        if (pattern.isColumn()) {
            return pattern.column().describe();
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < pattern.groups().size(); i++) {
            BlockGroup group = pattern.groups().get(i);
            lines.add("Group " + (i + 1) + ", at least " + group.minCount() + (group.grows() ? "" : " touching") + ": "
                    + (group.blocks().isEmpty() ? "(no blocks)" : BlockIds.join(group.blocks())));
        }
        if (!pattern.mustNot().isEmpty()) {
            lines.add("Must not: " + BlockIds.join(pattern.mustNot()));
        }
        if (!pattern.sequence().isEmpty()) {
            lines.add(pattern.steps().isEmpty() ? "Order: " + String.join(", ", pattern.sequence().stream().map(String::valueOf).toList())
                    : order(pattern));
        }
        return lines;
    }
}
