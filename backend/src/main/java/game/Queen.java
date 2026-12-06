package game;

import java.nio.ByteBuffer;

final class Queen extends FlyClass {
    static final ClassDefinition DEFINITION = new ClassDefinition("QUEEN", 1, Engine.MAX_PLAYERS, Projectiles.QUEEN, Queen::new,
            ClassSettings::queenDamageMultiplier, ClassSettings::queenQCooldown, ClassSettings::queenECooldown);
    static final int MAGIC = 0x51554531, MOLT_TICKS_PER_COMPANION = 120, SHELL_LIMIT = 4;
    private static final int SHELL_BYTES = 28;
    private static final double SHELL_HP = .10;
    int brood, broodAt;
    private Shell[] shells;

    Queen() { super(DEFINITION); }

    @Override void resetState(ClassSettings settings, int now) {
        brood = 1;
        broodAt = now + settings.broodTicks();
    }

    @Override void prepared(Engine e, Engine.Player p) { broodAt = e.motionTick + Upgrades.broodTicks(e, p); }

    @Override void step(Engine e, Engine.Player p) {
        if (e.motionTick >= broodAt) {
            brood = Math.min(Upgrades.broodCap(e, p), brood + 1);
            prepared(e, p);
        }
    }

    @Override void hurt(Engine e, Engine.Player p, double actual) {
        brood = Math.max(0, brood - 1);
        prepared(e, p);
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

    @Override boolean damageImmune(Engine e) { return e.motionTick < eUntil; }
    @Override double rate(Engine e, Engine.Player p) { return damageImmune(e) ? 2 : 1; }
    @Override double damage(Engine e, Engine.Player p) { return damageImmune(e) ? 2 : 1; }

    @Override void shoot(Engine e, Engine.Player p) {
        double damage = Classes.damage(e, p) * Upgrades.value(e, p, Upgrades.Card.SELECT_BROOD);
        for (int i = 0; i < brood && e.projectileCount() < Engine.CAP; i++) {
            double a = e.motionTick * Engine.DT * 2 + i * Math.PI * 2 / brood;
            e.spawnOwned(p, p.x + Math.cos(a) * 65, p.y + Math.sin(a) * 65, damage);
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
