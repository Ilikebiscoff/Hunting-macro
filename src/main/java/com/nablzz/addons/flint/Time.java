package com.nablzz.addons.flint;

import java.util.function.LongSupplier;

/** The clock of the macro. Tests replace it, so that a long run does not have to take long. */
public final class Time {
    private Time() {}

    // starts at one hour, so that "never happened" (0) is always long ago
    private static final long ORIGIN = System.nanoTime() - 3_600_000_000_000L;
    public static LongSupplier nanos = () -> System.nanoTime() - ORIGIN;

    static long nanos() {
        return nanos.getAsLong();
    }

    static long millis() {
        return nanos.getAsLong() / 1_000_000;
    }
}
