package game;

import java.util.List;

/** Simulation-thread dispatch to a fixed set of bounded, independently owned hazard sources. */
final class ArenaHazards {
    enum RemovalCause { HIT, DISCHARGE, DECOY, ENCOUNTER_END }

    interface Source {
        /** Active objects counted against the room's shared projectile budget. */
        int size();
        /** The source owns eligibility, intersection geometry, side effects and retirement. */
        void affectArea(Engine e, double x, double y, double radius, RemovalCause cause);
        void endEncounter(Engine e);
    }

    private final List<Source> sources;

    ArenaHazards(List<Source> sources) { this.sources = List.copyOf(sources); }

    int size() {
        int count = 0;
        for (Source source : sources) count += source.size();
        return count;
    }

    void affectArea(Engine e, double x, double y, double radius, RemovalCause cause) {
        if (cause != RemovalCause.DISCHARGE && cause != RemovalCause.DECOY)
            throw new IllegalArgumentException("Only discharge and decoy are area interactions.");
        for (Source source : sources) source.affectArea(e, x, y, radius, cause);
    }

    void endEncounter(Engine e) {
        for (Source source : sources) source.endEncounter(e);
    }
}
