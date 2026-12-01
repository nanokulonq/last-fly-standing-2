package game;

import java.nio.ByteBuffer;

final class Ace extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("ACE", 0, 8, Projectiles.ACE, Ace::new,
            ClassSettings::aceDamageMultiplier, ClassSettings::aceQCooldown, ClassSettings::aceECooldown);
    int stacks, stackUntil, overloadStart;
    Ace() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) { stacks = stackUntil = overloadStart = 0; }
    boolean overload(Engine e) { return e.motionTick < eUntil; }
    private boolean afterburner(Engine e) { return e.motionTick < qUntil; }
    private void addInertia(Engine e) {
        stacks = Math.min(e.settings.classes().aceMaxStacks(), stacks + 1); stackUntil = e.motionTick + 90;
    }
    @Override void step(Engine e, Engine.Player p) {
        if (overload(e)) { stacks = e.settings.classes().aceMaxStacks(); stackUntil = eUntil + 90; }
        else if (e.motionTick >= stackUntil) stacks = 0;
    }
    @Override void dash(Engine e, Engine.Player p) { addInertia(e); }
    @Override void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, double actual) {
        if (shot.definition.hitBehavior() != Projectiles.HitBehavior.INERTIA) return;
        addInertia(e);
        if (overload(e)) eUntil = Math.min(overloadStart + 480, eUntil + 12);
    }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        qReady = e.motionTick + e.settings.classes().qTicks(kind); qUntil = e.motionTick + 240;
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        eReady = e.motionTick + e.settings.classes().eTicks(kind); overloadStart = e.motionTick;
        eUntil = e.motionTick + 240; stacks = e.settings.classes().aceMaxStacks(); stackUntil = eUntil + 90;
    }
    @Override double speed(Engine e, Engine.Player p) { return afterburner(e) ? 1.6 : 1; }
    @Override double dashCost(Engine e, Engine.Player p) { return afterburner(e) ? .5 : 1; }
    @Override double regen(Engine e, Engine.Player p) { return afterburner(e) ? 1.5 : 1; }
    @Override double rate(Engine e, Engine.Player p) {
        return (1 + .08 * stacks) * (overload(e) ? e.settings.classes().aceOverloadRate() : 1);
    }
    @Override double damage(Engine e, Engine.Player p) {
        return 1 + e.settings.classes().aceStackDamagePercent() / 100 * stacks;
    }
    @Override void resources(ByteBuffer out) { out.putInt(stacks).putInt(0).putInt(0); }
}
