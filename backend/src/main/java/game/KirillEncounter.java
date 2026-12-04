package game;

import java.nio.ByteBuffer;

final class KirillEncounter implements BossEncounter {
    private final Body body = new Body();
    final Kirill kirill = new Kirill();
    private final java.util.List<ArenaHazards.Source> sources = java.util.List.of(kirill.hazards);
    private double oldX, oldY;
    public Body body() { return body; }
    public java.util.List<ArenaHazards.Source> hazards() { return sources; }
    public String id() { return "KIRILL"; }
    public Engine.HitBoss primaryBoss() { return Engine.HitBoss.KIRILL; }
    public java.util.List<CombatTarget> createTargets(Engine e) {
        return java.util.List.of(new CombatTarget.Primary(e) {
            double radiusX() { return e.settings.kirill().bodyRadiusX(); }
            double radiusY() { return e.settings.kirill().bodyRadiusY(); }
            void interruptAttacks(Engine engine, int now) { kirill.interrupt(engine, now); }
        });
    }
    public void separateTeleport(Engine e, Engine.Player p) { Kirill.separateFromBody(e, p, e.body().x, e.body().y); }
    public double maxHp(Engine e) { return e.combat().kirillHp(); }
    public void reset(Engine e) { kirill.reset(); }
    public void clear(Engine e) { kirill.reset(); }
    public boolean cinematic(Engine e) { return kirill.phase == Kirill.Phase.TRANSFORMATION; }
    public void advanceCutscene(Engine e) { kirill.advanceCutscene(e); }
    public boolean vulnerable(Engine e) { return e.body().hp > 0; }
    public boolean defeated(Engine e) { return e.body().hp <= 0 && kirill.phase == Kirill.Phase.FINAL; }
    public void step(Engine e) { oldX = body.x; oldY = body.y; kirill.step(e, oldX, oldY); }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny) {
        return contact(e, shot, nx, ny, 0);
    }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double padding) {
        double entry = e.body().hp <= 0 ? Double.POSITIVE_INFINITY
                : Kirill.entry(e.settings.kirill(), shot.x, shot.y, nx, ny, oldX, oldY, e.body().x, e.body().y, padding);
        if (kirill.phase == Kirill.Phase.FINAL && kirill.hazards.hitCoconut(e, shot.x, shot.y, nx, ny, entry, padding))
            return new Contact(primaryBoss(), 0, true);
        return new Contact(primaryBoss(), entry);
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double damage = Math.min(e.body().hp, Engine.round(amount));
        e.body().hp = Engine.round(e.body().hp - damage);
        if (e.body().hp <= 0 && kirill.phase != Kirill.Phase.FINAL) {
            kirill.transform(e);
            e.beginCutscene(true);
        }
        return damage;
    }
    public int frameSectionId() { return FrameSections.KIRILL; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return kirill.frameBytes(actors, snapshot, scale); }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) { kirill.frame(e, out, actors, snapshot, scale); }
}
