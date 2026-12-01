package game;

import java.nio.ByteBuffer;

/** Stateless encounter rules; all per-room state belongs to the engine. */
interface BossEncounter {
    record Contact(Engine.HitBoss boss, double entry, boolean absorbed) {
        Contact(Engine.HitBoss boss, double entry) { this(boss, entry, false); }
    }
    String id();
    Engine.HitBoss primaryBoss();
    default java.util.List<CombatTarget> createTargets(Engine e) { return java.util.List.of(new CombatTarget.Primary(e)); }
    default void separateTeleport(Engine e, Engine.Player p) { }
    default double maxHp(Engine e) { return e.combat().timurHp(); }
    void reset(Engine e);
    void clear(Engine e);
    boolean cinematic(Engine e);
    void advanceCutscene(Engine e);
    boolean vulnerable(Engine e);
    boolean defeated(Engine e);
    void step(Engine e, double oldX, double oldY, double oldBrunoX);
    Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double oldX, double oldY, double oldBrunoX);
    double damage(Engine e, Engine.HitBoss boss, double amount);
    default int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return 0; }
    default void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) { }
}
