package game;

import java.nio.ByteBuffer;
import java.util.*;

import static game.Engine.*;

/** Timur's complete fight, including Bruno, absorption and the joint finale. */
final class TimurEncounter extends TongueAttack implements BossEncounter {
    enum Phase { OPENING, TURNSTILES, ABSORPTION, REVIVAL, FINAL }
    enum TonguePhase { IDLE, WARNING, EXTENDING, CHASING, RETRACTING }
    static final double WARNING = .6, LOCK_AT = .42, CHASE = .65, RETRACT = .25;
    static final double MOUTH_X = 1.2, MOUTH_Y = -26.4, TONGUE_RADIUS = 9;
    static final int DISPLACE_TICKS = 15, KICK_FRAME_BYTES = 8;
    static final double KICK_RADIUS = 90, KICK_COOLDOWN = 1;
    private final Body body = new Body();
    final ArrowRain rain = new ArrowRain();
    final Turnstiles turnstiles = new Turnstiles();
    final Bruno bruno = new Bruno();
    private final List<ArenaHazards.Source> sources = List.of(rain, turnstiles);
    Phase phase = Phase.OPENING;
    int phaseStarted;
    int tongueReadyAt, kickReadyAt;
    double bossCooldown, kickCooldown;
    boolean kickLeft;
    private double oldX, oldY, oldBrunoX, oldBrunoY;
    static final int SPECIAL_INTERVAL = 300, ATTACK_GAP = 30, ATTACK_FRAME_BYTES = 28;
    final TongueAttack[] volley = new TongueAttack[MAX_PLAYERS];
    private final Set<Integer> volleyHits = new HashSet<>();
    int volleyIn = SPECIAL_INTERVAL, volleyReadyAt, volleySerial;
    private int tonguePause;
    TimurEncounter() { for (int i = 0; i < volley.length; i++) volley[i] = new TongueAttack(volleyHits); }
    boolean volleyActive() {
        for (TongueAttack tongue : volley) if (tongue.tonguePhase != TonguePhase.IDLE) return true;
        return false;
    }
    private void stepVolley(Engine e) {
        volleyIn = Math.max(0, volleyIn - 1);
        if (volleyActive()) {
            for (TongueAttack tongue : volley) if (tongue.tonguePhase != TonguePhase.IDLE) tongue.stepTongue(e, false);
            if (!volleyActive()) tonguePause = ATTACK_GAP;
            return;
        }
        if (volleyReadyAt > 0) {
            if (e.motionTick < volleyReadyAt) return;
            volleyReadyAt = 0; volleyIn = 0;
        }
        // A due volley waits for the entire ordinary strike and its recovery gap.
        if (volleyIn == 0 && tonguePhase == TonguePhase.IDLE && tonguePause == 0) {
            volleyIn = SPECIAL_INTERVAL; volleySerial++; volleyHits.clear();
            int i = 0;
            for (Player p : e.players.values()) if (p.alive()) volley[i++].beginTongue(e, p, p.id, volleySerial);
        }
    }
    public Body body() { return body; }
    public List<ArenaHazards.Source> hazards() { return sources; }
    double tongueCooldown(Engine e) { return e.settings.tongueCooldown(); }
    void enter(Engine e, Phase next) { if (phase != next) e.targets.nextStage(); phase = next; phaseStarted = e.tick; }
    public boolean pickupBlocked(Engine e, double x, double y) {
        return BossEncounter.super.pickupBlocked(e, x, y) || bruno.active() && Math.hypot(x-bruno.x,y-bruno.y) < 130;
    }
    public void pause(Engine e, boolean clearShots) { resetTongue(e); if (clearShots) rain.clear(); }
    private static final int ABSORPTION_TICKS = 240, REVIVAL_TICKS = 180;
    public String id() { return "TIMUR"; }
    public HitBoss primaryBoss() { return HitBoss.TIMUR; }
    public double maxHp(Engine e) { return e.combat().timurHp(); }
    public java.util.List<CombatTarget> createTargets(Engine e) {
        return java.util.List.of(new CombatTarget.Primary(e) {
            boolean active() { return phase == Phase.FINAL || !bruno.active(); }
            void interruptAttacks(Engine engine, int now) { interruptTimur(engine, now); }
        }, new CombatTarget("TIMUR/bruno", HitBoss.BRUNO) {
            double x() { return bruno.x; }
            double y() { return bruno.y; }
            double radiusX() { return 70; }
            double radiusY() { return 53; }
            double hp() { return bruno.hp; }
            double maxHp() { return e.combat().brunoHp(); }
            boolean active() { return bruno.active(); }
            boolean vulnerable() { return bruno.active(); }
            double damage(double amount) { return e.encounter.damage(e, presentation, amount); }
            void interruptAttacks(Engine engine, int now) { bruno.interrupt(engine, now); }
        });
    }
    public void reset(Engine e) {
        phase = Phase.OPENING; phaseStarted = 0;
        bossCooldown = e.settings.tongueCooldown(); attackId = volleySerial = 0; resetTongue(e);
        rain.reset(e.settings); bruno.reset(e.settings); bruno.hp = e.combat().brunoHp(); turnstiles.reset();
    }
    public void clear(Engine e) { rain.reset(e.settings); turnstiles.reset(); resetTongue(e); bruno.resetSpin(e.tick); }
    public boolean cinematic(Engine e) { return bruno.cinematic() || phase == Phase.ABSORPTION || phase == Phase.REVIVAL; }
    public boolean vulnerable(Engine e) { return e.body().hp > 0 && (phase == Phase.FINAL || !bruno.active()); }
    public boolean defeated(Engine e) { return e.body().hp <= 0 && phase == Phase.FINAL && bruno.hp <= 0; }
    public void advanceCutscene(Engine e) {
        if (bruno.cinematic()) {
            boolean outro = bruno.phase == Bruno.Phase.OUTRO;
            bruno.advanceCutscene(e);
            if (outro && !bruno.cinematic()) {
                enter(e, Phase.TURNSTILES);
                bossCooldown = tongueCooldown(e);
            }
        } else if (phase == Phase.ABSORPTION) {
            int age = e.tick - phaseStarted;
            e.body().hp = round(e.bossMaxHp() * (age / (double) ABSORPTION_TICKS));
            turnstiles.pull(e, age == ABSORPTION_TICKS);
            if (age == ABSORPTION_TICKS) {
                for (CombatTarget target : e.targets.all()) target.effects.resetFrost();
                bruno.revive(e);
                enter(e, Phase.REVIVAL);
            }
        } else if (e.tick - phaseStarted >= REVIVAL_TICKS) {
            enter(e, Phase.FINAL);
            bossCooldown = tongueCooldown(e);
            rain.nextSpawn = DT;
            bruno.resume(e);
        }
    }
    public void step(Engine e) {
        oldX = body.x; oldY = body.y; oldBrunoX = bruno.x; oldBrunoY = bruno.y;
        if (vulnerable(e)) {
            if (e.classes.advance(e, e.targets.primary())) {
                kickCooldown = Math.max(0, kickCooldown - DT);
                tonguePause = Math.max(0, tonguePause - 1);
                stepVolley(e); stepTimur(e); kick(e, oldX, oldY);
            } else {
                tongueStarted++;
                for (TongueAttack tongue : volley) tongue.tongueStarted++;
                if (e.classes.scale(e, e.targets.primary()) > 0) {
                    if (tonguePhase == TonguePhase.EXTENDING || tonguePhase == TonguePhase.CHASING) damageTongue(e, tipX, tipY);
                    for (TongueAttack tongue : volley)
                        if (tongue.tonguePhase == TonguePhase.EXTENDING || tongue.tonguePhase == TonguePhase.CHASING)
                            tongue.damageTongue(e, tongue.tipX, tongue.tipY);
                    kick(e, e.body().x, e.body().y);
                }
            }
        }
        if (bruno.active()) {
            CombatTarget target = e.targets.get(HitBoss.BRUNO);
            if (e.classes.advance(e, target)) bruno.step(e);
            else {
                bruno.started++; bruno.spinStarted++;
                for (Player p : e.players.values()) if (p.nextLaserHitTick > e.tick) p.nextLaserHitTick++;
                if (e.classes.scale(e, target) > 0) bruno.stationaryContact(e);
            }
        }
        if (phase == Phase.TURNSTILES) turnstiles.step(e);
        else rain.step(e, oldX, oldY, phase == Phase.FINAL);
    }
    public Contact contact(Engine e, Bullet shot, double nx, double ny) {
        return contact(e, shot, nx, ny, 0);
    }
    public Contact contact(Engine e, Bullet shot, double nx, double ny, double padding) {
        double entry = e.body().hp > 0 ? ellipseEntry((shot.x - oldX) / (53 + padding), (shot.y - oldY) / (105 + padding),
                (nx - e.body().x) / (53 + padding), (ny - e.body().y) / (105 + padding)) : Double.POSITIVE_INFINITY;
        double gem = bruno.active() ? bruno.entry(shot.x, shot.y, nx, ny, oldBrunoX, oldBrunoY, padding) : Double.POSITIVE_INFINITY;
        return gem < entry ? new Contact(HitBoss.BRUNO, gem) : new Contact(primaryBoss(), entry);
    }
    public double damage(Engine e, HitBoss boss, double amount) {
        double damage;
        if (boss == HitBoss.BRUNO) {
            damage = Math.min(bruno.hp, round(amount));
            bruno.hp = round(bruno.hp - damage);
            if (bruno.hp <= 0) {
                if (phase == Phase.FINAL) bruno.defeat(e);
                else { bruno.outro(e); e.beginCutscene(true); }
            }
        } else if (boss != primaryBoss() || !vulnerable(e)) {
            damage = 0;
        } else {
            boolean canSummon = bruno.phase == Bruno.Phase.DORMANT;
            double threshold = e.bossMaxHp() / 2;
            damage = Math.min(e.body().hp, round(amount));
            // A lethal opening hit must still leave Timur alive for the final phase.
            if (canSummon && damage >= e.body().hp) damage = round(Math.max(0, e.body().hp - Math.min(1, threshold)));
            e.body().hp = round(e.body().hp - damage);
            if (canSummon && e.body().hp > 0 && e.body().hp <= threshold) { bruno.intro(e); e.beginCutscene(false); }
            if (e.body().hp <= 0) {
                if (phase == Phase.TURNSTILES) {
                    enter(e, Phase.ABSORPTION); turnstiles.beginPull(e); e.beginCutscene(true);
                } else resetTongue(e);
            }
        }
        return damage;
    }
    public int arenaFrameBytes(Engine e, boolean snapshot) {
        return rain.frameBytes(snapshot) + Bruno.FRAME_BYTES
                + turnstiles.frameBytes(snapshot, phase == Phase.ABSORPTION) + KICK_FRAME_BYTES;
    }
    public void attackFrame(Engine e, ByteBuffer out) {
        tongueFrame(e, out);
    }
    public void flightFrame(Engine e, ByteBuffer out, boolean snapshot) { rain.frame(out, e.motionTick, snapshot); bruno.frame(out, e.tick); }
    public int frameSectionId() { return FrameSections.TIMUR_ATTACKS; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) {
        int count = 0;
        for (TongueAttack tongue : volley) if (tongue.tonguePhase != TonguePhase.IDLE) count++;
        return ATTACK_FRAME_BYTES + count * 32;
    }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.TIMUR_ATTACKS).putFloat((float)bruno.y);
        out.putInt(bruno.spinPhase).putFloat((float)((e.tick - bruno.spinStarted) * DT));
        out.putFloat((float)bruno.spinLeft).putFloat((float)bruno.spinRight);
        int count = 0;
        for (TongueAttack tongue : volley) if (tongue.tonguePhase != TonguePhase.IDLE) count++;
        out.putInt(count);
        for (TongueAttack tongue : volley) if (tongue.tonguePhase != TonguePhase.IDLE) tongue.tongueFrame(e, out);
    }
    public void phaseFrame(Engine e, ByteBuffer out, boolean snapshot) {
        turnstiles.frame(e, out, snapshot, phase, phaseStarted);
        out.putFloat((float)(kickCooldown > 0 ? KICK_COOLDOWN - kickCooldown : -1)).putInt(kickLeft ? 1 : 0);
    }
    void resetTongue(Engine e) {
        resetStrike(e);
        for (TongueAttack tongue : volley) tongue.resetStrike(e);
        volleyIn = SPECIAL_INTERVAL; volleyReadyAt = 0;
        tonguePause = 0;
        kickCooldown = 0; kickLeft = false;
        tongueReadyAt = kickReadyAt = 0;
        for (Player p : e.players.values()) clearDisplacement(p);
    }
    private void interruptTimur(Engine e, int now) {
        int previousVolleyIn = volleyIn, previousVolleyReady = volleyReadyAt;
        boolean multi = volleyActive();
        boolean tongue = tonguePhase != TonguePhase.IDLE;
        boolean kicking = kickCooldown > 0;
        int previousTongueReady = tongueReadyAt, previousKickReady = kickReadyAt;
        int previousPause = tonguePause;
        resetTongue(e);
        tonguePause = previousPause;
        tongueReadyAt = tongue ? now + KirillSettings.ticks(tongueCooldown(e)) : previousTongueReady;
        if (multi) volleyReadyAt = now + SPECIAL_INTERVAL;
        else { volleyIn = previousVolleyIn; volleyReadyAt = previousVolleyReady; }
        if (tongue) bossCooldown = tongueCooldown(e);
        kickReadyAt = kicking ? now + KirillSettings.ticks(KICK_COOLDOWN) : previousKickReady;
    }
    static void displace(Engine e, Player p, double dx, double dy) {
        p.forcedVx = dx / (DISPLACE_TICKS * DT); p.forcedVy = dy / (DISPLACE_TICKS * DT);
        p.forcedUntil = e.motionTick + DISPLACE_TICKS + 1;
    }
    void kick(Engine e, double oldBossX, double oldBossY) {
        if (!e.targets.canAct(e.targets.primary()) || e.motionTick < kickReadyAt || kickCooldown > 1e-9 || e.settings.bossKickDistance() == 0) return;
        boolean kicked = false;
        double closest = Double.POSITIVE_INFINITY;
        int closestId = Integer.MAX_VALUE;
        for (Player p : e.damageTargets) {
            if (!e.targets.canAct(e.targets.primary())) break;
            if (!e.vulnerable(p) || e.motionTick < p.forcedUntil) continue;
            if (!intersects(p.beforeX - oldBossX, p.beforeY - oldBossY,
                    p.x - body().x, p.y - body().y, 0, 0, KICK_RADIUS)) continue;
            double dx = p.x - body().x, dy = p.y - body().y, distance = Math.hypot(dx, dy);
            if (distance < closest || distance == closest && p.id < closestId) {
                closest = distance; closestId = p.id; kickLeft = dx < 0;
            }
            if (distance < 1e-9) { dx = Math.cos(body().angle); dy = Math.sin(body().angle); distance = 1; }
            Classes.hurt(e, p, e.combat().kick());
            if (p.id > 0 && e.targets.canAct(e.targets.primary()) && e.vulnerable(p)) displace(e, p, dx / distance * e.settings.bossKickDistance(), dy / distance * e.settings.bossKickDistance());
            kicked = true;
        }
        if (kicked) kickCooldown = KICK_COOLDOWN;
    }
    private Player nearestToMouth(Engine e) {
        int decoy = e.pickups.decoyTarget(e, body().x + MOUTH_X, body().y + MOUTH_Y);
        if (decoy != 0) return e.pickups.target(e, decoy);
        Player nearest = null; double best = Double.POSITIVE_INFINITY;
        for (Player p : e.players.values()) if (p.alive()) {
            double d = Math.hypot(p.x - body().x - MOUTH_X, p.y - body().y - MOUTH_Y);
            if (d < best) { best = d; nearest = p; }
        }
        return nearest;
    }
    void stepTimur(Engine e) {
        double mouthX = body().x + MOUTH_X, mouthY = body().y + MOUTH_Y;
        if (tonguePhase == TonguePhase.IDLE) {
            Player victim = nearestToMouth(e);
            if (victim == null) return;
            target = victim.id == 0 ? e.pickups.decoyTarget(e,mouthX,mouthY) : victim.id;
            body().angle = Math.atan2(victim.y - mouthY, victim.x - mouthX);
            if (tongueReadyAt > 0) {
                bossCooldown = Math.max(0, (tongueReadyAt - e.motionTick) * DT);
                if (bossCooldown == 0) tongueReadyAt = 0;
            } else bossCooldown = Math.max(0, bossCooldown - DT);
            if (bossCooldown <= 1e-9 && !volleyActive() && tonguePause == 0) {
                tongueHits.clear();
                beginTongue(e, victim, target, attackId + 1);
            } else if (!volleyActive()) {
                double move = Math.min(e.settings.bossSpeed() * DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, Math.hypot(victim.x - body().x, victim.y - body().y) - 85));
                body().x = clamp(body().x + Math.cos(body().angle) * move, 60, ArenaBounds.WIDTH - 60);
                body().y = clamp(body().y + Math.sin(body().angle) * move, 110, ArenaBounds.HEIGHT - 110);
                tipX = body().x + MOUTH_X; tipY = body().y + MOUTH_Y;
            }
            return;
        }
        stepTongue(e, true);
        if (tonguePhase == TonguePhase.IDLE) {
            bossCooldown = tongueCooldown(e);
            tonguePause = ATTACK_GAP;
        }
    }
}
