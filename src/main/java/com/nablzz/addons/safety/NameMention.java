package com.nablzz.addons.safety;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds chat lines in which another player says your name. */
final class NameMention {
    private NameMention() {}

    private static final Pattern LAST_NAME = Pattern.compile("([A-Za-z0-9_]{1,16})\\W*$");

    /** Who said {@code me} in this chat line, or null (system lines, NPCs and your own messages do not count). */
    static String by(String line, String me) {
        if (me == null || me.isEmpty()) return null;
        String s = line.replaceAll("§.", "").strip();
        int colon = s.indexOf(": ");
        if (colon <= 0) return null;
        String head = s.substring(0, colon);
        if (head.startsWith("To ") || head.contains("[NPC]")) return null;
        Matcher m = LAST_NAME.matcher(head.replaceAll("\\[[^\\]]*]", " ")); // without ranks and levels
        if (!m.find()) return null;
        String who = m.group(1);
        if (who.equalsIgnoreCase(me)) return null;
        boolean said = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(me) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE)
                .matcher(s.substring(colon + 2)).find();
        return said ? who : null;
    }
}
