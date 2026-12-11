package game;

import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Per-player capacitor, instantaneous Blink and bounded deferred reactions. */
final class Volt extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("VOLT", 3, Engine.MAX_PLAYERS, Projectiles.VOLT, Volt::new,
            ClassSettings::voltDamageMultiplier, ClassSettings::voltQCooldown, ClassSettings::voltECooldown);
    static final int MAGIC = 0x564c5431, EFFECT_LIMIT = 128;
    record Effect(int owner, int kind, int tick, double x, double y, double fromX, double fromY, double radius) { }
    int stacks, blinkSerial;
    final VoltWeapon weapon = new VoltWeapon();
    final CombatTargets.DamageBatch reactiveDamage = new CombatTargets.DamageBatch();
    private final CombatTargets.DamageBatch blinkDamage = new CombatTargets.DamageBatch();
    boolean dischargeClearPending;
    double dischargeX, dischargeY, dischargeRadius;
    Volt() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) {
        stacks = blinkSerial = 0; reactiveDamage.clear(); blinkDamage.clear();
        dischargeClearPending = false; dischargeX = dischargeY = dischargeRadius = 0;
        weapon.reset();
    }
    boolean overvoltage(Engine e) { return e.motionTick < eUntil; }
    boolean charged(Engine e) { return stacks >= e.settings.classes().voltMaxCharges(); }
    @Override void step(Engine e, Engine.Player p) {
        if (overvoltage(e)) stacks = e.settings.classes().voltMaxCharges();
        if (charged(e)) e.statistics.voltFull(p.id);
        if (!p.fire || p.stunned(e.motionTick)) weapon.until = 0;
    }
    @Override void dash(Engine e, Engine.Player p) {
        int before = stacks;
        stacks = Math.min(e.settings.classes().voltMaxCharges(), stacks + e.settings.classes().voltDashCharges());
        e.statistics.voltCharges(p.id, stacks - before);
        if (p.equipped == MetaProgress.Node.BREAKDOWN || p.equipped == MetaProgress.Node.STATIC_FIELD && stacks > before)
            dashPulse(e, p, p.equipped == MetaProgress.Node.BREAKDOWN);
    }
    private void dashPulse(Engine e, Engine.Player p, boolean stun) {
        effect(e, p, stun ? 4 : 3, p.x, p.y);
        double radius = Upgrades.dischargeRadius(e, p);
        double damage = Upgrades.value(e, p, Upgrades.Card.STATIC_POWER);
        for (CombatTarget target : e.targets.all()) if (target.eligible() && target.touches(p.x, p.y, radius)) {
            if (stun) target.stun(e.motionTick, e.motionTick + KirillSettings.ticks(Upgrades.dischargeStun(e, p)));
            if (damage > 0) blinkDamage.add(target, damage);
        }
        clearHazards(e, p.x, p.y, radius);
        e.targets.flushInterruptions();
        blinkDamage.apply(e, -p.id, Projectiles.VOLT.styleId(), p.id);
    }
    @Override boolean weapon(Engine e, Engine.Player p) { return VoltWeapon.active(p) || super.weapon(e, p); }
    @Override void aimWeapon(Engine e, Engine.Player p) { weapon.step(e, p, this); }
    @Override void died(Engine e, Engine.Player p) { super.died(e, p); weapon.reset(); }
    private double chargeMultiplier(Engine e, double fullMultiplier) {
        double fraction = (double) stacks / e.settings.classes().voltMaxCharges();
        return 1 + (fullMultiplier - 1) * fraction;
    }
    @Override double rate(Engine e, Engine.Player p) { return chargeMultiplier(e, Upgrades.voltChargedRate(e, p)); }
    @Override double damage(Engine e, Engine.Player p) {
        return chargeMultiplier(e, Upgrades.value(e, p, Upgrades.Card.HIGH_VOLTAGE));
    }
    /** Lightning has no cadence, so full charge folds the fire-rate multiplier into its damage. */
    double lightningDamage(Engine e, Engine.Player p) {
        return chargeMultiplier(e, Upgrades.value(e, p, Upgrades.Card.HIGH_VOLTAGE) * Upgrades.voltChargedRate(e, p));
    }
    @Override Projectiles.Definition projectile(Engine e, Engine.Player p) { return charged(e) ? Projectiles.EMPOWERED_VOLT : kind.projectile(); }
    @Override void resources(ByteBuffer out) { out.putInt(stacks).putInt(0).putInt(0); }
    @Override void hurt(Engine e, Engine.Player p, double actual) {
        if (stacks < e.settings.classes().voltDischargeCost()) return;
        if (!overvoltage(e)) stacks -= e.settings.classes().voltDischargeCost();
        discharge(e, p, 0, p.x, p.y);
    }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        ClassSettings settings = e.settings.classes(); int now = e.motionTick;
        double fromX = p.x, fromY = p.y;
        p.x = p.beforeX = Engine.clamp(x, Engine.PLAYER_RADIUS, ArenaBounds.WIDTH - Engine.PLAYER_RADIUS);
        p.y = p.beforeY = Engine.clamp(y, Engine.PLAYER_RADIUS, ArenaBounds.HEIGHT - Engine.PLAYER_RADIUS);
        p.dashUntil = now; p.dashRequested = false; p.pullUntil = now; Engine.clearDisplacement(p);
        e.encounter.separateTeleport(e, p);
        p.beforeX = p.x; p.beforeY = p.y;
        blinkSerial++;
        qReady = now + Upgrades.ticks(Upgrades.voltBlinkCooldown(e, p, overvoltage(e)));
        discharge(e, p, 1, fromX, fromY);
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        ClassSettings settings = e.settings.classes(); int now = e.motionTick;
        stacks = settings.voltMaxCharges(); eUntil = now + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.STABLE_OVERLOAD));
        eReady = now + settings.eTicks(kind);
        qReady = Math.min(qReady, now + Upgrades.ticks(Upgrades.voltBlinkCooldown(e, p, true)));
        effect(e, p, 2, p.x, p.y);
    }
    private void effect(Engine e, Engine.Player p, int kind, double fromX, double fromY) {
        if (e.classes.volt.effects.size() < EFFECT_LIMIT) e.classes.volt.effects.add(new Effect(p.id, kind, e.tick, p.x, p.y, fromX, fromY, Upgrades.dischargeRadius(e, p)));
    }
    void discharge(Engine e, Engine.Player p, int kind, double fromX, double fromY) {
        effect(e, p, kind, fromX, fromY);
        ClassSettings settings = e.settings.classes();
        if (kind == 0) {
            // Coalesce hits at this actor's position until the current collision traversal ends.
            dischargeClearPending = true;
            dischargeX = p.x; dischargeY = p.y; dischargeRadius = Upgrades.dischargeRadius(e, p);
        } else clearHazards(e, p.x, p.y, Upgrades.dischargeRadius(e, p));
        int until = e.motionTick + KirillSettings.ticks(Upgrades.dischargeStun(e, p));
        double damage = Engine.round(Upgrades.dischargeDamage(e, p));
        for (CombatTarget target : e.targets.all()) if (target.eligible() && target.touches(p.x, p.y, Upgrades.dischargeRadius(e, p))) {
            target.stun(e.motionTick, until);
            // Phase cleanup must wait until the collision traversal delivering reactive hits ends.
            if (damage > 0) (kind == 0 ? reactiveDamage : blinkDamage).add(target, damage);
        }
        if (kind != 0) {
            e.targets.flushInterruptions();
            blinkDamage.apply(e, -p.id, Projectiles.VOLT.styleId(), p.id);
        }
        // The enclosing simulation step resolves defeat/wave clear after reactive damage.
        if (kind == 1) e.checkWaveClear();
    }
    private static void clearHazards(Engine e, double x, double y, double radius) {
        e.hazards.affectArea(e, x, y, radius, ArenaHazards.RemovalCause.DISCHARGE);
    }
    @Override void flushReactions(Engine e, Engine.Player p) {
        if (dischargeClearPending) {
            dischargeClearPending = false;
            clearHazards(e, dischargeX, dischargeY, dischargeRadius);
        }
        reactiveDamage.apply(e, -p.id, Projectiles.VOLT.styleId(), p.id);
    }
    /** Room-owned bounded decoration and legacy wire adapter, containing no player kit state. */
    static final class Events {
        final ArrayList<Effect> effects = new ArrayList<>();
        void clearEvents() { effects.clear(); }
        private boolean present(Engine e, boolean snapshot) {
            return e.targets.all().stream().anyMatch(target -> e.motionTick < target.effects.stunUntil) || !snapshot && !effects.isEmpty()
                    || e.players.values().stream().anyMatch(p -> p.inRound && p.kit instanceof Volt);
        }
        int frameBytes(Engine e, boolean snapshot) {
            if (!present(e, snapshot)) return 0;
            int actors = (int)e.players.values().stream().filter(p -> p.inRound && p.kit instanceof Volt).count();
            return 20 + actors * 8 + (snapshot ? 0 : effects.size() * 32);
        }
        void frame(Engine e, ByteBuffer out, boolean snapshot) {
            if (!present(e, snapshot)) return;
            int actors = (int)e.players.values().stream().filter(p -> p.inRound && p.kit instanceof Volt).count();
            out.putInt(MAGIC).putInt(e.targets.stunUntil(e.targets.primary())).putInt(e.targets.stunUntil(e.targets.get(Engine.HitBoss.BRUNO))).putInt(actors);
            for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Volt) out.putInt(p.id).putInt(((Volt)p.kit).blinkSerial);
            out.putInt(snapshot ? 0 : effects.size());
            if (!snapshot) for (Effect event : effects) out.putInt(event.owner).putInt(event.kind).putInt(event.tick)
                    .putFloat((float)event.x).putFloat((float)event.y).putFloat((float)event.fromX).putFloat((float)event.fromY).putFloat((float)event.radius);
        }
    }
}
