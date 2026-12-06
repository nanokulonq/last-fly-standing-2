package game;

import java.nio.ByteBuffer;

final class Queen extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("QUEEN", 1, Engine.MAX_PLAYERS, Projectiles.QUEEN, Queen::new,
            ClassSettings::queenDamageMultiplier, ClassSettings::queenQCooldown, ClassSettings::queenECooldown);
    static final int MAGIC = 0x51554531, MOLT_TICKS_PER_COMPANION = 120, SHELL_LIMIT = 4;
    private static final int SHELL_BYTES = 28;
    private static final double SHELL_HP = .10;
    int brood, broodAt;
    private int lastStandUntil;
    private Shell[] shells;

    Queen() { super(DEFINITION); }

    @Override void resetState(ClassSettings settings, int now) {
        brood = 1;
        broodAt = now + settings.broodTicks();
        lastStandUntil = 0;
    }

    @Override void prepared(Engine e, Engine.Player p) { broodAt = e.motionTick + Upgrades.broodTicks(e, p); }

    @Override void step(Engine e, Engine.Player p) {
        int cap = Upgrades.broodCap(e, p);
        if (e.motionTick >= broodAt) {
            brood = Math.min(cap, brood + 1);
            prepared(e, p);
        }
        if (brood == cap) e.statistics.queenFull(p.id);
    }

    @Override void hurt(Engine e, Engine.Player p, double actual) {
        if (brood > 0) {
            if (p.alive()) e.statistics.queenSurvivedHit(p.id);
            if (p.equipped != MetaProgress.Node.IMMORTALITY) brood--;
        }
        prepared(e, p);
    }
    @Override double receivedDamageMultiplier(Engine e, Engine.Player p) {
        if (!p.equipped.swarmDefense()) return 1;
        double reduction = Upgrades.value(e, p, Upgrades.Card.TIGHT_FORMATION) / 100;
        return Math.pow(1 - reduction, brood);
    }

    @Override boolean surviveLethal(Engine e, Engine.Player p) {
        if (p.equipped != MetaProgress.Node.LAST_STAND || brood == 0) return false;
        brood--;
        prepared(e, p);
        lastStandUntil = e.motionTick + Upgrades.ticks(Upgrades.value(e, p, Upgrades.Card.LAST_BULWARK));
        p.invulnerableUntil = Math.max(p.invulnerableUntil, lastStandUntil);
        return true;
    }

    @Override void castQ(Engine e, Engine.Player p, double x, double y) {
        if (brood == 0) return;
        CombatTarget target = e.targets.nearestEligible(p.x, p.y);
        if (target == null || target.swarm.active(e.motionTick)) return;
        target.swarm.launch(e.motionTick, p, brood);
        qReady = e.motionTick + e.settings.classes().qTicks(kind);
        sacrifice(e, p);
    }

    @Override void castE(Engine e, Engine.Player p, double x, double y) {
        if (brood == 0) return;
        if (shells == null) shells = new Shell[SHELL_LIMIT];
        for (int i = 0; i < shells.length; i++) {
            if (shells[i] != null && shells[i].target.alive()) continue;
            double maxHp = Upgrades.maxHp(e, p) * SHELL_HP;
            var target = e.spawnTaunt(p, "Shell", maxHp);
            shells[i] = new Shell(target, maxHp);
            eReady = e.motionTick + e.settings.classes().eTicks(kind);
            eUntil = e.motionTick + MOLT_TICKS_PER_COMPANION * brood;
            sacrifice(e, p);
            return;
        }
    }

    private void sacrifice(Engine e, Engine.Player p) {
        brood = 0;
        prepared(e, p);
    }

    @Override boolean damageImmune(Engine e) { return e.motionTick < eUntil || e.motionTick < lastStandUntil; }
    @Override double rate(Engine e, Engine.Player p) { return e.motionTick < eUntil ? 2 : 1; }
    @Override double autoRate(Engine e, Engine.Player p) {
        return rate(e, p) * Upgrades.queenAutoRateMultiplier(p.upgrades.count(Upgrades.Card.WATCH_VOLLEY));
    }
    @Override double damage(Engine e, Engine.Player p) { return e.motionTick < eUntil ? 2 : 1; }

    @Override boolean autoFire(Engine e, Engine.Player p) {
        return p.equipped == MetaProgress.Node.LOCKED_IN && brood > 0 && e.targets.nearestEligible(p.x, p.y) != null;
    }

    @Override void shoot(Engine e, Engine.Player p) { shootCompanions(e, p, null); }

    @Override void autoShoot(Engine e, Engine.Player p) {
        CombatTarget target = e.targets.nearestEligible(p.x, p.y);
        if (target != null) shootCompanions(e, p, target);
    }

    private void shootCompanions(Engine e, Engine.Player p, CombatTarget target) {
        Projectiles.Definition projectile = p.equipped.swarmOffense() ? Projectiles.GUIDED_COMPANION : Projectiles.COMPANION;
        double damage = Classes.damage(e, p) * Upgrades.value(e, p, Upgrades.Card.SELECT_BROOD);
        for (int i = 0; i < brood && e.projectileCount() < Engine.CAP; i++) {
            double a = e.motionTick * Engine.DT * 2 + i * Math.PI * 2 / brood;
            double x = p.x + Math.cos(a) * 65, y = p.y + Math.sin(a) * 65;
            double angle = target == null ? p.angle : Math.atan2(target.y() - y, target.x() - x);
            e.spawnOwned(p, x, y, angle, damage, projectile);
        }
    }

    @Override void hit(Engine e, Engine.Player p, Engine.Bullet shot, CombatTarget target, long life, double actual) {
        if (target == null || e.state != Engine.State.PLAYING) return;
        boolean companion = shot.definition == Projectiles.COMPANION || shot.definition == Projectiles.GUIDED_COMPANION;
        if (!companion && shot.definition != Projectiles.QUEEN) return;
        e.statistics.queenHit(p.id, companion, brood == 0);
        if (brood == 0 && p.equipped == MetaProgress.Node.REPLACEMENT) {
            brood = 1;
            prepared(e, p);
        }
    }

    @Override void clearDeployables() {
        if (shells == null) return;
        for (int i = 0; i < shells.length; i++) {
            if (shells[i] != null) shells[i].target.inRound = false;
            shells[i] = null;
        }
    }

    @Override void resources(ByteBuffer out) { out.putInt(0).putInt(brood).putInt(0); }

    private record Shell(Engine.Player target, double maxHp) {
        void frame(ByteBuffer out, int owner) {
            out.putInt(target.id - Integer.MIN_VALUE).putInt(owner)
                    .putFloat((float) target.x).putFloat((float) target.y).putFloat((float) target.angle)
                    .putFloat((float) target.hp).putFloat((float) maxHp);
        }
    }

    static int frameBytes(Engine e) {
        if (e.state != Engine.State.PLAYING || e.waveCleared) return 0;
        int bytes = 0;
        for (CombatTarget target : e.targets.all())
            if (target.swarm.visible(e.motionTick, target)) bytes += SwarmStrike.RECORD_BYTES;
        for (Engine.Player p : e.players.values()) if (p.kit instanceof Queen queen && queen.shells != null)
            for (Shell shell : queen.shells) if (shell != null && shell.target.alive()) bytes += SHELL_BYTES;
        return bytes == 0 ? 0 : 12 + bytes;
    }

    static void frame(Engine e, ByteBuffer out) {
        out.putInt(MAGIC);
        int strikesAt = out.position(), strikes = 0;
        out.putInt(0);
        for (CombatTarget target : e.targets.all()) if (target.swarm.visible(e.motionTick, target)) {
            target.swarm.frame(out, target);
            strikes++;
        }
        out.putInt(strikesAt, strikes);
        int shellsAt = out.position(), count = 0;
        out.putInt(0);
        for (Engine.Player p : e.players.values()) if (p.kit instanceof Queen queen && queen.shells != null)
            for (Shell shell : queen.shells) if (shell != null && shell.target.alive()) {
                shell.frame(out, p.id);
                count++;
            }
        out.putInt(shellsAt, count);
    }
}
