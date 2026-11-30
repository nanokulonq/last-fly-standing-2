package game;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Simulation-thread-owned counters for the at-most-eight starting match participants. */
final class MatchStatistics {
    record Result(int id, String name, double damage, double survivalSeconds) { }
    private static final class Entry {
        final int id;
        final String name;
        double damage;
        long aliveTicks;
        Entry(Engine.Player player) { id = player.id; name = player.name; }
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
    void finish() {
        results = entries.values().stream()
                .map(e -> new Result(e.id, e.name, e.damage, e.aliveTicks * Engine.DT)).toList();
    }
    List<Result> results() { return results; }
}
