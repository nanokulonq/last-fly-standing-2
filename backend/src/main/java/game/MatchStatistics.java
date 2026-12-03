package game;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Simulation-thread-owned counters for the at-most-eight starting match participants. */
final class MatchStatistics {
    record Result(int id, String name, double damage, double survivalSeconds) { }
    record AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills, long slowTicks, long cryoShots) {
        AccountResult(long userId, int maxWave, long totalWaves, double damage, long deaths, long kills) {
            this(userId, maxWave, totalWaves, damage, deaths, kills, 0, 0);
        }
    }
    private static final class Entry {
        final int id;
        final String name;
        final long userId;
        double damage;
        long aliveTicks;
        int maxWave;
        long totalWaves, deaths, kills;
        long slowTicks, cryoShots;
        final long slowLimit, shotLimit;
        Entry(Engine.Player player) {
            id = player.id; name = player.name; userId = player.userId;
            boolean cryo = player.kit.kind == Cryo.DEFINITION;
            slowLimit = cryo ? MetaProgress.MAX_SLOW_TICKS - player.progress.slowTicks() : 0;
            shotLimit = cryo ? MetaProgress.MAX_SHOTS - player.progress.shots() : 0;
        }
    }
    private final Map<Integer, Entry> entries = new LinkedHashMap<>();
    private List<Result> results = List.of();

    void clear() { entries.clear(); results = List.of(); }
    void start(Collection<Engine.Player> players) {
        clear();
        for (Engine.Player player : players) entries.put(player.id, new Entry(player));
    }
    void step(Collection<Engine.Player> players) {
        for (Engine.Player player : players) {
            Entry entry = entries.get(player.id);
            if (entry != null && player.alive()) entry.aliveTicks++;
        }
    }
    void damage(int owner, double damage) {
        Entry entry = entries.get(owner);
        if (entry != null && damage > 0) entry.damage = Engine.round(entry.damage + damage);
    }
    void clearWave(Collection<Engine.Player> players, int wave) {
        for (Engine.Player player : players) {
            Entry entry = entries.get(player.id);
            if (entry == null) continue;
            entry.maxWave = wave; entry.totalWaves++;
            if (player.alive()) entry.kills++;
        }
    }
    void death(int id) {
        Entry entry = entries.get(id);
        if (entry != null) entry.deaths++;
    }
    void cryoShot(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.cryoShots < entry.shotLimit) entry.cryoShots++;
    }
    boolean tracksSlow(int id) {
        Entry entry = entries.get(id);
        return entry != null && entry.slowTicks < entry.slowLimit;
    }
    void slowed(int id) {
        Entry entry = entries.get(id);
        if (entry != null && entry.slowTicks < entry.slowLimit) entry.slowTicks++;
    }
    void finish() {
        results = entries.values().stream()
                .map(e -> new Result(e.id, e.name, e.damage, e.aliveTicks * Engine.DT)).toList();
    }
    List<Result> results() { return results; }
    List<AccountResult> accountResults() {
        return entries.values().stream().filter(e -> e.userId > 0)
                .map(e -> new AccountResult(e.userId, e.maxWave, e.totalWaves, e.damage, e.deaths, e.kills, e.slowTicks, e.cryoShots)).toList();
    }
}
