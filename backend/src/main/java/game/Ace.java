package game;

import java.nio.ByteBuffer;

final class Ace extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("ACE", 0, Engine.MAX_PLAYERS, Projectiles.ACE, Ace::new,
            ClassSettings::aceDamageMultiplier, ClassSettings::aceQCooldown, ClassSettings::aceECooldown);
    int stacks, stackUntil, overloadStart;
    Ace() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) { stacks = stackUntil = overloadStart = 0; }
    boolean overload(Engine e) { return e.motionTick < eUntil; }
    private boolean afterburner(Engine e) { return e.motionTick < qUntil; }
    private void addInertia(Engine e, Engine.Player p) {
        stacks = Math.min(Upgrades.inertiaCap(e, p), stacks + 1); stackUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING));
    }
    @Override void step(Engine e, Engine.Player p) {
        if (overload(e)) { stacks = Upgrades.inertiaCap(e, p); stackUntil = eUntil + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING)); }
        else if (e.motionTick >= stackUntil) stacks = 0;
    }
    @Override void dash(Engine e, Engine.Player p) { addInertia(e, p); }
    @Override void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, double actual) {
        if (shot.definition.hitBehavior() != Projectiles.HitBehavior.INERTIA) return;
        addInertia(e, p);
        if (overload(e)) eUntil = Math.min(overloadStart + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.RED_ZONE)), eUntil + 12);
    }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        qReady = e.motionTick + e.settings.classes().qTicks(kind); qUntil = e.motionTick + 240 + 60 * p.upgrades.count(Upgrades.Card.EXTRA_TANK);
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        eReady = e.motionTick + Math.max(1, (int)Math.round(p.upgrades.reduced(Upgrades.Card.OVERCLOCKED_REACTOR, e.settings.classes().aceECooldown(), .8) * 60)); overloadStart = e.motionTick;
        eUntil = e.motionTick + 240; stacks = Upgrades.inertiaCap(e, p); stackUntil = eUntil + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COASTING));
    }
    @Override double speed(Engine e, Engine.Player p) { return afterburner(e) ? 1 + Upgrades.value(e, p, Upgrades.Card.AFTERBURN_THRUST) / 100 : 1; }
    @Override double dashCost(Engine e, Engine.Player p) { return afterburner(e) ? .5 : 1; }
    @Override double regen(Engine e, Engine.Player p) { return afterburner(e) ? 1.5 : 1; }
    @Override double rate(Engine e, Engine.Player p) {
        return (1 + .08 * stacks) * (overload(e) ? e.settings.classes().aceOverloadRate() : 1);
    }
    @Override double damage(Engine e, Engine.Player p) {
        return 1 + Upgrades.value(e, p, Upgrades.Card.IMPACT_INERTIA) / 100 * stacks;
    }
    @Override void resources(ByteBuffer out) { out.putInt(stacks).putInt(0).putInt(0); }
}
