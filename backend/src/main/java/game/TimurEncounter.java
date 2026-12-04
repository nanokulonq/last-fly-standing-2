package game;

import java.nio.ByteBuffer;
import java.util.*;

import static game.Engine.*;

/** Timur's complete fight, including Bruno, absorption and the joint finale. */
final class TimurEncounter implements BossEncounter {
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
    int phaseStarted, target, tongueStarted, attackId;
    int tongueReadyAt, kickReadyAt;
    double bossCooldown, strikeX, strikeY, tipX, tipY, kickCooldown;
    boolean kickLeft;
    TonguePhase tonguePhase = TonguePhase.IDLE;
    private double retractX, retractY, oldX, oldY, oldBrunoX, oldBrunoY;
    private boolean strikeLocked;
    private final Set<Integer> tongueHits = new HashSet<>();
    public Body body() { return body; }
    public List<ArenaHazards.Source> hazards() { return sources; }
    double tongueCooldown(Engine e) { return phase == Phase.TURNSTILES ? .5 : e.settings.tongueCooldown(); }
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
        bossCooldown = e.settings.tongueCooldown(); attackId = 0; resetTongue(e);
        rain.reset(e.settings); bruno.reset(e.settings); bruno.hp = e.combat().brunoHp(); turnstiles.reset();
    }
    public void clear(Engine e) { rain.reset(e.settings); turnstiles.reset(); resetTongue(e); }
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
                stepTimur(e); kick(e, oldX, oldY);
            } else {
                tongueStarted++;
                if (e.classes.scale(e, e.targets.primary()) > 0) {
                    if (tonguePhase == TonguePhase.EXTENDING || tonguePhase == TonguePhase.CHASING) damageTongue(e, tipX, tipY);
                    kick(e, e.body().x, e.body().y);
                }
            }
        }
        if (bruno.active()) {
            CombatTarget target = e.targets.get(HitBoss.BRUNO);
            if (e.classes.advance(e, target)) bruno.step(e);
            else {
                bruno.started++;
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
        out.putInt(tonguePhase.ordinal()).putFloat((float)((e.tick - tongueStarted) * DT)).putInt(target).putInt(attackId);
        out.putFloat((float)strikeX).putFloat((float)strikeY).putFloat((float)tipX).putFloat((float)tipY);
    }
    public void flightFrame(Engine e, ByteBuffer out, boolean snapshot) { rain.frame(out, e.motionTick, snapshot); bruno.frame(out, e.tick); }
    public int frameSectionId() { return FrameSections.BRUNO_POSITION; }
    public int frameBytes(Engine e, int actors, boolean snapshot, double scale) { return Bruno.POSITION_FRAME_BYTES; }
    public void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(FrameSections.BRUNO_POSITION).putFloat((float)bruno.y);
    }
    public void phaseFrame(Engine e, ByteBuffer out, boolean snapshot) {
        turnstiles.frame(e, out, snapshot, phase, phaseStarted);
        out.putFloat((float)(kickCooldown > 0 ? KICK_COOLDOWN - kickCooldown : -1)).putInt(kickLeft ? 1 : 0);
    }
    void resetTongue(Engine e) {
        tonguePhase = TonguePhase.IDLE; tongueStarted = e.tick; target = 0;
        tipX = strikeX = body().x + MOUTH_X; tipY = strikeY = body().y + MOUTH_Y;
        strikeLocked = false; tongueHits.clear();
        kickCooldown = 0; kickLeft = false;
        tongueReadyAt = kickReadyAt = 0;
        for (Player p : e.players.values()) clearDisplacement(p);
    }
    private void interruptTimur(Engine e, int now) {
        boolean tongue = tonguePhase != TonguePhase.IDLE;
        boolean kicking = kickCooldown > 0;
        int previousTongueReady = tongueReadyAt, previousKickReady = kickReadyAt;
        resetTongue(e);
        tongueReadyAt = tongue ? now + KirillSettings.ticks(tongueCooldown(e)) : previousTongueReady;
        if (tongue) bossCooldown = tongueCooldown(e);
        kickReadyAt = kicking ? now + KirillSettings.ticks(KICK_COOLDOWN) : previousKickReady;
    }
    private void displace(Engine e, Player p, double dx, double dy) {
        p.forcedVx = dx / (DISPLACE_TICKS * DT); p.forcedVy = dy / (DISPLACE_TICKS * DT);
        p.forcedUntil = e.motionTick + DISPLACE_TICKS + 1;
    }
    void kick(Engine e, double oldBossX, double oldBossY) {
        if (!e.targets.canAct(e.targets.primary()) || e.motionTick < kickReadyAt || kickCooldown > 1e-9 || e.settings.bossKickDistance() == 0) return;
        boolean kicked = false;
        double closest = Double.POSITIVE_INFINITY;
        int closestId = Integer.MAX_VALUE;
        for (Player p : e.players.values()) {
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
            if (e.targets.canAct(e.targets.primary()) && e.vulnerable(p)) displace(e, p, dx / distance * e.settings.bossKickDistance(), dy / distance * e.settings.bossKickDistance());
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
    private void phase(Engine e, TonguePhase next) { tonguePhase = next; tongueStarted = e.tick; }
    private void retract(Engine e) {
        retractX = tipX; retractY = tipY; phase(e, TonguePhase.RETRACTING);
    }
    void stepTimur(Engine e) {
        double mouthX = body().x + MOUTH_X, mouthY = body().y + MOUTH_Y;
        double age = (e.tick - tongueStarted) * DT;
        if (tonguePhase == TonguePhase.IDLE) {
            Player victim = nearestToMouth(e);
            if (victim == null) return;
            target = victim.id == 0 ? e.pickups.decoyTarget(e,mouthX,mouthY) : victim.id;
            body().angle = Math.atan2(victim.y - mouthY, victim.x - mouthX);
            if (tongueReadyAt > 0) {
                bossCooldown = Math.max(0, (tongueReadyAt - e.motionTick) * DT);
                if (bossCooldown == 0) tongueReadyAt = 0;
            } else bossCooldown = Math.max(0, bossCooldown - DT);
            if (bossCooldown <= 1e-9) {
                attackId++; tongueHits.clear(); strikeLocked = false;
                strikeX = victim.x; strikeY = victim.y; tipX = mouthX; tipY = mouthY;
                phase(e, TonguePhase.WARNING);
            } else {
                double move = Math.min(e.settings.bossSpeed() * DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, Math.hypot(victim.x - body().x, victim.y - body().y) - 85));
                body().x = clamp(body().x + Math.cos(body().angle) * move, 60, ArenaBounds.WIDTH - 60);
                body().y = clamp(body().y + Math.sin(body().angle) * move, 110, ArenaBounds.HEIGHT - 110);
                tipX = body().x + MOUTH_X; tipY = body().y + MOUTH_Y;
            }
            return;
        }
        Player victim = e.pickups.target(e, target);
        if (tonguePhase != TonguePhase.RETRACTING && (victim == null || !victim.alive())) {
            // Do not transfer an in-progress attack to another fly.
            retract(e); return;
        }
        double oldX = tipX, oldY = tipY;
        switch (tonguePhase) {
            case WARNING -> {
                if (!strikeLocked) {
                    // Sample the exact lock instant inside the fixed step that crosses it.
                    double t = clamp((LOCK_AT - (age - DT)) / DT, 0, 1);
                    strikeX = victim.beforeX + (victim.x - victim.beforeX) * t;
                    strikeY = victim.beforeY + (victim.y - victim.beforeY) * t;
                    if (age + 1e-9 >= LOCK_AT) strikeLocked = true;
                }
                body().angle = Math.atan2(strikeY - mouthY, strikeX - mouthX);
                if (age + 1e-9 >= WARNING) phase(e, TonguePhase.EXTENDING);
            }
            case EXTENDING -> {
                double t = Math.min(1, age / e.settings.tongueExtendDuration());
                tipX = mouthX + (strikeX - mouthX) * t; tipY = mouthY + (strikeY - mouthY) * t;
                damageTongue(e, oldX, oldY);
                if (age + 1e-9 >= e.settings.tongueExtendDuration()) phase(e, TonguePhase.CHASING);
            }
            case CHASING -> {
                double dx = victim.x - tipX, dy = victim.y - tipY, distance = Math.hypot(dx, dy);
                double move = Math.min(distance, e.settings.tongueChaseSpeed() * DT);
                if (distance > 0) { tipX += dx / distance * move; tipY += dy / distance * move; }
                damageTongue(e, oldX, oldY);
                if (age + 1e-9 >= CHASE || victim.hp <= 0) retract(e);
            }
            case RETRACTING -> {
                double t = Math.min(1, age / RETRACT);
                tipX = retractX + (mouthX - retractX) * t; tipY = retractY + (mouthY - retractY) * t;
                if (age + 1e-9 >= RETRACT) {
                    phase(e, TonguePhase.IDLE); target = 0; bossCooldown = tongueCooldown(e);
                }
            }
            default -> { }
        }
    }
    void damageTongue(Engine e, double oldTipX, double oldTipY) {
        double mx = body().x + MOUTH_X, my = body().y + MOUTH_Y;
        for (Player p : e.players.values()) if (e.vulnerable(p) && !tongueHits.contains(p.id)) {
            if (!e.targets.canAct(e.targets.primary())) break;
            // Substeps sweep both the curved shaft and the tip against a moving fly.
            double travel = Math.hypot(tipX - oldTipX, tipY - oldTipY) + Math.hypot(p.x - p.beforeX, p.y - p.beforeY);
            int steps = Math.max(1, (int)Math.ceil(travel / 4));
            boolean hit = false;
            for (int s = 0; s <= steps && !hit; s++) {
                double t = (double)s / steps, ex = oldTipX + (tipX - oldTipX) * t, ey = oldTipY + (tipY - oldTipY) * t;
                double dx = ex - mx, dy = ey - my;
                // Rotated version of the reference Q(96,12) for a (192,64) tongue.
                double cx = mx + .46875 * dx + .09375 * dy, cy = my + .46875 * dy - .09375 * dx;
                double px = p.beforeX + (p.x - p.beforeX) * t, py = p.beforeY + (p.y - p.beforeY) * t;
                double x = mx, y = my;
                for (int i = 1; i <= 24; i++) {
                    double u = i / 24.0, v = 1 - u;
                    double nx = v * v * mx + 2 * v * u * cx + u * u * ex;
                    double ny = v * v * my + 2 * v * u * cy + u * u * ey;
                    if (intersects(x, y, nx, ny, px, py, 20 + TONGUE_RADIUS + .5)) { hit = true; break; }
                    x = nx; y = ny;
                }
            }
            if (hit) {
                Classes.hurt(e, p, e.combat().tongue(), mx, my); p.tongueHitTick = e.tick; tongueHits.add(p.id);
                // Rewind and lethal hits must not drag a rescued/dead fly back into danger.
                if (e.targets.canAct(e.targets.primary()) && e.vulnerable(p)) displace(e, p, mx - p.x, my - p.y);
            }
        }
    }
}
