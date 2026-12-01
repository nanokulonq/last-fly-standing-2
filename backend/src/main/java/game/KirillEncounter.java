package game;

import java.nio.ByteBuffer;

final class KirillEncounter implements BossEncounter {
    public String id() { return "KIRILL"; }
    public Engine.HitBoss primaryBoss() { return Engine.HitBoss.KIRILL; }
    public java.util.List<CombatTarget> createTargets(Engine e) {
        return java.util.List.of(new CombatTarget.Primary(e) {
            double radiusX() { return e.settings.kirill().bodyRadiusX(); }
            double radiusY() { return e.settings.kirill().bodyRadiusY(); }
        });
    }
    public void separateTeleport(Engine e, Engine.Player p) { Kirill.separateFromBody(e, p, e.bossX, e.bossY); }
    public double maxHp(Engine e) { return e.combat().kirillHp(); }
    public void reset(Engine e) { e.kirill.reset(); }
    public void clear(Engine e) { e.kirill.reset(); }
    public boolean cinematic(Engine e) { return e.kirill.phase == Kirill.Phase.TRANSFORMATION; }
    public void advanceCutscene(Engine e) { e.kirill.advanceCutscene(e); }
    public boolean vulnerable(Engine e) { return e.bossHp > 0; }
    public boolean defeated(Engine e) { return e.bossHp <= 0 && e.kirill.phase == Kirill.Phase.FINAL; }
    public void step(Engine e, double oldX, double oldY, double oldBrunoX) { e.kirill.step(e, oldX, oldY); }
    public Contact contact(Engine e, Engine.Bullet shot, double nx, double ny, double oldX, double oldY, double oldBrunoX) {
        double entry = e.bossHp <= 0 ? Double.POSITIVE_INFINITY
                : Kirill.entry(e.settings.kirill(), shot.x, shot.y, nx, ny, oldX, oldY, e.bossX, e.bossY, 0);
        if (e.kirill.phase == Kirill.Phase.FINAL && e.kirill.hazards.hitCoconut(e, shot.x, shot.y, nx, ny, entry))
            return new Contact(primaryBoss(), 0, true);
        return new Contact(primaryBoss(), entry);
    }
    public double damage(Engine e, Engine.HitBoss boss, double amount) {
        if (boss != primaryBoss() || !vulnerable(e)) return 0;
        double damage = Math.min(e.bossHp, Engine.round(amount));
        e.bossHp = Engine.round(e.bossHp - damage);
        if (e.bossHp <= 0 && e.kirill.phase != Kirill.Phase.FINAL) {
            e.kirill.transform(e);
            e.beginCutscene(true);
        }
        return damage;
    }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return e.kirill.frameBytes(actors, snapshot, scale); }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) { e.kirill.frame(e, out, actors, snapshot, scale); }
}
