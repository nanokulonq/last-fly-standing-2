package game;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

import static game.KirillSettings.ticks;

/** Kirill's phase clock is independent of the clock for movement and book attacks. */
final class Kirill {
    enum Phase { PREPARATION, INTERVIEW, TRANSFORMATION, FINAL, ANGEL, FINALE }

    static final int MAGIC = FrameSections.KIRILL;
    private static final double BODY_CLEARANCE = .01;

    final KirillHazards hazards = new KirillHazards();
    final KirillDuo duo = new KirillDuo();
    final YaroslavCar car = new YaroslavCar();
    Phase phase = Phase.PREPARATION;
    private final Set<Integer> bookHits = new HashSet<>();
    int started, embarrassedUntil, bookTick, bookCooldown, chaseTarget;
    int bookReadyAt, boostUntil;
    double bookAngle;

    void reset() {
        phase = Phase.PREPARATION;
        started = embarrassedUntil = boostUntil = 0;
        resetBook();
        bookAngle = 0;
        hazards.reset();
        duo.reset();
        car.reset();
    }

    void step(Engine e, double oldX, double oldY) {
        KirillSettings settings = e.settings.kirill();
        if (phase == Phase.FINALE) {
            duo.step(e, hazards, e.targets.get(Engine.HitBoss.DIMA));
            car.step(e, e.targets.get(Engine.HitBoss.YAROSLAV));
            hazards.step(e, this, oldX, oldY);
            hazards.separatePlayers(e);
            return;
        }
        if (!e.targets.canAct(e.targets.primary())) {
            started++; // A stun pauses the phase/AI clock, while existing arena hazards keep flying.
            bodyContact(e, oldX, oldY, settings);
            hazards.step(e, this, oldX, oldY);
            hazards.separatePlayers(e);
            return;
        }
        double duration = phase == Phase.PREPARATION ? settings.preparationDuration() : settings.interviewDuration();
        if (phase != Phase.FINAL && e.tick - started >= ticks(duration)) {
            started = e.tick;
            if (phase == Phase.PREPARATION) {
                phase = Phase.INTERVIEW;
                resetBook();
                e.body().hp = Math.min(e.bossMaxHp(), Engine.round(e.body().hp * 1.2));
            } else {
                phase = Phase.PREPARATION;
                hazards.throwKeyboard(e, target(e, true));
            }
        }
        if (phase == Phase.PREPARATION) {
            int windup = ticks(settings.bookWindup()), impactEnd = windup + ticks(settings.bookImpactDuration());
            boolean advanced = e.classes.advance(e, e.targets.primary());
            if (advanced) bookAttack(e, settings, impactEnd + ticks(settings.bookRecovery()));
            if (bookTick > windup && bookTick <= impactEnd && (advanced || e.classes.scale(e, e.targets.primary()) > 0)) strike(e, settings);
        } else if (phase == Phase.FINAL && e.classes.advance(e, e.targets.primary())) {
            chase(e, target(e, false), settings.finalChaseRadius(), settings);
        }
        bodyContact(e, oldX, oldY, settings);
        hazards.step(e, this, oldX, oldY);
        hazards.separatePlayers(e);
    }

    private void resetBook() {
        bookTick = bookCooldown = chaseTarget = 0;
        bookReadyAt = 0;
        bookHits.clear();
    }
    void interrupt(Engine e, int now) {
        if (bookTick == 0) return;
        resetBook();
        bookReadyAt = now + ticks(e.settings.kirill().bookCooldown());
        bookCooldown = ticks(e.settings.kirill().bookCooldown());
        bookAngle = 0;
    }

    private void bookAttack(Engine e, KirillSettings settings, int swingSteps) {
        if (bookTick > 0) {
            if (++bookTick > swingSteps) {
                bookTick = 0;
                bookCooldown = ticks(settings.bookCooldown());
            }
            return;
        }
        if (bookReadyAt > 0) {
            bookCooldown = Math.max(0, bookReadyAt - e.motionTick);
            if (bookCooldown == 0) bookReadyAt = 0;
        } else if (bookCooldown > 0) bookCooldown--;
        // An active decoy pulls the pursuit away from the fly Kirill was chasing.
        Engine.Player victim = decoy(e);
        if (victim == null) victim = e.players.get(chaseTarget);
        if (victim == null || !victim.alive() || victim.stunned(e.motionTick)) {
            chaseTarget = 0;
            victim = target(e, false);
        }
        if (victim == null) return;
        chase(e, victim, Math.max(0, settings.bookTriggerRadius() - 13), settings);
        if (bookCooldown == 0 && distance(e, victim) <= settings.bookTriggerRadius()) {
            chaseTarget = 0;
            bookTick = 1;
            bookHits.clear();
            bookAngle = e.body().angle;
        }
    }

    private void strike(Engine e, KirillSettings settings) {
        double reachX = e.body().x + Math.cos(bookAngle) * settings.bookSwingOffset();
        double reachY = e.body().y + Math.sin(bookAngle) * settings.bookSwingOffset();
        boolean hit = false;
        for (Engine.Player victim : e.damageTargets) {
            if (!e.targets.canAct(e.targets.primary())) break;
            if (bookHits.contains(victim.id) || !e.vulnerable(victim)) continue;
            if (!Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, reachX, reachY, settings.bookSwingRadius())
                    && !Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, e.body().x, e.body().y, settings.bookCloseRadius())) continue;
            bookHits.add(victim.id);
            if (!Classes.hurt(e, victim, e.combat().book())) continue;
            hit = true;
            if (victim.id > 0 && victim.alive()) {
                victim.stunnedUntil = e.motionTick + ticks(settings.stunDuration());
                victim.dashRequested = false;
            }
        }
        if (!hit || !e.targets.canAct(e.targets.primary())) return;
        Engine.Player next = target(e, false, bookHits);
        chaseTarget = next == null ? 0 : next.id;
        if (next != null) e.body().angle = Math.atan2(next.y - e.body().y, next.x - e.body().x);
    }

    private void chase(Engine e, Engine.Player victim, double gap, KirillSettings settings) {
        if (victim == null) return;
        double dx = victim.x - e.body().x, dy = victim.y - e.body().y, distance = Math.hypot(dx, dy);
        if (distance == 0) return;
        e.body().angle = Math.atan2(dy, dx);
        double speed = settings.speed() * (e.motionTick < boostUntil ? settings.boostMultiplier() : 1);
        double move = Math.min(speed * Engine.DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, distance - gap));
        // Leave enough room to separate a fly on every side of the ellipse.
        double marginX = settings.bodyRadiusX() + 2 * Engine.PLAYER_RADIUS + BODY_CLEARANCE;
        double marginY = settings.bodyRadiusY() + 2 * Engine.PLAYER_RADIUS + BODY_CLEARANCE;
        e.body().x = Engine.clamp(e.body().x + dx / distance * move, marginX, ArenaBounds.WIDTH - marginX);
        e.body().y = Engine.clamp(e.body().y + dy / distance * move, marginY, ArenaBounds.HEIGHT - marginY);
    }

    static Engine.Player target(Engine e, boolean farthest) {
        return target(e, farthest, Set.of());
    }

    /** The active decoy nearest Kirill, which draws every new pursuit, keyboard and phrase volley, or null. */
    static Engine.Player decoy(Engine e) {
        int id = e.pickups.decoyTarget(e, e.body().x, e.body().y);
        return id == 0 ? null : e.pickups.target(e, id);
    }

    private static Engine.Player target(Engine e, boolean farthest, Set<Integer> excluded) {
        Engine.Player decoy = decoy(e);
        if (decoy != null && !excluded.contains(decoy.id)) return decoy;
        Engine.Player best = null;
        double distance = farthest ? -1 : Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) {
            if (!p.alive() || excluded.contains(p.id) || !farthest && p.stunned(e.motionTick)) continue;
            double candidate = distance(e, p);
            if (farthest ? candidate > distance : candidate < distance) {
                distance = candidate;
                best = p;
            }
        }
        return best;
    }

    private static double distance(Engine e, Engine.Player p) { return Math.hypot(p.x - e.body().x, p.y - e.body().y); }

    void transform(Engine e) {
        e.targets.primary().nextStage();
        phase = Phase.TRANSFORMATION;
        started = e.tick;
        embarrassedUntil = 0;
        resetBook();
        boostUntil = 0;
        hazards.clearCombat();
    }

    /** Defeating «Выход на ВУ» brings the angel: she heals Kirill, hands him the money bag and carries him away. */
    void beginAngel(Engine e) {
        e.targets.primary().nextStage();
        phase = Phase.ANGEL;
        started = e.tick;
        embarrassedUntil = 0;
        resetBook();
        boostUntil = 0;
        hazards.clearCombat();
        duo.place(e);
        car.place(e);
    }

    /** Fraction of the angel cutscene by which Kirill's health bar starts and finishes refilling. */
    static final double ANGEL_HEAL_START = .25, ANGEL_HEAL_END = .45;

    void advanceCutscene(Engine e) {
        if (phase == Phase.ANGEL) {
            int duration = ticks(e.settings.kirill().angelDuration()), age = e.tick - started;
            double heal = Engine.clamp((age / (double) duration - ANGEL_HEAL_START) / (ANGEL_HEAL_END - ANGEL_HEAL_START), 0, 1);
            e.body().hp = Engine.round(e.bossMaxHp() * heal);
            if (age < duration) return;
            phase = Phase.FINALE;
            started = e.tick;
            e.targets.nextStage();
            e.targets.resetEffects();
            duo.begin(e);
            car.begin(e);
            hazards.beginDuo(e.motionTick);
            return;
        }
        if (e.tick - started < ticks(e.settings.kirill().transformationDuration())) return;
        phase = Phase.FINAL;
        started = e.tick;
        e.body().hp = e.bossMaxHp();
        e.targets.primary().effects.resetFrost();
        hazards.beginFinal(e.motionTick);
    }

    static double entry(KirillSettings settings, double x, double y, double nx, double ny, double oldBossX, double oldBossY,
                        double bossX, double bossY, double padding) {
        double rx = settings.bodyRadiusX() + padding, ry = settings.bodyRadiusY() + padding;
        return Engine.ellipseEntry((x - oldBossX) / rx, (y - oldBossY) / ry, (nx - bossX) / rx, (ny - bossY) / ry);
    }

    private static void bodyContact(Engine e, double oldX, double oldY, KirillSettings settings) {
        for (Engine.Player p : e.players.values()) {
            if (!p.alive() || !separateFromBody(e, p, oldX, oldY)) continue;
            if (!e.targets.canAct(e.targets.primary()) || e.motionTick < p.nextKirillContactTick || !e.vulnerable(p)) continue;
            p.nextKirillContactTick = e.motionTick + ticks(settings.bodyContactInterval());
            Classes.hurt(e, p, e.combat().contact());
        }
    }

    static boolean separateFromBody(Engine e, Engine.Player p, double oldX, double oldY) {
        return separate(p, oldX, oldY, e.body().x, e.body().y,
                e.settings.kirill().bodyRadiusX() + Engine.PLAYER_RADIUS, e.settings.kirill().bodyRadiusY() + Engine.PLAYER_RADIUS);
    }

    /** Sweeps a fly against a moving solid ellipse and resolves contact on its outside. */
    static boolean separate(Engine.Player p, double oldX, double oldY, double x, double y, double rx, double ry) {
        double sx = (p.beforeX - oldX) / rx, sy = (p.beforeY - oldY) / ry;
        double nx = (p.x - x) / rx, ny = (p.y - y) / ry;
        double t = Engine.ellipseEntry(sx, sy, nx, ny);
        if (!Double.isFinite(t)) return false;
        double cx = sx + (nx - sx) * t, cy = sy + (ny - sy) * t;
        // A new position exactly at the center has no surface normal.
        if (cx == 0 && cy == 0) cx = 1;
        double length = Math.hypot(cx, cy);
        cx /= length;
        cy /= length;
        double push = Math.max(0, 1 + BODY_CLEARANCE / Math.min(rx, ry) - cx * nx - cy * ny);
        p.x = Engine.clamp(x + (nx + cx * push) * rx, Engine.PLAYER_RADIUS, ArenaBounds.WIDTH - Engine.PLAYER_RADIUS);
        p.y = Engine.clamp(y + (ny + cy * push) * ry, Engine.PLAYER_RADIUS, ArenaBounds.HEIGHT - Engine.PLAYER_RADIUS);
        return true;
    }

    int frameBytes(int actors, boolean snapshot, double scale) {
        return 28 + actors * 12 + hazards.frameBytes(snapshot, scale) + KirillDuo.BYTES + YaroslavCar.BYTES;
    }

    void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(MAGIC).putInt(phase.ordinal()).putInt(started).putInt(embarrassedUntil)
                .putInt(bookTick).putFloat((float) bookAngle).putInt(actors);
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            out.putInt(p.id).putInt(p.stunnedUntil).putInt(p.pullUntil);
        }
        hazards.frame(e, out, snapshot, scale);
        duo.frame(e, out, e.targets.get(Engine.HitBoss.DIMA));
        car.frame(e, out, e.targets.get(Engine.HitBoss.YAROSLAV));
    }
}
