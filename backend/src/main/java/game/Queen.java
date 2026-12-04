package game;

import java.nio.ByteBuffer;

final class Queen extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("QUEEN", 1, Engine.MAX_PLAYERS, Projectiles.QUEEN, Queen::new,
            ClassSettings::queenDamageMultiplier, ClassSettings::queenQCooldown, ClassSettings::queenECooldown);
    static final double SHIELD_RADIUS = 85;
    int brood, broodAt, shield, shieldHit;
    Queen() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) {
        brood = 1; broodAt = now + settings.broodTicks(); shield = 0; shieldHit = -100;
    }
    @Override void prepared(Engine e, Engine.Player p) { broodAt = e.motionTick + Upgrades.broodTicks(e, p); }
    @Override void step(Engine e, Engine.Player p) {
        if (e.motionTick >= broodAt) {
            brood = Math.min(Upgrades.broodCap(e, p), brood + 1);
            broodAt = e.motionTick + Upgrades.broodTicks(e, p);
        }
        if (e.motionTick >= eUntil) shield = 0;
    }
    @Override void hurt(Engine e, Engine.Player p, double actual) {
        brood = Math.max(0, brood - 1); broodAt = e.motionTick + Upgrades.broodTicks(e, p);
    }
    @Override void died(Engine e, Engine.Player p) { super.died(e, p); shield = 0; }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        qReady = e.motionTick + e.settings.classes().qTicks(kind); qUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.HOLD_FORMATION));
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        if (brood == 0) return;
        eReady = e.motionTick + e.settings.classes().eTicks(kind); eUntil = e.motionTick + 900;
        shield = (e.settings.classes().queenShieldCharges() + p.upgrades.count(Upgrades.Card.DENSE_SWARM)) * brood;
    }
    @Override void shoot(Engine e, Engine.Player p) {
        if (shield > 0) return;
        boolean focus = e.motionTick < qUntil;
        for (int i = 0; i < brood && e.projectileCount() < Engine.CAP; i++) {
            double x, y;
            if (focus) {
                double side = (i - (brood - 1) / 2.0) * 52;
                x = p.x + Math.cos(p.angle) * 50 - Math.sin(p.angle) * side;
                y = p.y + Math.sin(p.angle) * 50 + Math.cos(p.angle) * side;
            } else {
                double a = e.motionTick * Engine.DT * 2 + i * Math.PI * 2 / brood;
                x = p.x + Math.cos(a) * 65; y = p.y + Math.sin(a) * 65;
            }
            e.spawnOwned(p, x, y, Classes.damage(e, p) * Upgrades.value(e, p, Upgrades.Card.SELECT_BROOD)
                    * (focus ? Upgrades.value(e, p, Upgrades.Card.COORDINATED_FIRE) : 1));
        }
    }
    @Override boolean interceptArrow(Engine e, Engine.Player p, ArrowRain.Arrow a) {
        if (shield <= 0 || e.motionTick >= eUntil) return false;
        for (int n = 1; n < ArrowRain.NODES; n++) {
            if (ArrowRain.sweptQuad(a.oldX[n - 1] - p.beforeX, a.oldY[n - 1] - p.beforeY,
                    a.oldX[n] - p.beforeX, a.oldY[n] - p.beforeY, a.x[n] - p.x, a.y[n] - p.y,
                    a.x[n - 1] - p.x, a.y[n - 1] - p.y, Upgrades.value(e, p, Upgrades.Card.WIDE_SHIELD) + ArrowRain.RADIUS)) {
                return absorbDamage(e, p);
            }
        }
        return false;
    }
    @Override boolean absorbDamage(Engine e, Engine.Player p) {
        if (shield <= 0 || e.motionTick >= eUntil) return false;
        shield--; shieldHit = e.motionTick;
        if (shield == 0) eUntil = e.motionTick;
        return true;
    }
    @Override void resources(ByteBuffer out) { out.putInt(0).putInt(brood).putInt(shield); }
}
