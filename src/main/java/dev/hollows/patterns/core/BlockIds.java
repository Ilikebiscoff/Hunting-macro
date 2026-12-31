package dev.hollows.patterns.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Text handling for block ids: parsing, completion and "did you mean". */
public final class BlockIds {
    private static final String DEFAULT_NAMESPACE = "minecraft:";
    private static final Pattern VALID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    /** @param ids known ids, without duplicates  @param problems one line for each entry that is not a known block */
    public record Parsed(List<String> ids, List<String> problems) {
    }

    private BlockIds() {
    }

    /** Lower case with a namespace; empty if the text cannot be a block id. */
    public static Optional<String> normalize(String text) {
        String id = text.strip().toLowerCase(Locale.ROOT);
        if (id.indexOf(':') < 0) {
            id = DEFAULT_NAMESPACE + id;
        }
        return VALID.matcher(id).matches() ? Optional.of(id) : Optional.empty();
    }

    /** Drops the "minecraft:" prefix. */
    public static String shorten(String id) {
        return id.startsWith(DEFAULT_NAMESPACE) ? id.substring(DEFAULT_NAMESPACE.length()) : id;
    }

    public static String join(Collection<String> ids) {
        return String.join(", ", ids.stream().map(BlockIds::shorten).toList());
    }

    /** Reads a list separated by commas or spaces and checks it against the block registry. */
    public static Parsed parse(String text, Collection<String> known) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        List<String> problems = new ArrayList<>();
        for (String part : text.split("[,\\s]+")) {
            if (part.isEmpty()) {
                continue;
            }
            Optional<String> id = normalize(part);
            if (id.isPresent() && known.contains(id.get())) {
                ids.add(id.get());
            } else {
                problems.add("Unknown block \"" + part + "\"" + didYouMean(part, known)
                        .map(guess -> ". Did you mean " + shorten(guess) + "?").orElse(""));
            }
        }
        return new Parsed(List.copyOf(ids), List.copyOf(problems));
    }

    /** The id that completes the last entry of a list being typed; the shortest one wins. */
    public static Optional<String> complete(String text, Collection<String> known) {
        String last = lastEntry(text);
        if (last.isEmpty()) {
            return Optional.empty();
        }
        return normalize(last).flatMap(prefix -> known.stream()
                .filter(id -> id.startsWith(prefix) && id.length() > prefix.length())
                .min(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder())))
                .map(id -> last.indexOf(':') < 0 ? shorten(id) : id);
    }

    /** The part of the text after the last comma or space. */
    public static String lastEntry(String text) {
        return text.substring(Math.max(text.lastIndexOf(','), text.lastIndexOf(' ')) + 1);
    }

    static Optional<String> didYouMean(String text, Collection<String> known) {
        String wanted = shorten(text.strip().toLowerCase(Locale.ROOT));
        String best = null;
        int bestDistance = Math.max(1, wanted.length() / 3) + 1;
        for (String id : known.stream().sorted().toList()) {
            int distance = editDistance(wanted, shorten(id));
            if (distance < bestDistance) {
                best = id;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }

    private static int editDistance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j < row.length; j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replaced = diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                diagonal = row[j];
                row[j] = Math.min(replaced, 1 + Math.min(row[j], row[j - 1]));
            }
        }
        return row[b.length()];
    }
}
