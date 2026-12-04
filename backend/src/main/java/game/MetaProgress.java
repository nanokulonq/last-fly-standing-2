package game;

import java.util.ArrayList;
import java.util.List;

/** Immutable account progress; simulation counters stop at the final milestone. */
final class MetaProgress {
    static final long MAX_SLOW_TICKS = 3000 * 60, MAX_SHOTS = 10_000;
    static final long MAX_HEART_HEALING = 1000 * 10, MAX_SYMBIOTE_HEALING = 5000 * 10, MAX_HEALING_HEARTS = 500;
    enum Node {
        FROST, TRAIL, BEAM, WINTER_BEAM, SNOW, SNOW_II,
        LIFE_FORCE, LEECH, INSATIABLE, NUTRIENTS, OVERGROWTH;
        boolean symbiote() { return this == LIFE_FORCE || this == LEECH || this == INSATIABLE || this == NUTRIENTS || this == OVERGROWTH; }
    }
    record State(long slowTicks, long shots, Node selected, long symbioteHeartHealing, long symbioteHealing, long symbioteHearts, Node selectedSymbiote) {
        State(long slowTicks, long shots, Node selected) { this(slowTicks, shots, selected, 0, 0, 0, Node.LIFE_FORCE); }
        static final State EMPTY = new State(0, 0, Node.FROST);
        Node selectedFor(ClassDefinition kind) { return kind == Symbiote.DEFINITION ? selectedSymbiote : kind == Cryo.DEFINITION ? selected : Node.FROST; }
        State select(Node node) {
            return new State(slowTicks, shots, node.symbiote() ? selected : node, symbioteHeartHealing, symbioteHealing, symbioteHearts, node.symbiote() ? node : selectedSymbiote);
        }
        boolean unlocked(Node node) {
            return switch (node) {
                case FROST -> true;
                case TRAIL -> slowTicks >= 500 * 60;
                case BEAM -> slowTicks >= 1000 * 60;
                case WINTER_BEAM -> slowTicks >= MAX_SLOW_TICKS;
                case SNOW -> slowTicks >= 500 * 60 && shots >= 2000;
                case SNOW_II -> slowTicks >= 500 * 60 && shots >= MAX_SHOTS;
                case LIFE_FORCE -> true;
                case LEECH -> symbioteHeartHealing >= MAX_HEART_HEALING;
                case INSATIABLE -> symbioteHeartHealing >= MAX_HEART_HEALING && symbioteHealing >= MAX_SYMBIOTE_HEALING;
                case NUTRIENTS -> symbioteHearts >= 100;
                case OVERGROWTH -> symbioteHearts >= MAX_HEALING_HEARTS;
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
        if (before.symbioteHeartHealing < MAX_HEART_HEALING && after.symbioteHeartHealing >= MAX_HEART_HEALING) ids.add("SELF_NOURISHMENT");
        if (before.symbioteHealing < MAX_SYMBIOTE_HEALING && after.symbioteHealing >= MAX_SYMBIOTE_HEALING) ids.add("INSATIABLE_APPETITE");
        if (before.symbioteHearts < 100 && after.symbioteHearts >= 100) ids.add("NOURISHING_COLONY");
        if (before.symbioteHearts < MAX_HEALING_HEARTS && after.symbioteHearts >= MAX_HEALING_HEARTS) ids.add("THRIVING_COLONY");
        return List.copyOf(ids);
    }
    private MetaProgress() { }
}
