package com.nablzz.addons.safety;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The last events, newest first. */
final class EventLog {
    static final int KEEP = 20;

    record Entry(long time, String what, String macro, String detail) {}

    private final ArrayDeque<Entry> entries = new ArrayDeque<>();

    synchronized void add(long time, String what, String macro, String detail) {
        entries.addFirst(new Entry(time, what, macro, detail));
        while (entries.size() > KEEP) entries.removeLast();
    }

    synchronized List<Entry> list() {
        return new ArrayList<>(entries);
    }

    synchronized void clear() {
        entries.clear();
    }
}
