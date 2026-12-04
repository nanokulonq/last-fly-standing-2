package game;

import java.nio.ByteBuffer;

/** Team vitality, life-bound boss marks and reciprocal healing links. */
final class Symbiote extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("SYMBIOTE", 4, Engine.MAX_PLAYERS, Projectiles.SLIME, Symbiote::new,
            ClassSettings::symbioteDamageMultiplier, ClassSettings::symbioteQCooldown, ClassSettings::symbioteECooldown);
    static final int MAGIC = 0x53594d31, STATE_BYTES = 40, HEAL_BYTES = 20, EFFECT_LIMIT = 128;
    CombatTarget mark;
    long markLife;
    int allyId;
    double selfRemainder, allyRemainder;
    final SymbiotePassive passive = new SymbiotePassive();

    Symbiote() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) { mark = null; markLife = 0; allyId = 0; selfRemainder = allyRemainder = 0; passive.reset(); }
    @Override void died(Engine e, Engine.Player p) { super.died(e, p); resetState(e.settings.classes(), e.motionTick); }
    @Override void memberLost(Engine e, int id) {
        if (allyId == id) { allyId = eUntil = 0; selfRemainder = allyRemainder = 0; }
    }
    boolean marked(Engine e, CombatTarget target) {
        return target != null && target == mark && e.motionTick < qUntil && e.targets.current(mark, markLife) && target.eligible();
    }
    Engine.Player ally(Engine e, Engine.Player p) {
        Engine.Player ally = e.players.get(allyId);
        return p.alive() && e.motionTick < eUntil && ally != null && ally.alive() ? ally : null;
    }
    @Override void step(Engine e, Engine.Player p) {
        if (mark != null && !marked(e, mark)) { mark = null; qUntil = 0; }
        if (allyId != 0 && ally(e, p) == null) { allyId = 0; eUntil = 0; selfRemainder = allyRemainder = 0; }
        passive.step(e, p);
    }
    @Override boolean weapon(Engine e, Engine.Player p) { return passive.weapon(e, p); }
    @Override void aimWeapon(Engine e, Engine.Player p) { passive.aim(e, p); }
    double bonus(Engine e, Engine.Player p) {
        double hp = 0, maxHp = 0; int count = 0;
        for (Engine.Player other : e.players.values()) if (other != p && other.inRound) { hp += other.hp; maxHp += Upgrades.maxHp(e, other); count++; }
        if (count == 0) return 0;
        ClassSettings s = e.settings.classes();
        double missing = 1 - hp / maxHp;
        return (s.symbioteMaxDamageBonusPercent() + 20 * p.upgrades.count(Upgrades.Card.VITAL_SURGE)) / 100 * Engine.clamp(missing / (1 - s.symbioteFullBonusTeamHealthPercent() / 100), 0, 1);
    }
    static int fallenAllies(Engine e, Engine.Player p) {
        int fallen = 0;
        for (Engine.Player other : e.players.values()) if (other != p && other.inRound && !other.alive()) fallen++;
        return fallen;
    }
    @Override double projectileBossHpFraction(Engine e, Engine.Player p) {
        return .005 * p.upgrades.count(Upgrades.Card.FALLEN_ALLIES) * fallenAllies(e, p);
    }
    @Override double damage(Engine e, Engine.Player p) { return 1 + bonus(e, p); }
    @Override double incomingDamage(Engine e, Engine.Player p, CombatTarget target) {
        return marked(e, target) ? 1 + (e.settings.classes().symbioteQDamageBonusPercent() + 10 * p.upgrades.count(Upgrades.Card.DEEP_MARK)) / 100 : 1;
    }
    @Override boolean canCollectHeart(Engine e, Engine.Player p) {
        if (p.hp < Upgrades.maxHp(e, p) && e.settings.classes().symbioteHeartHeal() > 0) return true;
        if (Upgrades.value(e, p, Upgrades.Card.GENEROUS_DONOR) <= 0) return false;
        for (Engine.Player other : e.players.values()) if (nearby(e, p, other) && other.hp < Upgrades.maxHp(e, other)) return true;
        return false;
    }
    private boolean nearby(Engine e, Engine.Player p, Engine.Player other) {
        return other != p && other.alive() && Math.hypot(other.x - p.x, other.y - p.y) <= e.settings.classes().symbioteHeartRadius();
    }
    @Override void heart(Engine e, Engine.Player p) {
        double own = Classes.heal(e, p, e.settings.classes().symbioteHeartHeal());
        e.classes.symbiote.heal(p.id, p.id, e.tick, own, 0);
        boolean healedAnyone = own > 0;
        for (Engine.Player other : e.players.values()) if (nearby(e, p, other)) healedAnyone |= heal(e, p.id, other, Upgrades.value(e, p, Upgrades.Card.GENEROUS_DONOR), 1) > 0;
        e.statistics.symbioteHeart(p.id, own, healedAnyone); passive.heart(p, own);
    }
    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        ClassSettings s = e.settings.classes();
        if (p.hp <= s.symbioteQHealthCost()) return;
        CombatTarget nearest = null; double distance = Double.POSITIVE_INFINITY;
        for (CombatTarget target : e.targets.all()) if (target.eligible()) {
            double d = Math.hypot(target.x() - x, target.y() - y);
            if (d < distance) { nearest = target; distance = d; }
        }
        if (nearest == null) return;
        // A voluntary cost bypasses enemy protection, damage reactions and Rewind, and can never kill.
        p.hp = Engine.round(p.hp - s.symbioteQHealthCost());
        mark = nearest; markLife = mark.life();
        qUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.LONG_CONTACT)); qReady = e.motionTick + s.qTicks(kind);
    }
    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        Engine.Player nearest = null; double distance = Double.POSITIVE_INFINITY;
        for (Engine.Player other : e.players.values()) if (other != p && other.alive()) {
            double d = Math.hypot(other.x - p.x, other.y - p.y);
            if (d < distance) { nearest = other; distance = d; }
        }
        if (nearest == null) return;
        allyId = nearest.id; selfRemainder = allyRemainder = 0;
        eUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.STRONG_LINK));
        eReady = e.motionTick + e.settings.classes().eTicks(kind);
    }
    @Override void dealtDamage(Engine e, Engine.Player p, int owner, double actual) {
        Engine.Player other = ally(e, p);
        if (other == null || owner != p.id && owner != other.id) return;
        boolean self = owner == other.id;
        Engine.Player recipient = self ? p : other;
        double total = (self ? selfRemainder : allyRemainder) + actual * Upgrades.value(e, p, Upgrades.Card.SHARED_BLOOD) / 100 * Upgrades.healingMultiplier(e, recipient);
        double amount = Math.floor((total + 1e-9) * 10) / 10;
        double remainder = recipient.hp >= Upgrades.maxHp(e, recipient) ? 0 : total - amount;
        if (self) selfRemainder = remainder; else allyRemainder = remainder;
        heal(e, owner, recipient, amount, 2);
        if (recipient.hp >= Upgrades.maxHp(e, recipient)) { if (self) selfRemainder = 0; else allyRemainder = 0; }
    }
    private static double heal(Engine e, int source, Engine.Player recipient, double amount, int kind) {
        double actual = kind == 2 ? Classes.healReceived(e, recipient, amount) : Classes.heal(e, recipient, amount);
        if (actual > 0) e.classes.symbiote.heal(source, recipient.id, e.tick, actual, kind);
        return actual;
    }

    /** Bounded reusable healing events and non-consuming state/snapshot adapter. */
    static final class Events {
        static final class Heal { int source, recipient, tick, kind; double amount; }
        final Heal[] heals = new Heal[EFFECT_LIMIT];
        int size;
        void clearEvents() { size = 0; }
        void heal(int source, int recipient, int tick, double amount, int kind) {
            for (int i = 0; i < size; i++) {
                Heal h = heals[i];
                if (h.source == source && h.recipient == recipient && h.tick == tick && h.kind == kind) { h.amount += amount; return; }
            }
            if (size == EFFECT_LIMIT) return;
            Heal h = heals[size]; if (h == null) heals[size] = h = new Heal(); size++;
            h.source = source; h.recipient = recipient; h.tick = tick; h.amount = amount; h.kind = kind;
        }
        private int count(Engine e) {
            int count = 0;
            for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Symbiote) count++;
            return count;
        }
        int frameBytes(Engine e, boolean snapshot) {
            int count = count(e), events = snapshot ? 0 : size;
            return count == 0 && events == 0 ? 0 : 12 + count * STATE_BYTES + events * HEAL_BYTES;
        }
        void frame(Engine e, ByteBuffer out, boolean snapshot) {
            out.putInt(MAGIC).putInt(count(e));
            for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Symbiote s) {
                boolean marked = p.alive() && s.marked(e, s.mark); Engine.Player ally = s.ally(e, p);
                out.putInt(p.id).putFloat(p.alive() ? (float)s.bonus(e, p) : 0)
                        .putInt(marked ? s.mark.presentation.ordinal() : -1).putInt(marked ? s.qUntil : 0)
                        .putFloat(marked ? (float)s.mark.x() : 0).putFloat(marked ? (float)s.mark.y() : 0)
                        .putFloat(marked ? (float)s.mark.radiusX() : 0).putFloat(marked ? (float)s.mark.radiusY() : 0)
                        .putInt(ally == null ? 0 : ally.id).putInt(ally == null ? 0 : s.eUntil);
            }
            out.putInt(snapshot ? 0 : size);
            if (!snapshot) for (int i = 0; i < size; i++) {
                Heal h = heals[i]; out.putInt(h.source).putInt(h.recipient).putInt(h.tick).putFloat((float)Engine.round(h.amount)).putInt(h.kind);
            }
        }
    }
}
