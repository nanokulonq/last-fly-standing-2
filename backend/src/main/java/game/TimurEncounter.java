package game;

import static game.Engine.*;

/** Timur's complete fight, including Bruno, absorption and the joint finale. */
final class TimurEncounter implements BossEncounter {
    private static final int ABSORPTION_TICKS = 240, REVIVAL_TICKS = 180;
    public String id() { return "TIMUR"; }
    public HitBoss primaryBoss() { return HitBoss.TIMUR; }
    public java.util.List<CombatTarget> createTargets(Engine e) {
        return java.util.List.of(new CombatTarget.Primary(e) {
            boolean active() { return e.phase == Phase.FINAL || !e.bruno.active(); }
        }, new CombatTarget("TIMUR/bruno", HitBoss.BRUNO) {
            double x() { return e.bruno.x; }
            double y() { return Bruno.Y; }
            double radiusX() { return 70; }
            double radiusY() { return 53; }
            double hp() { return e.bruno.hp; }
            double maxHp() { return e.brunoMaxHp(); }
            boolean active() { return e.bruno.active(); }
            boolean vulnerable() { return e.bruno.active(); }
            double damage(double amount) { return e.encounter.damage(e, presentation, amount); }
        });
    }
    public void reset(Engine e) {
        e.phase = Phase.OPENING; e.phaseStarted = 0;
        e.rain.reset(e.settings); e.bruno.reset(e.settings); e.bruno.hp = e.brunoMaxHp(); e.turnstiles.reset();
    }
    public void clear(Engine e) { e.rain.reset(e.settings); e.turnstiles.reset(); }
    public boolean cinematic(Engine e) { return e.bruno.cinematic() || e.phase == Phase.ABSORPTION || e.phase == Phase.REVIVAL; }
    public boolean vulnerable(Engine e) { return e.bossHp > 0 && (e.phase == Phase.FINAL || !e.bruno.active()); }
    public boolean defeated(Engine e) { return e.bossHp <= 0 && e.phase == Phase.FINAL && e.bruno.hp <= 0; }
    public void advanceCutscene(Engine e) {
        if (e.bruno.cinematic()) {
            boolean outro = e.bruno.phase == Bruno.Phase.OUTRO;
            e.bruno.advanceCutscene(e);
            if (outro && !e.bruno.cinematic()) {
                e.enter(Phase.TURNSTILES);
                e.bossCooldown = e.tongueCooldown();
            }
        } else if (e.phase == Phase.ABSORPTION) {
            int age = e.tick - e.phaseStarted;
            e.bossHp = round(e.bossMaxHp() * (age / (double) ABSORPTION_TICKS));
            e.turnstiles.pull(e, age == ABSORPTION_TICKS);
            if (age == ABSORPTION_TICKS) {
                for (CombatTarget target : e.targets.all()) target.effects.resetFrost();
                e.bruno.revive(e);
                e.enter(Phase.REVIVAL);
            }
        } else if (e.tick - e.phaseStarted >= REVIVAL_TICKS) {
            e.enter(Phase.FINAL);
            e.bossCooldown = e.tongueCooldown();
            e.rain.nextSpawn = DT;
            e.bruno.resume(e);
        }
    }
    public void step(Engine e, double oldX, double oldY, double oldBrunoX) {
        if (vulnerable(e)) {
            if (e.classes.advance(e, e.targets.primary())) {
                e.kickCooldown = Math.max(0, e.kickCooldown - DT);
                e.stepTimur(); e.kick(oldX, oldY);
            } else {
                e.tongueStarted++;
                if (e.classes.scale(e, e.targets.primary()) > 0) {
                    if (e.tonguePhase == TonguePhase.EXTENDING || e.tonguePhase == TonguePhase.CHASING) e.damageTongue(e.tipX, e.tipY);
                    e.kick(e.bossX, e.bossY);
                }
            }
        }
        if (e.bruno.active()) {
            CombatTarget target = e.targets.get(HitBoss.BRUNO);
            if (e.classes.advance(e, target)) e.bruno.step(e);
            else {
                e.bruno.started++;
                for (Player p : e.players.values()) if (p.nextLaserHitTick > e.tick) p.nextLaserHitTick++;
                if (e.classes.scale(e, target) > 0) e.bruno.stationaryContact(e);
            }
        }
        if (e.phase == Phase.TURNSTILES) e.turnstiles.step(e);
        else e.rain.step(e, oldX, oldY);
    }
    public Contact contact(Engine e, Bullet shot, double nx, double ny, double oldX, double oldY, double oldBrunoX) {
        double entry = e.bossHp > 0 ? ellipseEntry((shot.x - oldX) / 53, (shot.y - oldY) / 105,
                (nx - e.bossX) / 53, (ny - e.bossY) / 105) : Double.POSITIVE_INFINITY;
        double gem = e.bruno.active() ? e.bruno.entry(shot.x, shot.y, nx, ny, oldBrunoX) : Double.POSITIVE_INFINITY;
        return gem < entry ? new Contact(HitBoss.BRUNO, gem) : new Contact(primaryBoss(), entry);
    }
    public double damage(Engine e, HitBoss boss, double amount) {
        double damage;
        if (boss == HitBoss.BRUNO) {
            damage = Math.min(e.bruno.hp, round(amount));
            e.bruno.hp = round(e.bruno.hp - damage);
            if (e.bruno.hp <= 0) {
                if (e.phase == Phase.FINAL) e.bruno.defeat(e);
                else { e.bruno.outro(e); e.beginCutscene(true); }
            }
        } else if (boss != primaryBoss() || !vulnerable(e)) {
            damage = 0;
        } else {
            boolean canSummon = e.bruno.phase == Bruno.Phase.DORMANT;
            double threshold = e.bossMaxHp() / 2;
            damage = Math.min(e.bossHp, round(amount));
            // A lethal opening hit must still leave Timur alive for the final phase.
            if (canSummon && damage >= e.bossHp) damage = round(Math.max(0, e.bossHp - Math.min(1, threshold)));
            e.bossHp = round(e.bossHp - damage);
            if (canSummon && e.bossHp > 0 && e.bossHp <= threshold) { e.bruno.intro(e); e.beginCutscene(false); }
            if (e.bossHp <= 0) {
                if (e.phase == Phase.TURNSTILES) {
                    e.enter(Phase.ABSORPTION); e.turnstiles.beginPull(e); e.beginCutscene(true);
                } else e.resetTongue();
            }
        }
        return damage;
    }
}
