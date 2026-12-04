package game;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Fixed-size, life-bound parasite state owned by one Symbiote. */
final class SymbiotePassive {
    static final int MAGIC = 0x53595031, SPORE_TICKS = 300, HEADER_BYTES = 40, SPORE_BYTES = 24;
    static final double SPORE_FRACTION = .04, SPREAD_RADIUS = 400;
    private final CombatTarget[] spores = new CombatTarget[CombatTargets.LIMIT];
    private final long[] lives = new long[CombatTargets.LIMIT];
    private final int[] until = new int[CombatTargets.LIMIT];
    private final double[] remainders = new double[CombatTargets.LIMIT];
    private final Engine.Bullet ray = new Engine.Bullet();
    private CombatTarget contact;
    private long contactLife;
    private int contactTicks, leechUntil;
    private double damageRemainder, healRemainder, fromX, fromY, endX, endY, growth;
    boolean charged;

    static boolean leech(Engine.Player p) { return p.kit.kind == Symbiote.DEFINITION && (p.equipped == MetaProgress.Node.LEECH || p.equipped == MetaProgress.Node.INSATIABLE); }
    static boolean colony(Engine.Player p) { return p.equipped == MetaProgress.Node.NUTRIENTS || p.equipped == MetaProgress.Node.OVERGROWTH; }
    static double permanentDps(Engine e, Engine.Player p) { return p.upgrades.increased(Upgrades.Card.HEAVY_CALIBER, e.settings.classes().symbioteLeechDps(), .1); }
    void reset() {
        Arrays.fill(spores, null); Arrays.fill(until, 0); Arrays.fill(remainders, 0);
        charged = false; leechUntil = 0; breakContact();
    }
    private void breakContact() { contact = null; contactTicks = 0; growth = damageRemainder = healRemainder = 0; }
    void heart(Engine.Player p, double actual) { if (colony(p) && actual > 0) charged = true; }
    boolean weapon(Engine e, Engine.Player p) {
        if (leech(p)) return true;
        if (!colony(p) || !charged) return ordinary(e, p);
        int before = e.bullets.size(); e.spawnOwned(p, p.x, p.y, 0, Projectiles.SPORE);
        if (e.bullets.size() == before) return false;
        charged = false; return true;
    }
    private boolean ordinary(Engine e, Engine.Player p) {
        int before = e.bullets.size(); e.spawnOwned(p, p.x, p.y, Classes.damage(e, p)); return e.bullets.size() > before;
    }
    void aim(Engine e, Engine.Player p) {
        if (!leech(p) || !p.fire || p.stunned(e.motionTick)) { leechUntil = 0; breakContact(); return; }
        ClassSettings s = e.settings.classes();
        leechUntil = e.motionTick + 3;
        fromX = Engine.clamp(p.x + Math.cos(p.angle) * 25, 0, ArenaBounds.WIDTH);
        fromY = Engine.clamp(p.y + Math.sin(p.angle) * 25, 0, ArenaBounds.HEIGHT);
        double range = Upgrades.value(e, p, Upgrades.Card.LONG_TENDRIL);
        endX = Engine.clamp(p.x + Math.cos(p.angle) * range, 0, ArenaBounds.WIDTH);
        endY = Engine.clamp(p.y + Math.sin(p.angle) * range, 0, ArenaBounds.HEIGHT);
        ray.x = fromX; ray.y = fromY;
        var hit = e.encounter.contact(e, ray, endX, endY, 5);
        CombatTarget target = e.targets.get(hit.boss());
        if (Double.isFinite(hit.entry())) {
            endX = Engine.clamp(fromX + (endX - fromX) * hit.entry(), 0, ArenaBounds.WIDTH);
            endY = Engine.clamp(fromY + (endY - fromY) * hit.entry(), 0, ArenaBounds.HEIGHT);
        }
        if (!Double.isFinite(hit.entry()) || hit.absorbed() || target == null || !target.eligible() || e.cinematic()) { breakContact(); return; }
        if (contact != target || contactLife != target.life()) { breakContact(); contact = target; contactLife = target.life(); }
        int maximumTicks = Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.FAST_METABOLISM));
        contactTicks = Math.min(maximumTicks, contactTicks + 1);
        growth = p.equipped == MetaProgress.Node.INSATIABLE ? s.symbioteInsatiableBonusPercent() / 100 * contactTicks / maximumTicks : 0;
        double fallen = 1 + Upgrades.value(e, p, Upgrades.Card.FALLEN_ALLIES) / 100 * Symbiote.fallenAllies(e, p);
        double dps = permanentDps(e, p) * p.kit.damage(e, p) * Pickups.damage(e, p) * (1 + growth) * fallen;
        if (dps <= 0) { healRemainder = 0; return; }
        double total = damageRemainder + dps * Engine.DT * e.classes.bossDamage(e, p.id, target) * e.classes.incomingDamage(e, target);
        double damage = Math.floor(total * 10 + 1e-9) / 10;
        damageRemainder = Math.max(0, total - damage);
        if (damage > 0) e.damageBossFinal(target, damage, -p.id, Projectiles.SLIME.styleId(), p.id);
        if (p.hp >= Upgrades.maxHp(e, p)) { healRemainder = 0; return; }
        healRemainder += Upgrades.value(e, p, Upgrades.Card.REGENERATIVE_TISSUE) * (1 + growth) * Engine.DT * Upgrades.healingMultiplier(e, p);
        double healing = Math.floor(healRemainder * 10 + 1e-9) / 10;
        healRemainder = Math.max(0, healRemainder - healing);
        double actual = Classes.healReceived(e, p, healing);
        if (actual > 0) { e.statistics.symbioteHealing(p.id, actual); e.classes.symbiote.heal(p.id, p.id, e.tick, actual, 0); }
        if (p.hp >= Upgrades.maxHp(e, p)) healRemainder = 0;
    }
    void infect(Engine e, Engine.Player owner, CombatTarget target, boolean spread) {
        if (target == null || !target.eligible() || e.cinematic()) return;
        double x = target.x(), y = target.y();
        for (int i = 0; i < e.targets.all().size(); i++) {
            CombatTarget other = e.targets.all().get(i);
            if (other != target && (!spread || !other.eligible() || Math.hypot(other.x() - x, other.y() - y) > Upgrades.value(e, owner, Upgrades.Card.SPRAWLING_COLONY))) continue;
            if (spores[i] != other || lives[i] != other.life()) remainders[i] = 0;
            spores[i] = other; lives[i] = other.life(); until[i] = e.motionTick + Upgrades.ticks(Upgrades.value(e, owner, Upgrades.Card.PERSISTENT_COLONY));
        }
    }
    void step(Engine e, Engine.Player p) {
        if (e.cinematic()) return;
        for (int i = 0; i < spores.length; i++) {
            CombatTarget target = spores[i];
            if (target == null) continue;
            if (e.motionTick > until[i] || !e.targets.current(target, lives[i]) || !target.eligible()) { spores[i] = null; remainders[i] = 0; continue; }
            double total = remainders[i] + target.hp() * Upgrades.value(e, p, Upgrades.Card.VIRULENT_SPORES) / 100 * Engine.DT * e.classes.bossDamage(e, p.id, target) * e.classes.incomingDamage(e, target);
            double damage = Math.floor(total * 10 + 1e-9) / 10;
            remainders[i] = Math.max(0, total - damage);
            if (damage > 0) e.damageBossFinal(target, damage, -p.id, Projectiles.SPORE.styleId(), p.id);
            if (e.cinematic()) return;
        }
    }
    static void hit(Engine e, Engine.Bullet shot, CombatTarget target) {
        Engine.Player owner = e.players.get(shot.owner);
        if (owner != null && owner.alive() && owner.kit instanceof Symbiote s) s.passive.infect(e, owner, target, shot.sporeSpread);
    }
    private int sporeCount(Engine e) {
        int count = 0;
        for (int i = 0; i < spores.length; i++) if (spores[i] != null && until[i] > e.motionTick && e.targets.current(spores[i], lives[i]) && spores[i].eligible()) count++;
        return count;
    }
    static int frameBytes(Engine e) {
        int bytes = 8; boolean needed = false;
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Symbiote s) {
            needed |= p.equipped.symbiote() && p.equipped != MetaProgress.Node.LIFE_FORCE;
            bytes += HEADER_BYTES + s.passive.sporeCount(e) * SPORE_BYTES;
        }
        return needed ? bytes : 0;
    }
    static void frame(Engine e, ByteBuffer out) {
        int count = 0; for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Symbiote) count++;
        out.putInt(MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Symbiote s) {
            SymbiotePassive a = s.passive;
            boolean active = p.alive() && p.fire && !p.stunned(e.motionTick) && a.leechUntil > e.motionTick;
            out.putInt(p.id).putInt(active ? a.leechUntil : 0).putFloat((float)a.fromX).putFloat((float)a.fromY)
                    .putFloat((float)a.endX).putFloat((float)a.endY).putFloat(active ? (float)a.growth : 0)
                    .putInt(p.alive() && a.charged ? 1 : 0).putInt(active && a.contact != null && a.contact.eligible() ? a.contact.presentation.ordinal() : -1).putInt(a.sporeCount(e));
            for (int i = 0; i < a.spores.length; i++) if (a.spores[i] != null && a.until[i] > e.motionTick && e.targets.current(a.spores[i], a.lives[i]) && a.spores[i].eligible()) {
                CombatTarget target = a.spores[i];
                out.putInt(target.presentation.ordinal()).putInt(a.until[i]).putFloat((float)target.x()).putFloat((float)target.y()).putFloat((float)target.radiusX()).putFloat((float)target.radiusY());
            }
        }
    }
}
