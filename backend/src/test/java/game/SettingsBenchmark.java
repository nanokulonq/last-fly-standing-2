package game;

import com.fasterxml.jackson.databind.JsonNode;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Cold-path settings workload, separate from the simulation/encoding benchmark. */
public class SettingsBenchmark {
    static volatile Settings sink;
    public static void main(String[] args) throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        if (!server.loop.awaitTermination(2, TimeUnit.SECONDS)) throw new AssertionError("Loop did not stop");
        var read = GameServer.class.getDeclaredMethod("readSettings", JsonNode.class, Settings.class);
        read.setAccessible(true);
        JsonNode patch = server.json.readTree("{\"classes\":{\"aceQCooldown\":3,\"voltMaxCharges\":12},\"damage\":{\"book\":3},\"scaling\":{\"book\":15}}");
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        int warmup = 20_000, count = 100_000;
        double[] ns = new double[count];
        Settings previous = Settings.defaults();
        for (int i = 0; i < warmup; i++) sink = (Settings) read.invoke(server, patch, previous);
        long allocated = bean.getThreadAllocatedBytes(Thread.currentThread().threadId());
        for (int i = 0; i < count; i++) {
            long start = System.nanoTime();
            sink = (Settings) read.invoke(server, patch, previous);
            ns[i] = System.nanoTime() - start;
        }
        allocated = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) - allocated;
        Arrays.sort(ns);
        System.out.printf(Locale.ROOT, "Settings patch: warmup=%d measured=%d mean=%.3f us p95=%.3f us p99=%.3f us allocated=%.1f B/op%n",
                warmup, count, Arrays.stream(ns).average().orElseThrow() / 1000, ns[count * 95 / 100] / 1000,
                ns[count * 99 / 100] / 1000, (double) allocated / count);
    }
}
