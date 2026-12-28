package game;

import java.util.*;

import static game.DefenseMap.CELLS;

/** Flights survive their caster. Record coverage by plot so selling and rebuilding cannot clear a puddle. */
final class DefenseBeer {
    record Bottle(int cell, double fromX, double fromY, int radius, int start, int impact, int until) {}

    private final ArrayDeque<Bottle> flights = new ArrayDeque<>();
    private final LinkedHashMap<Integer, Bottle> puddles = new LinkedHashMap<>();
    private final int[] until = new int[CELLS.size()];

    void launch(TowerDefense.Creep rita, int cell, int tick) {
        int impact = tick + 30;
        flights.addLast(new Bottle(cell, rita.x, rita.y, 300, tick, impact, impact + 5 * 60));
    }

    void step(int tick) {
        while (!puddles.isEmpty() && puddles.firstEntry().getValue().until <= tick) puddles.pollFirstEntry();
        while (!flights.isEmpty() && flights.getFirst().impact <= tick) {
            Bottle b = flights.removeFirst();
            // Same-center puddles refresh in expiry order. Overlapping circles never stack.
            puddles.putLast(b.cell, b);
            var center = CELLS.get(b.cell);
            for (int i = 0; i < until.length; i++) {
                int dx = CELLS.get(i).x() - center.x(), dy = CELLS.get(i).y() - center.y();
                if (dx * dx + dy * dy <= b.radius * b.radius) until[i] = b.until;
            }
        }
    }

    boolean covers(int cell, int tick) { return tick < until[cell]; }

    List<Bottle> snapshot() {
        if (flights.isEmpty()) return List.copyOf(puddles.values());
        var result = new ArrayList<>(puddles.values());
        result.addAll(flights);
        return result;
    }

    void clear() {
        flights.clear();
        puddles.clear();
        Arrays.fill(until, 0);
    }
}
