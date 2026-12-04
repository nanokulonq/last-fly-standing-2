package game;

import java.nio.ByteBuffer;

final class Cryo extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("CRYO", 2, 1, Projectiles.ICE, Cryo::new,
            ClassSettings::cryoDamageMultiplier, ClassSettings::cryoQCooldown, ClassSettings::cryoECooldown);
    static final double MIST_RADIUS = 155;
    int mistUntil;
    double mistX, mistY;
    static final int MAGIC = 0x43525931, TRAIL_LIMIT = 32, TRAIL_TICKS = 120;
    static final double TRAIL_RADIUS = 38;
    static final double BEAM_WIDTH = 6;
    private final double[] trailX = new double[TRAIL_LIMIT], trailY = new double[TRAIL_LIMIT];
    private final int[] trailUntil = new int[TRAIL_LIMIT];
    private int trailNext, nextTrail, beamUntil;
    private double beamX, beamY, beamEndX, beamEndY;
    private final Engine.Bullet ray = new Engine.Bullet();
    private final CombatTarget[] beamTargets = new CombatTarget[CombatTargets.LIMIT];
    private final long[] beamLives = new long[CombatTargets.LIMIT];
    private final double[] beamRemainders = new double[CombatTargets.LIMIT];
    private final int[] beamContactTicks = new int[CombatTargets.LIMIT], beamLastContact = new int[CombatTargets.LIMIT];
    private final CombatTargets.DamageBatch freezeDamage = new CombatTargets.DamageBatch();
    Cryo() { super(DEFINITION); }
    @Override void resetState(ClassSettings settings, int now) {
        mistUntil = beamUntil = trailNext = nextTrail = 0; mistX = mistY = 0; freezeDamage.clear(); java.util.Arrays.fill(trailUntil, 0);
        clearBeamDamage();
    }
    @Override void died(Engine e, Engine.Player p) { super.died(e, p); mistUntil = beamUntil = 0; java.util.Arrays.fill(trailUntil, 0); clearBeamDamage(); }
    private void clearBeamDamage() {
        java.util.Arrays.fill(beamTargets, null); java.util.Arrays.fill(beamRemainders, 0);
        java.util.Arrays.fill(beamContactTicks, 0); java.util.Arrays.fill(beamLastContact, Integer.MIN_VALUE);
    }
    static boolean usesBeam(Engine.Player p) { return p.kit.kind == DEFINITION && (p.equipped == MetaProgress.Node.BEAM || p.equipped == MetaProgress.Node.WINTER_BEAM); }
    static double permanentBeamDps(Engine e, Engine.Player p) { return p.upgrades.increased(Upgrades.Card.HEAVY_CALIBER, e.settings.classes().cryoBeamDps(), .1); }
    static double beamDps(Engine e, Engine.Player p) { return Upgrades.finite(permanentBeamDps(e, p) * Pickups.damage(e, p)); }
    @Override int bounces(Engine.Player p) { return p.equipped == MetaProgress.Node.SNOW_II ? 3 : p.equipped == MetaProgress.Node.SNOW ? 1 : 0; }
    @Override Projectiles.Definition projectile(Engine e, Engine.Player p) { return bounces(p) > 0 ? Projectiles.SNOW : Projectiles.ICE; }
    @Override void shoot(Engine e, Engine.Player p) { e.statistics.cryoShot(p.id); }
    @Override void step(Engine e, Engine.Player p) {
        if (!p.fire || p.stunned(e.motionTick)) beamUntil = 0;
        if (p.equipped == MetaProgress.Node.FROST || e.motionTick < nextTrail) return;
        int previous = (trailNext + TRAIL_LIMIT - 1) % TRAIL_LIMIT;
        if (trailUntil[previous] > e.motionTick && Math.hypot(p.x - trailX[previous], p.y - trailY[previous]) < 16) return;
        trailX[trailNext] = p.x; trailY[trailNext] = p.y; trailUntil[trailNext] = e.motionTick + TRAIL_TICKS;
        trailNext = (trailNext + 1) % TRAIL_LIMIT; nextTrail = e.motionTick + 6;
    }
    @Override boolean weapon(Engine e, Engine.Player p) {
        if (!usesBeam(p)) return super.weapon(e, p);
        beamUntil = e.motionTick + 3;
        updateRay(e, p, 0, true);
        return true;
    }
    @Override void aimWeapon(Engine e, Engine.Player p) {
        if (!usesBeam(p) || !p.fire || p.stunned(e.motionTick)) { beamUntil = 0; return; }
        beamUntil = e.motionTick + 3;
        updateRay(e, p, Engine.DT, false);
    }
    private void updateRay(Engine e, Engine.Player p, double seconds, boolean applyFrost) {
        beamX = Engine.clamp(p.x + Math.cos(p.angle) * 25, 0, ArenaBounds.WIDTH);
        beamY = Engine.clamp(p.y + Math.sin(p.angle) * 25, 0, ArenaBounds.HEIGHT);
        double length = Math.hypot(ArenaBounds.WIDTH, ArenaBounds.HEIGHT);
        double endX = beamX + Math.cos(p.angle) * length, endY = beamY + Math.sin(p.angle) * length;
        double edge = Math.min(Math.abs(endX - beamX) < 1e-9 ? 1 : ((endX > beamX ? ArenaBounds.WIDTH : 0) - beamX) / (endX - beamX),
                Math.abs(endY - beamY) < 1e-9 ? 1 : ((endY > beamY ? ArenaBounds.HEIGHT : 0) - beamY) / (endY - beamY));
        endX = Engine.clamp(beamX + (endX - beamX) * edge, 0, ArenaBounds.WIDTH);
        endY = Engine.clamp(beamY + (endY - beamY) * edge, 0, ArenaBounds.HEIGHT);
        ray.x = beamX; ray.y = beamY;
        double radius = Upgrades.beamWidth(p) / 2;
        BossEncounter.Contact contact = e.encounter.contact(e, ray, endX, endY, radius);
        beamEndX = endX; beamEndY = endY;
        if (!Double.isFinite(contact.entry())) return;
        beamEndX = Engine.clamp(beamX + (endX - beamX) * contact.entry(), 0, ArenaBounds.WIDTH);
        beamEndY = Engine.clamp(beamY + (endY - beamY) * contact.entry(), 0, ArenaBounds.HEIGHT);
        if (contact.absorbed()) return;
        CombatTarget first = e.targets.get(contact.boss()), second = null;
        long firstLife = first == null ? 0 : first.life(), secondLife = 0;
        double nearest = Double.POSITIVE_INFINITY;
        if (p.equipped == MetaProgress.Node.WINTER_BEAM) for (CombatTarget target : e.targets.all()) {
            if (target == first || !target.eligible()) continue;
            double entry = Engine.ellipseEntry((beamX - target.x()) / (target.radiusX() + radius), (beamY - target.y()) / (target.radiusY() + radius),
                    (endX - target.x()) / (target.radiusX() + radius), (endY - target.y()) / (target.radiusY() + radius));
            if (entry >= contact.entry() && entry < nearest) { nearest = entry; second = target; secondLife = target.life(); }
        }
        double damage = beamDps(e, p) * seconds;
        if (first != null) beamHit(e, p, first, firstLife, damage, applyFrost);
        if (second != null) {
            beamEndX = Engine.clamp(beamX + (endX - beamX) * nearest, 0, ArenaBounds.WIDTH);
            beamEndY = Engine.clamp(beamY + (endY - beamY) * nearest, 0, ArenaBounds.HEIGHT);
            beamHit(e, p, second, secondLife, damage * Upgrades.piercingFraction(p), applyFrost);
        } else if (p.equipped == MetaProgress.Node.WINTER_BEAM) { beamEndX = endX; beamEndY = endY; }
    }
    private void beamHit(Engine e, Engine.Player p, CombatTarget target, long life, double damage, boolean applyFrost) {
        if (!e.targets.current(target, life) || !target.eligible() || e.cinematic()) return;
        if (applyFrost) {
            if (beamDps(e, p) <= 0) return;
            frostHit(e, target); target.effects.frostOwner = p.id;
            target.effects.meltInterval = projectileFrostTicks(e, p); target.effects.meltAt = e.motionTick + target.effects.meltInterval;
            return;
        }
        for (int i = 0; i < e.targets.all().size(); i++) if (e.targets.all().get(i) == target) {
            if (beamTargets[i] != target || beamLives[i] != life) {
                beamTargets[i] = target; beamLives[i] = life; beamRemainders[i] = 0;
                beamContactTicks[i] = 0; beamLastContact[i] = Integer.MIN_VALUE;
            }
            if ((long)e.motionTick - beamLastContact[i] > 30) beamContactTicks[i] = 0;
            if (beamLastContact[i] != e.motionTick) beamContactTicks[i] = Math.min(300, beamContactTicks[i] + 1);
            beamLastContact[i] = e.motionTick;
            double contactBonus = 1 + .05 * Upgrades.growingColdStacks(p) * (beamContactTicks[i] / 60);
            double total = beamRemainders[i] + damage * contactBonus * bossDamage(e, p, target) * e.classes.incomingDamage(e, target);
            double applied = Math.floor(total * 10 + 1e-9) / 10;
            beamRemainders[i] = Math.max(0, total - applied);
            if (applied > 0) e.damageBossFinal(target, applied, -p.id, Projectiles.FREEZING_RAY.styleId(), p.id);
            return;
        }
    }
    private boolean trailTouches(Engine e, CombatTarget target) {
        for (int i = 0; i < TRAIL_LIMIT; i++) if (trailUntil[i] > e.motionTick && target.touches(trailX[i], trailY[i], TRAIL_RADIUS)) return true;
        return false;
    }
    static void collectSlowing(Engine e) {
        for (CombatTarget target : e.targets.all()) {
            if (!target.eligible()) continue;
            var f = target.effects;
            int frost = f.stacks > 0 ? f.frostOwner : 0;
            int freeze = e.motionTick < f.freezeUntil && f.freezePower > 0 ? f.freezeOwner : 0;
            if (frost != 0 && e.statistics.tracksSlow(frost)) e.statistics.slowed(frost);
            if (freeze != 0 && freeze != frost && e.statistics.tracksSlow(freeze)) e.statistics.slowed(freeze);
            for (Engine.Player p : e.players.values()) if (p.id != frost && p.id != freeze && p.alive()
                    && e.statistics.tracksSlow(p.id) && p.kit.targetScale(e, p, target) < 1) e.statistics.slowed(p.id);
        }
    }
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
            f.freezeOwner = p.id;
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
        return e.motionTick < mistUntil && target.touches(mistX, mistY, Upgrades.mistRadius(p)) || trailTouches(e, target) ? .5 : 1;
    }
    @Override void area(ByteBuffer out) { out.putFloat((float)mistX).putFloat((float)mistY).putInt(mistUntil); }
    static int frameBytes(Engine e) {
        int bytes = 0;
        boolean needed = false;
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Cryo c) {
            needed |= p.equipped != MetaProgress.Node.FROST;
            bytes += 28;
            for (int until : c.trailUntil) if (until > e.motionTick) bytes += 12;
        }
        return !needed ? 0 : 8 + bytes;
    }
    static void frame(Engine e, ByteBuffer out) {
        int count = 0; for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Cryo) count++;
        out.putInt(MAGIC).putInt(count);
        for (Engine.Player p : e.players.values()) if (p.inRound && p.kit instanceof Cryo c) {
            boolean beam = p.alive() && p.fire && !p.stunned(e.motionTick) && c.beamUntil > e.motionTick;
            out.putInt(p.id).putInt(beam ? c.beamUntil : 0).putFloat((float)c.beamX).putFloat((float)c.beamY).putFloat((float)c.beamEndX).putFloat((float)c.beamEndY);
            int trails = 0; for (int until : c.trailUntil) if (until > e.motionTick) trails++;
            out.putInt(trails);
            for (int n = 0; n < TRAIL_LIMIT; n++) {
                int i = (c.trailNext + n) % TRAIL_LIMIT;
                if (c.trailUntil[i] > e.motionTick) out.putFloat((float)c.trailX[i]).putFloat((float)c.trailY[i]).putInt(c.trailUntil[i]);
            }
        }
    }
}
