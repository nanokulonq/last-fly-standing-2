package game;

import static game.EncounterTestSupport.*;

import java.util.*;
import java.nio.file.*;

/** Reproducible unpaced simulation benchmark; real transport is measured separately. */
public class Benchmark {
    public static void main(String[] args) throws Exception {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR), new Random(0), new Classes()); for (int i = 1; i <= 8; i++) e.join(i, "Bot " + i);
        // These subsystems own independent RNGs; seeding only the wave scheduler is insufficient.
        seed(e.pickups); seed(timur(e).rain); seed(timur(e).turnstiles);
        e.settings = new Settings(1_000_000, 1, 100, 300, 100, 10_000_000, 0, 1, 3, .06, 540); EncounterTestSupport.startPlaying(e, 1);
        // Exercise the full 10k cap, collision loops and delta serialization throughout the run.
        for (int i = 0; i < Engine.CAP; i++) e.spawn(i % 2, 100 + i % 1700, 100 + i % 800, i * .7, 1, 0, 0);
        int warmup = 1200, measured = 7200, peak = 0; long bytes = 0, allocated = 0, checksum = 0; double[] durations = new double[measured];
        var allocation = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        allocation.setThreadAllocatedMemoryEnabled(true);
        for (int i = -warmup; i < measured; i++) {
            for (Engine.Player p : e.players.values()) e.input(p.id, e.epoch, i + warmup + 1, 0, 0, p.x, p.y + 100, true);
            while (e.bullets.size() + timur(e).rain.arrows.size() < Engine.CAP) e.spawn(i % 2 == 0 ? 1 : 0, 100, 100, i * .17, 1, 0, 0);
            long allocatedStart = allocation.getThreadAllocatedBytes(Thread.currentThread().threadId());
            long start = System.nanoTime(); e.step(); byte[] frame = i % 3 == 0 ? e.frame(true) : null;
            double ms = (System.nanoTime() - start) / 1e6;
            if (i >= 0) {
                allocated += allocation.getThreadAllocatedBytes(Thread.currentThread().threadId()) - allocatedStart;
                durations[i] = ms;
                if (frame != null) { bytes += frame.length; checksum = checksum * 31 + Arrays.hashCode(frame); }
                peak = Math.max(peak, e.bullets.size());
            }
        }
        Arrays.sort(durations); double total = Arrays.stream(durations).sum();
        int allocatedBefore = e.allocatedBullets;
        for (int round = 0; round < 100; round++) {
            e.state = Engine.State.VICTORY; EncounterTestSupport.startPlaying(e, 1);
            for (int i = 0; i < Engine.CAP; i++) e.spawn(0, 100, 100, 0, 1, 0, 0);
            e.frame(true);
        }
        int allocatedAfter = e.allocatedBullets;
        String report = String.format(Locale.ROOT,
            "Java: %s%nOS: %s %s%nProcessors: %d%nPlayers: 8%nConfigured fire: 8 x 100 shots/s; Timur tongue enabled%nScenario: sustained 10,000 projectiles (backfilled), 60 Hz, 20 Hz binary encoding%nMeasured simulated duration: 120 s after 20 s warmup%nPeak projectiles: %d%nMean tick including encoding: %.3f ms%nP95: %.3f ms%nP99: %.3f ms%nMax: %.3f ms%nTicks over 16.667 ms: %d%nPer-client payload: %.1f KiB/s%nAggregate 8 clients: %.1f KiB/s%nProjectile objects before / after 100 full-cap restarts: %d / %d%n",
            System.getProperty("java.version"), System.getProperty("os.name"), System.getProperty("os.arch"), Runtime.getRuntime().availableProcessors(), peak,
            total / measured, durations[(int)(measured * .95)], durations[(int)(measured * .99)], durations[measured - 1], Arrays.stream(durations).filter(d -> d > 1000.0 / 60).count(), bytes / 120.0 / 1024, bytes / 120.0 / 1024 * 8, allocatedBefore, allocatedAfter);
        report += String.format(Locale.ROOT, "Seed 0: waves, rain, turnstiles, pickups%nMeasured frame checksum: %d%nAllocated during step + scheduled encoding: %.1f B/tick%n", checksum, (double) allocated / measured);
        System.out.println(report); Path output = Path.of("../docs/benchmark-simulation.txt"); Files.createDirectories(output.getParent()); Files.writeString(output, report);
        if (durations[(int)(measured * .99)] > 1000.0 / 60) throw new AssertionError("P99 exceeds the tick budget");
        if (allocatedAfter != allocatedBefore) throw new AssertionError("Restarts allocated additional projectile objects");
    }
    private static void seed(Object source) throws Exception {
        var field = source.getClass().getDeclaredField("random"); field.setAccessible(true);
        ((Random) field.get(source)).setSeed(0);
    }
}
