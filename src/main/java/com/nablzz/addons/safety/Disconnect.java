package com.nablzz.addons.safety;

import java.util.Locale;

/** Why the connection ended, from the text on the disconnect screen. Only LOST may be reconnected. */
enum Disconnect {
    LOST, BANNED, OTHER_LOGIN, KICKED;

    private static final String[] BAN = {"banned", "ban id", "suspended", "blocked", "security", "compromised", "cheat",
            "unfair advantage", "blacklisted", "watchdog", "macro", "hacked client", "not allowed"};
    private static final String[] LOGIN = {"another location", "logged in from", "already connected", "already logged in", "same time"};
    private static final String[] PLAIN = {"timed out", "timeout", "connection reset", "connection refused", "end of stream",
            "internal exception", "broken pipe", "forcibly closed", "unknown host", "no further information", "restart", "shutting down",
            "server closed", "network is unreachable", "no route to host", "connection throttled"};

    /** Anything that is not clearly a plain lost connection counts as a kick. */
    static Disconnect of(String reason) {
        String r = reason.replaceAll("§.", "").toLowerCase(Locale.ROOT);
        if (any(r, BAN)) return BANNED;
        if (any(r, LOGIN)) return OTHER_LOGIN;
        if (r.contains("kicked")) return KICKED;
        return any(r, PLAIN) || r.strip().endsWith("disconnected") ? LOST : KICKED;
    }

    private static boolean any(String s, String[] words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    /** Wait before try number {@code tries} (0 = first): 10 s, 20 s, 40 s, up to 2 minutes. */
    static long delayMs(int tries) {
        return Math.min(120_000L, 10_000L << Math.min(tries, 4));
    }
}
