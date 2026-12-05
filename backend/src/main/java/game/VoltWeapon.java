package game;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Continuous aimed lightning with one life-bound chain or return impulse. */
final class VoltWeapon {
    static final int MAGIC = 0x56415231;
    int until, mode;
    double x, y, endX, endY, chainX, chainY;
    private final Engine.Bullet ray = new Engine.Bullet();
    private final CombatTarget[] targets = new CombatTarget[CombatTargets.LIMIT];
    private final long[] lives = new long[CombatTargets.LIMIT];
    private final double[] fractions = new double[CombatTargets.LIMIT];
    static boolean active(Engine.Player p) {
        return p.kit.kind == Volt.DEFINITION && (p.equipped == MetaProgress.Node.ARC_CANNON || p.equipped == MetaProgress.Node.RETURN_CURRENT);
    }
    void reset() { until = mode = 0; Arrays.fill(targets, null); Arrays.fill(fractions, 0); }
    static double permanentDps(Engine e, Engine.Player p) { return Upgrades.value(e, p, Upgrades.Card.HEAVY_CALIBER); }
    void step(Engine e, Engine.Player p, Volt volt) {
        until = mode = 0;
        if (!active(p) || !p.alive() || !p.fire || p.stunned(e.motionTick) || e.cinematic()) return;
        until = e.motionTick + 3;
        x = Engine.clamp(p.x + Math.cos(p.angle) * 25, 0, ArenaBounds.WIDTH);
        y = Engine.clamp(p.y + Math.sin(p.angle) * 25, 0, ArenaBounds.HEIGHT);
        double dx = Math.cos(p.angle), dy = Math.sin(p.angle);
        double length = Math.min(Math.abs(dx) < 1e-9 ? Double.POSITIVE_INFINITY : ((dx > 0 ? ArenaBounds.WIDTH : 0) - x) / dx,
                Math.abs(dy) < 1e-9 ? Double.POSITIVE_INFINITY : ((dy > 0 ? ArenaBounds.HEIGHT : 0) - y) / dy);
        endX = Engine.clamp(x + dx * length, 0, ArenaBounds.WIDTH);
        endY = Engine.clamp(y + dy * length, 0, ArenaBounds.HEIGHT);
        chainX = endX; chainY = endY;
        ray.x = x; ray.y = y;
        var contact = e.encounter.contact(e, ray, endX, endY, Upgrades.value(e, p, Upgrades.Card.ARC_WIDTH) / 2);
        if (!Double.isFinite(contact.entry())) return;
        endX = Engine.clamp(x + (endX - x) * contact.entry(), 0, ArenaBounds.WIDTH);
        endY = Engine.clamp(y + (endY - y) * contact.entry(), 0, ArenaBounds.HEIGHT);
        if (contact.absorbed()) return;
        CombatTarget first = e.targets.get(contact.boss());
        if (first == null || !first.eligible()) return;
        long firstLife = first.life();
        CombatTarget second = null;
        double nearest = Upgrades.value(e, p, Upgrades.Card.ARC_REACH);
        for (CombatTarget target : e.targets.all()) if (target != first && target.eligible()) {
            double distance = Math.hypot(target.x() - first.x(), target.y() - first.y());
            if (distance <= nearest) { nearest = distance; second = target; }
        }
        long secondLife = second == null ? 0 : second.life();
        if (second != null) { mode = 1; chainX = Engine.clamp(second.x(), 0, ArenaBounds.WIDTH); chainY = Engine.clamp(second.y(), 0, ArenaBounds.HEIGHT); }
        else if (p.equipped == MetaProgress.Node.RETURN_CURRENT) { mode = 2; chainX = Engine.clamp(first.x(), 0, ArenaBounds.WIDTH); chainY = Engine.clamp(first.y(), 0, ArenaBounds.HEIGHT); }
        double damage = permanentDps(e, p) * Pickups.damage(e, p) * volt.lightningDamage(e, p) * Engine.DT;
        hit(e, p, first, firstLife, damage * (mode == 2 ? 1 + Upgrades.value(e, p, Upgrades.Card.RETURN_POWER) / 100 : 1));
        if (second != null) hit(e, p, second, secondLife, damage);
    }
    private void hit(Engine e, Engine.Player p, CombatTarget target, long life, double damage) {
        if (e.cinematic() || !e.targets.current(target, life) || !target.eligible()) return;
        for (int i = 0; i < e.targets.all().size(); i++) if (e.targets.all().get(i) == target) {
            if (targets[i] != target || lives[i] != life) { targets[i] = target; lives[i] = life; fractions[i] = 0; }
            double total = fractions[i] + damage * p.kit.bossDamage(e, p, target) * e.classes.incomingDamage(e, target);
            double applied = Math.floor(total * 10 + 1e-9) / 10;
            fractions[i] = Math.max(0, total - applied);
            if (applied > 0) e.damageBossFinal(target, applied, -p.id, Projectiles.ARC.styleId(), p.id);
            return;
        }
    }
    static int frameBytes(Engine e) {
        return e.players.values().stream().anyMatch(p -> p.inRound && active(p))
                ? 8 + 40 * (int)e.players.values().stream().filter(p -> p.inRound && p.kit instanceof Volt).count() : 0;
    }
    static void frame(Engine e, ByteBuffer out) {
        out.putInt(MAGIC).putInt((int)e.players.values().stream().filter(p -> p.inRound && p.kit instanceof Volt).count());
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Volt volt) {
            var w = volt.weapon;
            boolean showing = p.alive() && p.fire && !p.stunned(e.motionTick) && w.until > e.motionTick;
            out.putInt(p.id).putInt(showing ? w.until : 0).putInt(showing ? w.mode : 0).putInt(volt.charged(e) ? 1 : 0)
                    .putFloat((float)w.x).putFloat((float)w.y).putFloat((float)w.endX).putFloat((float)w.endY)
                    .putFloat((float)w.chainX).putFloat((float)w.chainY);
        }
    }
}
