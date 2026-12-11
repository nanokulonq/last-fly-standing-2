package game;

import java.nio.ByteBuffer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Immutable room registry and shared dispatch; kit mechanics live in per-player implementations. */
final class Classes {
    static final ClassDefinition ACE = Ace.DEFINITION, QUEEN = Queen.DEFINITION,
            CRYO = Cryo.DEFINITION, VOLT = Volt.DEFINITION, SYMBIOTE = Symbiote.DEFINITION;
    static final List<ClassDefinition> ALL = List.of(ACE, QUEEN, CRYO, VOLT, SYMBIOTE);
    static final int FRAME_MAGIC = 0x434C5331, PLAYER_BYTES = 48;
    private final Map<String, ClassDefinition> definitions;
    final Volt.Events volt = new Volt.Events();
    final Symbiote.Events symbiote = new Symbiote.Events();

    Classes() { this(ALL); }
    Classes(List<ClassDefinition> definitions) {
        if (definitions.isEmpty() || definitions.size() > 32 || !definitions.contains(ACE))
            throw new IllegalArgumentException("Invalid class registry.");
        var names = new LinkedHashMap<String, ClassDefinition>();
        var ids = new java.util.HashSet<Integer>();
        for (ClassDefinition definition : definitions) {
            if (names.putIfAbsent(definition.name(), definition) != null || !ids.add(definition.wireId()))
                throw new IllegalArgumentException("Duplicate class definition.");
        }
        this.definitions = Map.copyOf(names);
    }
    void reset(Engine e) {
        e.targets.resetEffects();
        for (Engine.Player p : e.players.values()) {
            p.kit.clearDeployables();
            p.kit.reset(e, p);
        }
    }
    void select(Engine e, int id, String name) {
        if (e.state != Engine.State.LOBBY && e.state != Engine.State.DEFEAT)
            throw new IllegalArgumentException("Choose a class in the lobby or after defeat.");
        Engine.Player p = e.players.get(id);
        if (p == null) throw new IllegalArgumentException("Player is not in the room.");
        ClassDefinition definition = name == null ? null : definitions.get(name);
        if (definition == null) throw new IllegalArgumentException("Unknown class.");
        long reserved = e.players.values().stream().filter(other -> other.id != id && other.kit.kind == definition).count();
        if (reserved >= definition.maxPlayers())
            throw new IllegalArgumentException(definition.name() + " is already selected by the maximum number of players.");
        p.kit = definition.create(e.settings.classes(), e.motionTick);
        p.equipped = p.progress.selectedFor(definition);
        p.kit.prepared(e, p);
    }
    static double dashCost(Engine e, Engine.Player p) { return p.upgrades.reduced(Upgrades.Card.EFFICIENT_DASH, e.settings.playerDashCost(), .92) * p.kit.dashCost(e, p); }
    static double speed(Engine e, Engine.Player p) { return p.upgrades.increased(Upgrades.Card.LIGHT_WINGS, 1, .06) * p.kit.speed(e, p); }
    static double regen(Engine e, Engine.Player p) { return p.upgrades.increased(Upgrades.Card.SECOND_WIND, 1, .12) * p.kit.regen(e, p); }
    static double rate(Engine e, Engine.Player p) { return rate(e, p, p.kit.rate(e, p)); }
    static double rate(Engine e, Engine.Player p, double multiplier) {
        return Math.min(100, p.upgrades.increased(Upgrades.cadenceCard(p), e.settings.playerRate(), .08) * multiplier);
    }
    static double damage(Engine e, Engine.Player p) {
        return Upgrades.finite(p.upgrades.increased(Upgrades.Card.HEAVY_CALIBER, e.settings.playerDamage(), .1)
                * e.settings.classes().damage(p.kit.kind) * p.kit.damage(e, p) * Pickups.damage(e, p));
    }
    static void dash(Engine e, Engine.Player p) { p.kit.dash(e, p); }
    double bossDamage(Engine e, int owner, CombatTarget target) {
        Engine.Player p = e.players.get(owner);
        return p == null ? 1 : p.kit.bossDamage(e, p, target);
    }
    double incomingDamage(Engine e, CombatTarget target) {
        double multiplier = 1;
        for (Engine.Player p : e.players.values()) if (p.alive())
            multiplier = Math.max(multiplier, p.kit.incomingDamage(e, p, target));
        return target == null ? multiplier : multiplier * target.swarm.incomingDamage(e.motionTick);
    }
    void dealtDamage(Engine e, int owner, double actual) {
        Engine.Player source = e.players.get(owner);
        if (e.state != Engine.State.PLAYING || actual <= 0 || source == null || !source.alive()) return;
        for (Engine.Player p : e.players.values()) if (p.alive()) p.kit.dealtDamage(e, p, owner, actual);
    }
    static double heal(Engine e, Engine.Player p, double amount) {
        return p == null ? 0 : healReceived(e, p, amount * Upgrades.healingMultiplier(e, p));
    }
    /** Amount already includes the recipient multiplier, before one-decimal HP rounding. */
    static double healReceived(Engine e, Engine.Player p, double amount) {
        if (p == null || !p.alive() || amount <= 0) return 0;
        double before = p.hp;
        p.hp = Engine.round(Math.min(Upgrades.maxHp(e, p), p.hp + amount));
        return Engine.round(p.hp - before);
    }
    void memberLost(Engine e, int id) { for (Engine.Player p : e.players.values()) p.kit.memberLost(e, id); }
    void step(Engine e) {
        for (CombatTarget target : e.targets.all()) {
            target.effects.melt(e.motionTick);
            if (target.swarm.step(e, target)) return;
        }
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            p.kit.step(e, p);
            if (e.cinematic()) return;
        }
        Cryo.collectSlowing(e);
    }
    void hit(Engine e, Engine.Bullet shot, CombatTarget target, double actual) {
        hit(e, shot, target, target == null ? 0 : target.life(), actual);
    }
    void hit(Engine e, Engine.Bullet shot, CombatTarget target, long life, double actual) {
        if (actual <= 0) return;
        // Birth behavior survives class changes and owner departure; owner callbacks follow it.
        shot.definition.hitBehavior().hitTarget(e, target);
        if (target != null && shot.definition.hitBehavior() == Projectiles.HitBehavior.FROST) {
            target.effects.frostOwner = shot.owner;
            target.effects.meltInterval = shot.frostMeltTicks;
            target.effects.meltAt = e.motionTick + shot.frostMeltTicks;
        }
        Engine.Player p = e.players.get(shot.owner);
        if (p != null && p.alive()) p.kit.hit(e, p, shot, target, life, actual);
    }
    static boolean hurt(Engine e, Engine.Player p, double amount) { return hurt(e, p, amount, e.body().x, e.body().y); }
    static boolean hurt(Engine e, Engine.Player p, double amount, double sourceX, double sourceY) {
        if (p.id < 0 && p.buff == null) {
            double damage = Math.min(p.hp, Engine.round(amount));
            if (!p.alive() || damage <= 0) return false;
            p.hp -= damage;
            return true;
        }
        if (!p.alive() || p.kit.damageImmune(e)) return false;
        double damage = Math.min(p.hp, Engine.round(amount * p.kit.receivedDamageMultiplier(e, p)));
        if (damage <= 0) return false;
        if (Pickups.rewind(e, p, damage)) return false;
        if (damage >= p.hp && p.kit.surviveLethal(e, p)) return false;
        p.hp = Engine.round(Math.max(0, p.hp - damage));
        e.playerHit(p, damage, sourceX, sourceY); p.kit.hurt(e, p, damage);
        if (!p.alive()) {
            if (e.state == Engine.State.PLAYING) e.statistics.death(p.id);
            p.kit.died(e, p); e.classes.memberLost(e, p.id); Engine.clearDisplacement(p);
        }
        return true;
    }
    void cast(Engine e, Engine.Player p, String slot, double x, double y) {
        if (slot.equals("Q") && e.motionTick >= p.kit.qReady) p.kit.castQ(e, p, x, y);
        else if (slot.equals("E") && e.motionTick >= p.kit.eReady) p.kit.castE(e, p, x, y);
    }
    void flushReactions(Engine e) {
        e.targets.flushInterruptions();
        for (Engine.Player p : e.players.values()) p.kit.flushReactions(e, p);
    }
    /** Only team Slow Time scales action clocks; Cryo's partial slows affect movement. */
    boolean advance(Engine e, CombatTarget target) {
        CombatTarget.Effects f = target.effects;
        if (!target.canAct(e.motionTick)) return false;
        f.remainder += e.pickups.timeScale(e);
        if (f.remainder + 1e-9 >= 1) { f.remainder = Math.max(0, f.remainder - 1); return true; }
        return false;
    }
    double scale(Engine e, CombatTarget target) {
        return movementScale(e, target) * e.pickups.timeScale(e);
    }
    /** Per-action-step movement multiplier; advance already accounts for team Slow Time. */
    double movementScale(Engine e, CombatTarget target) {
        if (target == null) return 1;
        CombatTarget.Effects f = target.effects;
        if (f.stunned(e.motionTick)) return 0;
        double speed = 1 - .03 * f.stacks;
        if (e.motionTick < f.freezeUntil) speed *= Math.max(0, 1 - f.freezePower);
        double zone = 1;
        for (Engine.Player p : e.players.values()) if (p.alive()) zone = Math.min(zone, p.kit.targetScale(e, p, target));
        return speed * zone * target.swarm.speed(e.motionTick);
    }
    void shoot(Engine e, Engine.Player p) {
        if (!p.kit.weapon(e, p)) return;
        spendGhost(e, p);
        p.kit.shoot(e, p);
    }
    void autoShoot(Engine e, Engine.Player p) {
        int before = e.bullets.size();
        p.kit.autoShoot(e, p);
        if (e.bullets.size() > before) spendGhost(e, p);
    }
    private static void spendGhost(Engine e, Engine.Player p) {
        if (e.motionTick < p.buff.ghostUntil) p.buff.ghostUntil = Math.max(e.motionTick, p.buff.ghostUntil - 15);
    }
    int frameBytes(int actors, int shots, int hits) { return 40 + actors * PLAYER_BYTES + (shots + hits) * 4; }
    void frame(Engine e, ByteBuffer b, int count) {
        b.putInt(FRAME_MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            b.putInt(p.id).putInt(p.kit.kind.wireId());
            p.kit.frame(b);
        }
        // Existing presentation slots remain a wire adapter, never a gameplay target enumeration.
        frostFrame(e, b, e.targets.primary()); frostFrame(e, b, e.targets.get(Engine.HitBoss.BRUNO));
    }
    private void frostFrame(Engine e, ByteBuffer b, CombatTarget target) {
        if (target == null) b.putInt(0).putInt(0).putFloat(0).putFloat((float)scale(e, null));
        else {
            CombatTarget.Effects f = target.effects;
            boolean frozen = f.frozen(e.motionTick);
            b.putInt(f.stacks).putInt(frozen ? Math.max(f.freezeStunUntil, f.freezePower >= 1 ? f.freezeUntil : 0) : f.freezeUntil)
                    .putFloat(frozen ? 1 : (float)f.freezePower).putFloat((float)scale(e, target));
        }
    }
}
