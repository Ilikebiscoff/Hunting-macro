package dev.hollows.debugdump;

import dev.hollows.debugdump.util.TextUtil;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.Minecraft;

final class ScoreboardDumper {
    private ScoreboardDumper() {
    }

    static Path dump(Minecraft client, DumpFiles files) throws IOException {
        StringBuilder out = new StringBuilder(DumpHeader.capture(client).comments());
        out.append("\n== Area ==\n").append(ScoreboardReader.area(client).orElse("(no sidebar line with the area symbol)"))
                .append("\n\n== Lobby ==\n").append(ScoreboardReader.lobby(client).orElse("(not visible)"))
                .append("\n\n== Sidebar title ==\n")
                .append(ScoreboardReader.title(client).map(t -> TextUtil.stripSidebar(t.getString())).orElse("(no sidebar)"));
        List<ScoreboardReader.Line> sidebar = ScoreboardReader.sidebar(client);
        out.append("\n\n== Sidebar, cleaned ==\n");
        sidebar.forEach(line -> out.append(line.clean()).append('\n'));
        out.append("\n== Sidebar, raw (score | text) ==\n");
        sidebar.forEach(line -> out.append(line.score()).append(" | ").append(line.raw()).append('\n'));
        section(out, "Tab list header", ScoreboardReader.tabHeader(client));
        section(out, "Tab list footer", ScoreboardReader.tabFooter(client));
        section(out, "Tab list entries", ScoreboardReader.tabEntries(client));
        return files.write("scoreboard.txt", out.toString());
    }

    private static void section(StringBuilder out, String title, List<String> lines) {
        out.append("\n== ").append(title).append(" ==\n");
        out.append(lines.isEmpty() ? "(none)\n" : String.join("\n", lines) + "\n");
    }
}
