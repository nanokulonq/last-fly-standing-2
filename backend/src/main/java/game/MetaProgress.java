package game;

import java.util.ArrayList;
import java.util.List;

/** Immutable account progress; simulation counters stop at the final milestone. */
final class MetaProgress {
    static final long MAX_SLOW_TICKS = 3000 * 60, MAX_SHOTS = 10_000;
    static final long MAX_HEART_HEALING = 1000 * 10, MAX_SYMBIOTE_HEALING = 5000 * 10, MAX_HEALING_HEARTS = 500;
    static final long MAX_VOLT_TICKS = 1500 * 60, MAX_VOLT_CHARGES = 1500;
    static final long ACE_HIT_GOAL = 2000, ACE_HEAT_GOAL = 300 * 60, MAX_ACE_FULL_HITS = 10_000, MAX_ACE_TICKS = 1500 * 60;
    static final long ACE_DASH_GOAL = 150, MAX_ACE_DASHES = 1000, MAX_ACE_DASH_HITS = 1000, MAX_ACE_ECHO_HITS = 2000;
    static final long ACE_DISC_GOAL = 1000, MAX_ACE_ORBIT_HITS = 500, MAX_ACE_LAUNCH_HITS = 1000, MAX_ACE_FULL_SALVOS = 150;
    static final long QUEEN_COMPANION_GOAL = 2000, MAX_QUEEN_COMPANION_HITS = 10_000, MAX_QUEEN_EMPTY_HITS = 100;
    static final long QUEEN_FULL_GOAL = 300 * 60, MAX_QUEEN_FULL_TICKS = 1500 * 60, MAX_QUEEN_SURVIVED_HITS = 250;
    enum Node {
        FROST, TRAIL, BEAM, WINTER_BEAM, SNOW, SNOW_II,
        LIFE_FORCE, LEECH, INSATIABLE, NUTRIENTS, OVERGROWTH,
        CAPACITOR, ARC_CANNON, RETURN_CURRENT, STATIC_FIELD, BREAKDOWN,
        INERTIA, AUTO_AIM, TRACER_BELT, ZEROED_TARGET, WIDE_FRONT, KINETIC_ECHO, COORDINATED_VOLLEY, COORDINATED_VOLLEY_II, PARTING_GIFT,
        KINETIC_DISCS, LAUNCH_CIRCUIT, RETURN_TRAJECTORY, CIRCULAR_SAW,
        BROOD, FOCUS_FIRE, LOCKED_IN, REPLACEMENT, LIVING_ARMOR, LAST_STAND, IMMORTALITY;
        boolean echo() {
            return this == KINETIC_ECHO || this == COORDINATED_VOLLEY || this == COORDINATED_VOLLEY_II || this == PARTING_GIFT;
        }
        boolean discs() { return this == KINETIC_DISCS || this == LAUNCH_CIRCUIT || this == RETURN_TRAJECTORY || this == CIRCULAR_SAW; }
        boolean ace() { return echo() || discs() || this == INERTIA || this == AUTO_AIM || this == TRACER_BELT || this == ZEROED_TARGET || this == WIDE_FRONT; }
        boolean volt() { return this == CAPACITOR || this == ARC_CANNON || this == RETURN_CURRENT || this == STATIC_FIELD || this == BREAKDOWN; }
        boolean symbiote() { return this == LIFE_FORCE || this == LEECH || this == INSATIABLE || this == NUTRIENTS || this == OVERGROWTH; }
        boolean swarmOffense() { return this == FOCUS_FIRE || this == LOCKED_IN || this == REPLACEMENT; }
        boolean swarmDefense() { return this == LIVING_ARMOR || this == LAST_STAND || this == IMMORTALITY; }
        boolean queen() { return this == BROOD || swarmOffense() || swarmDefense(); }
    }
    record State(long slowTicks, long shots, Node selected, long symbioteHeartHealing, long symbioteHealing, long symbioteHearts, Node selectedSymbiote,
                 long voltFullTicks, long voltDashCharges, Node selectedVolt, long aceHits, long aceFullTicks, long aceFullHits, Node selectedAce,
                 long aceDashes, long aceDashHits, long aceEchoHits, long queenCompanionHits, long queenEmptyHits,
                 long queenFullTicks, long queenSurvivedHits, Node selectedQueen, long aceOrbitHits, long aceLaunchHits, long aceFullSalvos) {
        State(long slowTicks, long shots, Node selected, long heartHealing, long healing, long hearts, Node symbiote,
              long voltFullTicks, long voltDashCharges, Node volt, long aceHits, long aceFullTicks, long aceFullHits, Node ace,
              long aceDashes, long aceDashHits, long aceEchoHits, long queenCompanionHits, long queenEmptyHits,
              long queenFullTicks, long queenSurvivedHits, Node selectedQueen) {
            this(slowTicks, shots, selected, heartHealing, healing, hearts, symbiote, voltFullTicks, voltDashCharges, volt,
                    aceHits, aceFullTicks, aceFullHits, ace, aceDashes, aceDashHits, aceEchoHits,
                    queenCompanionHits, queenEmptyHits, queenFullTicks, queenSurvivedHits, selectedQueen, 0, 0, 0);
        }
        State(long slowTicks, long shots, Node selected, long heartHealing, long healing, long hearts, Node symbiote,
              long voltFullTicks, long voltDashCharges, Node volt, long aceHits, long aceFullTicks, long aceFullHits, Node ace,
              long aceDashes, long aceDashHits, long aceEchoHits) {
            this(slowTicks, shots, selected, heartHealing, healing, hearts, symbiote, voltFullTicks, voltDashCharges, volt,
                    aceHits, aceFullTicks, aceFullHits, ace, aceDashes, aceDashHits, aceEchoHits, 0, 0, 0, 0, Node.BROOD);
        }
        State(long slowTicks, long shots, Node selected, long heartHealing, long healing, long hearts, Node symbiote,
              long voltFullTicks, long voltDashCharges, Node volt, long aceHits, long aceFullTicks, long aceFullHits, Node ace) {
            this(slowTicks, shots, selected, heartHealing, healing, hearts, symbiote, voltFullTicks, voltDashCharges, volt,
                    aceHits, aceFullTicks, aceFullHits, ace, 0, 0, 0);
        }
        State(long slowTicks, long shots, Node selected, long heartHealing, long healing, long hearts, Node symbiote,
              long voltFullTicks, long voltDashCharges, Node volt) {
            this(slowTicks, shots, selected, heartHealing, healing, hearts, symbiote, voltFullTicks, voltDashCharges, volt, 0, 0, 0, Node.INERTIA);
        }
        State(long slowTicks, long shots, Node selected, long heartHealing, long healing, long hearts, Node symbiote) {
            this(slowTicks, shots, selected, heartHealing, healing, hearts, symbiote, 0, 0, Node.CAPACITOR);
        }
        State(long slowTicks, long shots, Node selected) { this(slowTicks, shots, selected, 0, 0, 0, Node.LIFE_FORCE); }
        static final State EMPTY = new State(0, 0, Node.FROST);
        Node selectedFor(ClassDefinition kind) {
            if (kind == Queen.DEFINITION) return selectedQueen;
            if (kind == Ace.DEFINITION) return selectedAce;
            if (kind == Volt.DEFINITION) return selectedVolt;
            if (kind == Symbiote.DEFINITION) return selectedSymbiote;
            return kind == Cryo.DEFINITION ? selected : Node.FROST;
        }
        State select(Node node) {
            return new State(slowTicks, shots, node.symbiote() || node.volt() || node.ace() || node.queen() ? selected : node,
                    symbioteHeartHealing, symbioteHealing, symbioteHearts, node.symbiote() ? node : selectedSymbiote,
                    voltFullTicks, voltDashCharges, node.volt() ? node : selectedVolt,
                    aceHits, aceFullTicks, aceFullHits, node.ace() ? node : selectedAce, aceDashes, aceDashHits, aceEchoHits,
                    queenCompanionHits, queenEmptyHits, queenFullTicks, queenSurvivedHits, node.queen() ? node : selectedQueen,
                    aceOrbitHits, aceLaunchHits, aceFullSalvos);
        }
        boolean unlocked(Node node) {
            return switch (node) {
                case CAPACITOR, FROST, INERTIA, LIFE_FORCE, BROOD -> true;
                case FOCUS_FIRE -> queenCompanionHits >= QUEEN_COMPANION_GOAL;
                case LOCKED_IN -> unlocked(Node.FOCUS_FIRE) && queenCompanionHits >= MAX_QUEEN_COMPANION_HITS;
                case REPLACEMENT -> unlocked(Node.FOCUS_FIRE) && queenEmptyHits >= MAX_QUEEN_EMPTY_HITS;
                case LIVING_ARMOR -> queenFullTicks >= QUEEN_FULL_GOAL;
                case LAST_STAND -> unlocked(Node.LIVING_ARMOR) && queenSurvivedHits >= MAX_QUEEN_SURVIVED_HITS;
                case IMMORTALITY -> unlocked(Node.LIVING_ARMOR) && queenFullTicks >= MAX_QUEEN_FULL_TICKS;
                case AUTO_AIM -> aceHits >= ACE_HIT_GOAL;
                case TRACER_BELT -> unlocked(Node.AUTO_AIM) && aceFullTicks >= ACE_HEAT_GOAL;
                case ZEROED_TARGET -> unlocked(Node.TRACER_BELT) && aceFullHits >= MAX_ACE_FULL_HITS;
                case WIDE_FRONT -> unlocked(Node.TRACER_BELT) && aceFullTicks >= MAX_ACE_TICKS;
                case KINETIC_ECHO -> aceDashes >= ACE_DASH_GOAL;
                case COORDINATED_VOLLEY -> unlocked(Node.KINETIC_ECHO) && aceDashHits >= MAX_ACE_DASH_HITS;
                case COORDINATED_VOLLEY_II -> unlocked(Node.COORDINATED_VOLLEY) && aceEchoHits >= MAX_ACE_ECHO_HITS;
                case PARTING_GIFT -> unlocked(Node.COORDINATED_VOLLEY) && aceDashes >= MAX_ACE_DASHES;
                case KINETIC_DISCS -> aceHits >= ACE_DISC_GOAL;
                case LAUNCH_CIRCUIT -> unlocked(Node.KINETIC_DISCS) && aceOrbitHits >= MAX_ACE_ORBIT_HITS;
                case RETURN_TRAJECTORY -> unlocked(Node.LAUNCH_CIRCUIT) && aceLaunchHits >= MAX_ACE_LAUNCH_HITS;
                case CIRCULAR_SAW -> unlocked(Node.LAUNCH_CIRCUIT) && aceFullSalvos >= MAX_ACE_FULL_SALVOS;
                case ARC_CANNON -> voltFullTicks >= 300 * 60;
                case RETURN_CURRENT -> voltFullTicks >= MAX_VOLT_TICKS;
                case STATIC_FIELD -> voltDashCharges >= 300;
                case BREAKDOWN -> voltDashCharges >= MAX_VOLT_CHARGES;
                case TRAIL -> slowTicks >= 500 * 60;
                case BEAM -> slowTicks >= 1000 * 60;
                case WINTER_BEAM -> slowTicks >= MAX_SLOW_TICKS;
                case SNOW -> slowTicks >= 500 * 60 && shots >= 2000;
                case SNOW_II -> slowTicks >= 500 * 60 && shots >= MAX_SHOTS;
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
        if (before.voltFullTicks < 300 * 60 && after.voltFullTicks >= 300 * 60) ids.add("CHARGED_UP");
        if (before.voltFullTicks < MAX_VOLT_TICKS && after.voltFullTicks >= MAX_VOLT_TICKS) ids.add("UNLIMITED_POWER");
        if (before.voltDashCharges < 300 && after.voltDashCharges >= 300) ids.add("STATIC_BUILDUP");
        if (before.voltDashCharges < MAX_VOLT_CHARGES && after.voltDashCharges >= MAX_VOLT_CHARGES) ids.add("BREAKTHROUGH");
        if (before.aceHits < ACE_HIT_GOAL && after.aceHits >= ACE_HIT_GOAL) ids.add("HOLD_THE_TRIGGER");
        if (before.aceFullTicks < ACE_HEAT_GOAL && after.aceFullTicks >= ACE_HEAT_GOAL) ids.add("OPERATING_TEMPERATURE");
        if (before.aceFullHits < MAX_ACE_FULL_HITS && after.aceFullHits >= MAX_ACE_FULL_HITS) ids.add("PINPOINT");
        if (before.aceFullTicks < MAX_ACE_TICKS && after.aceFullTicks >= MAX_ACE_TICKS) ids.add("CURTAIN_OF_FIRE");
        if (before.aceDashes < ACE_DASH_GOAL && after.aceDashes >= ACE_DASH_GOAL) ids.add("ELUSIVE");
        if (before.aceDashHits < MAX_ACE_DASH_HITS && after.aceDashHits >= MAX_ACE_DASH_HITS) ids.add("FLYBY_FIRE");
        if (before.aceEchoHits < MAX_ACE_ECHO_HITS && after.aceEchoHits >= MAX_ACE_ECHO_HITS) ids.add("TWO_POSITIONS");
        if (before.aceDashes < MAX_ACE_DASHES && after.aceDashes >= MAX_ACE_DASHES) ids.add("CHANGE_POSITION");
        if (before.aceHits < ACE_DISC_GOAL && after.aceHits >= ACE_DISC_GOAL) ids.add("FLYWHEEL");
        if (before.aceOrbitHits < MAX_ACE_ORBIT_HITS && after.aceOrbitHits >= MAX_ACE_ORBIT_HITS) ids.add("SPIN_UP");
        if (before.aceLaunchHits < MAX_ACE_LAUNCH_HITS && after.aceLaunchHits >= MAX_ACE_LAUNCH_HITS) ids.add("RETURN_TRIP");
        if (before.aceFullSalvos < MAX_ACE_FULL_SALVOS && after.aceFullSalvos >= MAX_ACE_FULL_SALVOS) ids.add("FULL_LOADOUT");
        if (before.queenCompanionHits < QUEEN_COMPANION_GOAL && after.queenCompanionHits >= QUEEN_COMPANION_GOAL) ids.add("SWARM_VOLLEY");
        if (before.queenCompanionHits < MAX_QUEEN_COMPANION_HITS && after.queenCompanionHits >= MAX_QUEEN_COMPANION_HITS) ids.add("RELENTLESS_SWARM");
        if (before.queenEmptyHits < MAX_QUEEN_EMPTY_HITS && after.queenEmptyHits >= MAX_QUEEN_EMPTY_HITS) ids.add("QUEEN_ALONE");
        if (before.queenFullTicks < QUEEN_FULL_GOAL && after.queenFullTicks >= QUEEN_FULL_GOAL) ids.add("ROYAL_GUARD");
        if (before.queenSurvivedHits < MAX_QUEEN_SURVIVED_HITS && after.queenSurvivedHits >= MAX_QUEEN_SURVIVED_HITS) ids.add("SHARED_BURDEN");
        if (before.queenFullTicks < MAX_QUEEN_FULL_TICKS && after.queenFullTicks >= MAX_QUEEN_FULL_TICKS) ids.add("ENDURING_BROOD");
        return List.copyOf(ids);
    }
    private MetaProgress() { }
}
