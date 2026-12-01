package game;

import java.util.*;
import java.util.random.RandomGenerator;

/** A bounded shuffle bag: one visit per registered encounter in each cycle. */
final class Waves {
    private final List<Encounters.Definition> encounters;
    private final ArrayList<Encounters.Definition> cycle;
    private final RandomGenerator random;
    private int cursor;

    Waves(List<Encounters.Definition> encounters, RandomGenerator random) {
        if (encounters.isEmpty() || encounters.stream().map(Encounters.Definition::id).distinct().count() != encounters.size())
            throw new IllegalArgumentException("Register at least one encounter with unique IDs.");
        this.encounters = List.copyOf(encounters);
        cycle = new ArrayList<>(encounters.size());
        this.random = Objects.requireNonNull(random);
    }
    void reset() { cycle.clear(); cursor = 0; }
    Encounters.Definition next() {
        if (cursor == cycle.size()) {
            cycle.clear(); cycle.addAll(encounters);
            for (int i = cycle.size() - 1; i > 0; i--) Collections.swap(cycle, i, random.nextInt(i + 1));
            cursor = 0;
        }
        return cycle.get(cursor++);
    }
}
