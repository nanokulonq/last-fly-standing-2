package game;

import java.nio.ByteBuffer;

final class Cryo extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("CRYO", 2, 1, Projectiles.ICE, Cryo::new,
            ClassSettings::cryoDamageMultiplier, ClassSettings::cryoQCooldown, ClassSettings::cryoECooldown);
    static final double MIST_RADIUS = 155;
    int mistUntil;
    double mistX, mistY;
    private final CombatTargets.DamageBatch freezeDamage = new CombatTargets.DamageBatch();
    Cryo() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) { mistUntil = 0; mistX = mistY = 0; freezeDamage.clear(); }
    @Override void died(Engine e, Engine.Player p) { super.died(e, p); mistUntil = 0; }
    static void frostHit(Engine e, CombatTarget target) {
        if (target == null) return;
        CombatTarget.Effects f = target.effects;
        f.stacks = Math.min(e.settings.classes().cryoMaxStacks(), f.stacks + 1); f.meltInterval = 60; f.meltAt = e.motionTick + 60;
    }
    @Override double projectileFrostDamage(Engine e, Engine.Player p) { return .01 * p.upgrades.count(Upgrades.Card.BITTER_COLD); }
    @Override double bossDamage(Engine e, Engine.Player p, CombatTarget target) {
        return target == null ? 1 : 1 + projectileFrostDamage(e, p) * target.effects.stacks;
    }
    @Override int projectileFrostTicks(Engine e, Engine.Player p) { return Upgrades.frostTicks(p); }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        qReady = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.COLD_FRONT)); qUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.DENSE_MIST));
        mistX = Engine.clamp(x, 0, ArenaBounds.WIDTH); mistY = Engine.clamp(y, 0, ArenaBounds.HEIGHT); mistUntil = qUntil;
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        boolean affected = false;
        for (CombatTarget target : e.targets.all()) if (target.eligible() && target.effects.stacks > 0) {
            CombatTarget.Effects f = target.effects;
            freezeDamage.add(target, Engine.round(target.maxHp() * Upgrades.value(e, p, Upgrades.Card.DEEP_CHILL) / 100 * f.stacks * (1 + projectileFrostDamage(e, p) * f.stacks)));
            target.freeze(e.motionTick, Math.min(1, f.stacks * .1), e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.PERMAFROST)));
            f.stacks = 0;
            affected = true;
        }
        if (!affected) return;
        eReady = e.motionTick + e.settings.classes().eTicks(kind); eUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.PERMAFROST));
        e.targets.flushInterruptions();
        freezeDamage.apply(e, -p.id, Projectiles.ICE.styleId(), p.id);
        e.checkWaveClear();
    }
    @Override double targetScale(Engine e, Engine.Player p, CombatTarget target) {
        return e.motionTick < mistUntil && target.touches(mistX, mistY, Upgrades.mistRadius(p)) ? .5 : 1;
    }
    @Override void area(ByteBuffer out) { out.putFloat((float)mistX).putFloat((float)mistY).putInt(mistUntil); }
}
