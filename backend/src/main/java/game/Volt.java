package game;

import java.nio.ByteBuffer;
import java.util.ArrayList;

/** Authoritative capacitor, instantaneous blink, and independent boss stuns. */
final class Volt {
    static final int MAGIC = 0x564c5431, EMPOWERED_STYLE = 4, EFFECT_LIMIT = 128;
    record Effect(int owner, int kind, int tick, double x, double y, double fromX, double fromY, double radius) { }
    final ArrayList<Effect> effects = new ArrayList<>();
    int primaryStunUntil, brunoStunUntil;

    static boolean overvoltage(Engine e, Engine.Player p) { return p.kit.kind == Classes.Kind.VOLT && e.motionTick < p.kit.eUntil; }
    static boolean charged(Engine e, Engine.Player p) { return p.kit.kind == Classes.Kind.VOLT && p.kit.stacks >= e.settings.classes().voltMaxCharges(); }
    boolean stunned(Engine e, boolean gem) { return e.motionTick < (gem ? brunoStunUntil : primaryStunUntil); }
    void clearStuns() { primaryStunUntil = brunoStunUntil = 0; }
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
            if (e.kirillRound()) Kirill.separateFromBody(e, p, e.bossX, e.bossY);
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
    private static boolean touches(double x, double y, double bx, double by, double rx, double ry, double radius) {
        double dx = Math.max(0, Math.abs(x - bx) - rx), dy = Math.max(0, Math.abs(y - by) - ry);
        return dx * dx + dy * dy <= radius * radius;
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
        double rx = e.kirillRound() ? e.settings.kirill().bodyRadiusX() : 53;
        double ry = e.kirillRound() ? e.settings.kirill().bodyRadiusY() : 105;
        boolean primary = e.primaryVulnerable() && touches(p.x, p.y, e.bossX, e.bossY, rx, ry, settings.voltDischargeRadius());
        boolean gem = !e.kirillRound() && e.bruno.active() && touches(p.x, p.y, e.bruno.x, Bruno.Y, 70, 53, settings.voltDischargeRadius());
        if (primary) primaryStunUntil = Math.max(primaryStunUntil, until);
        if (gem) brunoStunUntil = Math.max(brunoStunUntil, until);
        double damage = Engine.round(settings.voltDischargeDamage());
        if (damage > 0) {
            if (kind == 0) {
                // Boss phase changes may clear the hazard list currently delivering this hit.
                if (primary) p.kit.reactivePrimaryDamage += damage;
                if (gem) p.kit.reactiveBrunoDamage += damage;
            } else {
                if (primary) e.damageBoss(e.primaryBoss(), damage, -p.id, e.bossX, e.bossY, 0, Classes.Kind.VOLT.ordinal(), p.id);
                if (gem && !e.cinematic()) e.damageBoss(Engine.HitBoss.BRUNO, damage, -p.id, e.bruno.x, Bruno.Y, 0, Classes.Kind.VOLT.ordinal(), p.id);
            }
        }
        // The enclosing simulation step resolves defeat/wave clear after reactive damage.
        if (kind == 1) e.checkWaveClear();
    }
    private static void clearHazards(Engine e, double x, double y, double radius) {
        e.rain.clearNear(x, y, radius);
        e.turnstiles.clearNear(x, y, radius);
        e.kirill.hazards.clearNear(x, y, radius, true);
        e.clearEnemyProjectiles(x, y, radius);
    }
    void flushReactions(Engine e) {
        for (Engine.Player p : e.players.values()) {
            if (p.kit.dischargeClearPending) {
                p.kit.dischargeClearPending = false;
                clearHazards(e, p.kit.dischargeX, p.kit.dischargeY, p.kit.dischargeRadius);
            }
            double primary = p.kit.reactivePrimaryDamage, gem = p.kit.reactiveBrunoDamage;
            p.kit.reactivePrimaryDamage = p.kit.reactiveBrunoDamage = 0;
            if (primary > 0 && !e.cinematic()) e.damageBoss(e.primaryBoss(), primary, -p.id, e.bossX, e.bossY, 0, Classes.Kind.VOLT.ordinal(), p.id);
            if (gem > 0 && !e.cinematic()) e.damageBoss(Engine.HitBoss.BRUNO, gem, -p.id, e.bruno.x, Bruno.Y, 0, Classes.Kind.VOLT.ordinal(), p.id);
        }
    }
    private boolean present(Engine e, boolean snapshot) {
        return primaryStunUntil > e.motionTick || brunoStunUntil > e.motionTick || !snapshot && !effects.isEmpty()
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
        out.putInt(MAGIC).putInt(primaryStunUntil).putInt(brunoStunUntil).putInt(actors);
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit.kind == Classes.Kind.VOLT) out.putInt(p.id).putInt(p.kit.blinkSerial);
        out.putInt(snapshot ? 0 : effects.size());
        if (!snapshot) for (Effect event : effects) out.putInt(event.owner).putInt(event.kind).putInt(event.tick)
                .putFloat((float)event.x).putFloat((float)event.y).putFloat((float)event.fromX).putFloat((float)event.fromY).putFloat((float)event.radius);
    }
}
