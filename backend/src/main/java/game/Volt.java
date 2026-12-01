package game;

import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Authoritative capacitor, instantaneous blink, and independent boss stuns. */
final class Volt {
    static final int MAGIC = 0x564c5431, EFFECT_LIMIT = 128;
    record Effect(int owner, int kind, int tick, double x, double y, double fromX, double fromY, double radius) { }
    final ArrayList<Effect> effects = new ArrayList<>();
    private final CombatTargets.DamageBatch blinkDamage = new CombatTargets.DamageBatch();

    static boolean overvoltage(Engine e, Engine.Player p) { return p.kit.kind == Classes.Kind.VOLT && e.motionTick < p.kit.eUntil; }
    static boolean charged(Engine e, Engine.Player p) { return p.kit.kind == Classes.Kind.VOLT && p.kit.stacks >= e.settings.classes().voltMaxCharges(); }
    void clearEvents() { effects.clear(); }

    void hurt(Engine e, Engine.Player p) {
        if (p.kit.kind != Classes.Kind.VOLT || p.kit.stacks < e.settings.classes().voltDischargeCost()) return;
        if (!overvoltage(e, p)) p.kit.stacks -= e.settings.classes().voltDischargeCost();
        discharge(e, p, 0, p.x, p.y);
    }
    void cast(Engine e, Engine.Player p, String slot, double x, double y) {
        ClassSettings settings = e.settings.classes(); int now = e.motionTick;
        if (slot.equals("Q") && now >= p.kit.qReady) {
            double fromX = p.x, fromY = p.y;
            p.x = p.beforeX = Engine.clamp(x, Engine.PLAYER_RADIUS, 1920 - Engine.PLAYER_RADIUS);
            p.y = p.beforeY = Engine.clamp(y, Engine.PLAYER_RADIUS, 1080 - Engine.PLAYER_RADIUS);
            p.dashUntil = now; p.dashRequested = false; p.pullUntil = now; Engine.clearDisplacement(p);
            e.encounter.separateTeleport(e, p);
            p.beforeX = p.x; p.beforeY = p.y; // Never sweep the teleport's path for contact damage.
            p.kit.blinkSerial++;
            p.kit.qReady = now + KirillSettings.ticks(overvoltage(e, p) ? Math.min(settings.voltQCooldown(), settings.voltOvervoltageQCooldown()) : settings.voltQCooldown());
            discharge(e, p, 1, fromX, fromY);
        } else if (slot.equals("E") && now >= p.kit.eReady) {
            p.kit.stacks = settings.voltMaxCharges();
            p.kit.eUntil = now + KirillSettings.ticks(settings.voltEDuration());
            p.kit.eReady = now + settings.eTicks(Classes.Kind.VOLT);
            p.kit.qReady = Math.min(p.kit.qReady, now + KirillSettings.ticks(settings.voltOvervoltageQCooldown()));
            effect(e, p, 2, p.x, p.y);
        }
    }
    private void effect(Engine e, Engine.Player p, int kind, double fromX, double fromY) {
        if (effects.size() < EFFECT_LIMIT) effects.add(new Effect(p.id, kind, e.tick, p.x, p.y, fromX, fromY, e.settings.classes().voltDischargeRadius()));
    }
    void discharge(Engine e, Engine.Player p, int kind, double fromX, double fromY) {
        effect(e, p, kind, fromX, fromY);
        ClassSettings settings = e.settings.classes();
        if (kind == 0) {
            // Coalesce hits at this actor's position until the current collision traversal ends.
            p.kit.dischargeClearPending = true;
            p.kit.dischargeX = p.x; p.kit.dischargeY = p.y; p.kit.dischargeRadius = settings.voltDischargeRadius();
        } else clearHazards(e, p.x, p.y, settings.voltDischargeRadius());
        int until = e.motionTick + KirillSettings.ticks(settings.voltDischargeStunDuration());
        double damage = Engine.round(settings.voltDischargeDamage());
        for (CombatTarget target : e.targets.all()) if (target.eligible() && target.touches(p.x, p.y, settings.voltDischargeRadius())) {
            target.effects.stunUntil = Math.max(target.effects.stunUntil, until);
            // Phase cleanup must wait until the collision traversal delivering reactive hits ends.
            if (damage > 0) (kind == 0 ? p.kit.reactiveDamage : blinkDamage).add(target, damage);
        }
        if (kind != 0) blinkDamage.apply(e, -p.id, Projectiles.VOLT.styleId(), p.id);
        // The enclosing simulation step resolves defeat/wave clear after reactive damage.
        if (kind == 1) e.checkWaveClear();
    }
    private static void clearHazards(Engine e, double x, double y, double radius) {
        e.hazards.affectArea(e, x, y, radius, ArenaHazards.RemovalCause.DISCHARGE);
    }
    void flushReactions(Engine e) {
        for (Engine.Player p : e.players.values()) {
            if (p.kit.dischargeClearPending) {
                p.kit.dischargeClearPending = false;
                clearHazards(e, p.kit.dischargeX, p.kit.dischargeY, p.kit.dischargeRadius);
            }
            p.kit.reactiveDamage.apply(e, -p.id, Projectiles.VOLT.styleId(), p.id);
        }
    }
    private boolean present(Engine e, boolean snapshot) {
        return e.targets.all().stream().anyMatch(target -> target.effects.stunned(e.motionTick)) || !snapshot && !effects.isEmpty()
                || e.players.values().stream().anyMatch(p -> p.inRound && p.kit.kind == Classes.Kind.VOLT);
    }
    int frameBytes(Engine e, boolean snapshot) {
        if (!present(e, snapshot)) return 0;
        int actors = (int)e.players.values().stream().filter(p -> p.inRound && p.kit.kind == Classes.Kind.VOLT).count();
        return 20 + actors * 8 + (snapshot ? 0 : effects.size() * 32);
    }
    void frame(Engine e, ByteBuffer out, boolean snapshot) {
        if (!present(e, snapshot)) return;
        int actors = (int)e.players.values().stream().filter(p -> p.inRound && p.kit.kind == Classes.Kind.VOLT).count();
        out.putInt(MAGIC).putInt(e.targets.stunUntil(e.targets.primary())).putInt(e.targets.stunUntil(e.targets.get(Engine.HitBoss.BRUNO))).putInt(actors);
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit.kind == Classes.Kind.VOLT) out.putInt(p.id).putInt(p.kit.blinkSerial);
        out.putInt(snapshot ? 0 : effects.size());
        if (!snapshot) for (Effect event : effects) out.putInt(event.owner).putInt(event.kind).putInt(event.tick)
                .putFloat((float)event.x).putFloat((float)event.y).putFloat((float)event.fromX).putFloat((float)event.fromY).putFloat((float)event.radius);
    }
}
