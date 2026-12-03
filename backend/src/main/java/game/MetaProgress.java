package game;

import java.util.ArrayList;
import java.util.List;

/** Immutable account progress; simulation counters stop at the final milestone. */
final class MetaProgress {
    static final long MAX_SLOW_TICKS = 3000 * 60, MAX_SHOTS = 10_000;
    enum Node { FROST, TRAIL, BEAM, WINTER_BEAM, SNOW, SNOW_II }
    record State(long slowTicks, long shots, Node selected) {
        static final State EMPTY = new State(0, 0, Node.FROST);
        boolean unlocked(Node node) {
            return switch (node) {
                case FROST -> true;
                case TRAIL -> slowTicks >= 500 * 60;
                case BEAM -> slowTicks >= 1000 * 60;
                case WINTER_BEAM -> slowTicks >= MAX_SLOW_TICKS;
                case SNOW -> slowTicks >= 500 * 60 && shots >= 2000;
                case SNOW_II -> slowTicks >= 500 * 60 && shots >= MAX_SHOTS;
            };
        }
    }
    record Commit(long userId, State progress, List<String> achievements) { }
    static List<String> completed(State before, State after) {
        var ids = new ArrayList<String>(5);
        if (before.slowTicks < 500 * 60 && after.slowTicks >= 500 * 60) ids.add("FIRST_FROST");
        if (before.slowTicks < 1000 * 60 && after.slowTicks >= 1000 * 60) ids.add("FREEZING_RAY");
        if (before.slowTicks < MAX_SLOW_TICKS && after.slowTicks >= MAX_SLOW_TICKS) ids.add("WINTER_RAY");
        if (before.shots < 2000 && after.shots >= 2000) ids.add("SNOW_THROWER");
        if (before.shots < MAX_SHOTS && after.shots >= MAX_SHOTS) ids.add("SNOW_MASTER");
        return List.copyOf(ids);
    }
    private MetaProgress() { }
}
