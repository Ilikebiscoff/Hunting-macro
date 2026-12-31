package com.nablzz.addons.flint.path.sim;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Runs many cases on two threads, sums them up in build/nav-report and says how to replay each failure. */
final class Batch {
    record Case(String name, Callable<SimRun> run) {}

    private record Done(String name, SimRun run) {}

    private Batch() {}

    /** @param hard cases with a real fault
     *  @param style cases with only a fault of style, see {@link Fault#style} */
    record Summary(int cases, int hard, int style, String text) {
        /** No real fault, and faults of style in at most one case of a hundred. */
        void check() {
            org.junit.jupiter.api.Assertions.assertTrue(hard == 0 && style <= cases / 100, text);
        }
    }

    static Summary run(String title, List<Case> cases) throws IOException, InterruptedException {
        List<Done> done = new ArrayList<>();
        long begin = System.nanoTime();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Done>> all = new ArrayList<>();
            for (Case c : cases) all.add(pool.submit(() -> {
                SimRun r = c.run.call();
                if (r.ok()) r.release();
                return new Done(c.name, r);
            }));
            for (Future<Done> f : all) {
                try {
                    done.add(f.get());
                } catch (ExecutionException e) {
                    pool.shutdownNow();
                    throw new AssertionError("The harness itself failed", e.getCause());
                }
            }
        }
        Map<Fault, List<Done>> by = new EnumMap<>(Fault.class);
        List<Double> pace = new ArrayList<>(), keys = new ArrayList<>(), ms = new ArrayList<>(), replans = new ArrayList<>(), yaw = new ArrayList<>(), detour = new ArrayList<>();
        int failed = 0, style = 0, arrived = 0, blind = 0, targets = 0;
        for (Done d : done) {
            SimRun r = d.run;
            if (!r.ok()) failed++;
            if (!r.ok() && r.faults.stream().allMatch(f -> f.fault().style())) style++;
            for (Fault.Found f : r.faults) by.computeIfAbsent(f.fault(), k -> new ArrayList<>()).add(d);
            if (r.arrived) arrived++;
            if (r.walkTicks > 20) {
                pace.add(r.pace());
                keys.add(r.keysPerSecond());
                yaw.add((double) r.worstYawJump);
            }
            if (r.arrived && r.planned > 3) detour.add(r.distance / r.planned);
            replans.add((double) r.replans);
            for (long n : r.planNanos) ms.add(n / 1e6);
            blind += r.blindTargets;
            targets += r.standTargets;
        }
        StringBuilder s = new StringBuilder();
        s.append(failed).append(" of ").append(done.size()).append(" cases of ").append(title).append(" failed (").append(style).append(" only in style); ").append(arrived).append(" finished their job; ")
                .append((System.nanoTime() - begin) / 1_000_000_000).append(" s\n");
        s.append("  pace (1 = plain walking, 1.3 = sprinting without a stop): ").append(spread(pace)).append('\n');
        s.append("  movement key changes per second: ").append(spread(keys)).append('\n');
        s.append("  planning ms: ").append(spread(ms)).append('\n');
        s.append("  replans per case: ").append(spread(replans)).append('\n');
        s.append("  walked / planned blocks: ").append(spread(detour)).append('\n');
        s.append("  largest wantYaw change per tick: ").append(spread(yaw)).append('\n');
        if (targets > 0) s.append("  stand targets out of sight on arrival: ").append(blind).append(" of ").append(targets).append('\n');
        StringBuilder more = new StringBuilder(s);
        by.forEach((f, l) -> {
            String head = "  " + f + " x" + l.size() + "\n";
            s.append(head);
            more.append(head);
            for (int i = 0; i < l.size(); i++) {
                Done d = l.get(i);
                String line = "    " + d.name + ": " + d.run.faults.stream().filter(x -> x.fault() == f).findFirst().orElseThrow() + "\n";
                if (i < 4) s.append(line);
                more.append(line);
            }
        });
        int pictures = 0;
        for (Done d : done) {
            if (d.run.ok() || pictures++ >= 12) continue;
            more.append("\n").append(d.name).append("\n").append(d.run.faults).append("\n").append(d.run.numbers()).append("\n").append(d.run.picture());
        }
        Path dir = Path.of("build", "nav-report");
        Files.createDirectories(dir);
        Path file = dir.resolve(title.replaceAll("[^a-zA-Z0-9]+", "-") + ".txt");
        Files.writeString(file, more);
        s.append("  full list and pictures: ").append(file).append('\n');
        System.out.println(s);
        return new Summary(done.size(), failed - style, style, s.toString());
    }

    static String spread(List<Double> v) {
        if (v.isEmpty()) return "none";
        List<Double> l = new ArrayList<>(v);
        Collections.sort(l);
        double sum = 0;
        for (double d : l) sum += d;
        return String.format(Locale.ROOT, "mean %.2f, min %.2f, median %.2f, p95 %.2f, max %.2f", sum / l.size(), l.get(0), l.get(l.size() / 2), l.get((int) Math.min(l.size() - 1, l.size() * 0.95)), l.get(l.size() - 1));
    }
}
