package game;

import java.nio.ByteBuffer;

/** Simulation-thread callbacks and allocation-free modifiers for one player's class. */
abstract class FlyClass {
    final ClassDefinition kind;
    int qReady, eReady, qUntil, eUntil;

    FlyClass(ClassDefinition kind) { this.kind = kind; }
    final void reset(ClassSettings settings, int now) {
        qReady = eReady = qUntil = eUntil = 0;
        resetState(settings, now);
    }
    final void reset(Engine e, Engine.Player p) { reset(e.settings.classes(), e.motionTick); prepared(e, p); }
    void prepared(Engine e, Engine.Player p) { }
    void resetState(ClassSettings settings, int now) { }
    void step(Engine e, Engine.Player p) { }
    void dash(Engine e, Engine.Player p) { }
    void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, long life, double actual) { }
    boolean damageImmune(Engine e) { return false; }
    double receivedDamageMultiplier(Engine e, Engine.Player p) { return 1; }
    boolean surviveLethal(Engine e, Engine.Player p) { return false; }
    // Called after positive rounded HP loss, including lethal damage, before death cleanup.
    void hurt(Engine e, Engine.Player p, double actual) { }
    // Called after the owner's shot and Ghost duration reduction.
    void shoot(Engine e, Engine.Player p) { }
    boolean autoFire(Engine e, Engine.Player p) { return false; }
    void autoShoot(Engine e, Engine.Player p) { }
    boolean weapon(Engine e, Engine.Player p) {
        int before = e.bullets.size(); e.spawnOwned(p, p.x, p.y, Classes.damage(e, p)); return e.bullets.size() > before;
    }
    void aimWeapon(Engine e, Engine.Player p) { }
    int bounces(Engine.Player p) { return 0; }
    void castQ(Engine e, Engine.Player p, double x, double y) { }
    void castE(Engine e, Engine.Player p, double x, double y) { }
    void died(Engine e, Engine.Player p) { qUntil = eUntil = 0; }
    void clearDeployables() { }
    void memberLost(Engine e, int id) { }
    void flushReactions(Engine e, Engine.Player p) { }

    double projectileBossHpFraction(Engine e, Engine.Player p) { return 0; }
    double projectileFrostDamage(Engine e, Engine.Player p) { return 0; }
    int projectileFrostTicks(Engine e, Engine.Player p) { return 60; }
    double speed(Engine e, Engine.Player p) { return 1; }
    double dashCost(Engine e, Engine.Player p) { return 1; }
    double regen(Engine e, Engine.Player p) { return 1; }
    double rate(Engine e, Engine.Player p) { return 1; }
    double autoRate(Engine e, Engine.Player p) { return rate(e, p); }
    double damage(Engine e, Engine.Player p) { return 1; }
    double bossDamage(Engine e, Engine.Player p, CombatTarget target) { return 1; }
    double incomingDamage(Engine e, Engine.Player p, CombatTarget target) { return 1; }
    void dealtDamage(Engine e, Engine.Player p, int owner, double actual) { }
    boolean canCollectHeart(Engine e, Engine.Player p) { return p.hp < Upgrades.maxHp(e, p); }
    void heart(Engine e, Engine.Player p) { Classes.heal(e, p, 1); }
    Projectiles.Definition projectile(Engine e, Engine.Player p) { return kind.projectile(); }
    // Overlapping zones use the strongest modifier, preserving non-stacking Icy Mist.
    double targetScale(Engine e, Engine.Player p, CombatTarget target) { return 1; }

    final void frame(ByteBuffer out) {
        resources(out);
        out.putInt(qReady).putInt(eReady).putInt(qUntil).putInt(eUntil);
        area(out);
    }
    void resources(ByteBuffer out) { out.putInt(0).putInt(0).putInt(0); }
    void area(ByteBuffer out) { out.putFloat(0).putFloat(0).putInt(0); }
}
