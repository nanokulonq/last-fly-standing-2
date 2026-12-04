package game;

import java.nio.ByteBuffer;

/** One room's encounter state and rules, accessed only on the simulation thread. */
interface BossEncounter {
    final class Body {
        double x, y, angle, hp;
        void reset(double maxHp) { x = ArenaBounds.CENTER_X; y = ArenaBounds.CENTER_Y; angle = 0; hp = maxHp; }
    }
    record Contact(Engine.HitBoss boss, double entry, boolean absorbed) {
        Contact(Engine.HitBoss boss, double entry) { this(boss, entry, false); }
    }
    String id();
    Body body();
    Engine.HitBoss primaryBoss();
    default java.util.List<ArenaHazards.Source> hazards() { return java.util.List.of(); }
    default java.util.List<CombatTarget> createTargets(Engine e) { return java.util.List.of(new CombatTarget.Primary(e)); }
    default void separateTeleport(Engine e, Engine.Player p) { }
    default boolean pickupBlocked(Engine e, double x, double y) {
        return Math.abs(x-body().x) < 110 && Math.abs(y-body().y) < 160;
    }
    default void pause(Engine e, boolean clearShots) { }
    double maxHp(Engine e);
    void reset(Engine e);
    void clear(Engine e);
    boolean cinematic(Engine e);
    void advanceCutscene(Engine e);
    boolean vulnerable(Engine e);
    boolean defeated(Engine e);
    void step(Engine e);
    Contact contact(Engine e, Engine.Bullet shot, double nx, double ny);
    /** Ray width; custom encounters may retain point contact until they supply expanded geometry. */
    default Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double padding) { return contact(e, shot, nx, ny); }
    double damage(Engine e, Engine.HitBoss boss, double amount);
    // Fixed legacy wire slots. Encounters without those mechanics emit neutral records.
    default int arenaFrameBytes(Engine e, boolean snapshot) { return EncounterFrames.ARENA_BYTES; }
    default void attackFrame(Engine e, ByteBuffer out) { EncounterFrames.attack(out, body()); }
    default void flightFrame(Engine e, ByteBuffer out, boolean snapshot) { EncounterFrames.flight(out); }
    default void phaseFrame(Engine e, ByteBuffer out, boolean snapshot) { EncounterFrames.phase(out); }
    default int frameSectionId() { throw new IllegalStateException("Encounter section ID required"); }
    default int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 0; }
    default void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) { }
}
