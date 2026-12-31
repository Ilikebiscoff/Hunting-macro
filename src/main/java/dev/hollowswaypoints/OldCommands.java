package dev.hollowswaypoints;

import java.util.Set;

/**
 * The commands of Hollows Waypoints before 1.5.0. They no longer exist, but fingers remember them, and a command that the client does
 * not know goes to the server. So exactly these are held back.
 */
final class OldCommands {
    private static final Set<String> NAMES = Set.of("hollowwp", "hdump", "hpattern");

    private OldCommands() {
    }

    /** @param command as sent, without the slash */
    static boolean isOld(String command) {
        int space = command.indexOf(' ');
        return NAMES.contains(space < 0 ? command : command.substring(0, space));
    }
}
