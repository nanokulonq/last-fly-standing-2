package game;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

import static game.KirillSettings.ticks;

/** Kirill's phase clock is independent of the clock for movement and book attacks. */
final class Kirill {
    enum Phase { PREPARATION, INTERVIEW, TRANSFORMATION, FINAL }

    static final int MAGIC = 0x4b495232;
    private static final double BODY_CLEARANCE = .01;

    final KirillHazards hazards = new KirillHazards();
    Phase phase = Phase.PREPARATION;
    private final Set<Integer> bookHits = new HashSet<>();
    int started, embarrassedUntil, bookTick, bookCooldown, chaseTarget;
    int bookReadyAt;
    double bookAngle;

    void reset() {
        phase = Phase.PREPARATION;
        started = embarrassedUntil = 0;
        resetBook();
        bookAngle = 0;
        hazards.reset();
    }

    void step(Engine e, double oldX, double oldY) {
        KirillSettings settings = e.settings.kirill();
        if (!e.targets.canAct(e.targets.primary())) {
            started++; // A stun pauses the phase/AI clock, while existing arena hazards keep flying.
            bodyContact(e, oldX, oldY, settings);
            hazards.step(e, this, oldX, oldY);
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
        Engine.Player victim = e.players.get(chaseTarget);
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
        for (Engine.Player victim : e.players.values()) {
            if (!e.targets.canAct(e.targets.primary())) break;
            if (bookHits.contains(victim.id) || !e.vulnerable(victim)) continue;
            if (!Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, reachX, reachY, settings.bookSwingRadius())
                    && !Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, e.body().x, e.body().y, settings.bookCloseRadius())) continue;
            bookHits.add(victim.id);
            if (!Classes.hurt(e, victim, e.combat().book())) continue;
            hit = true;
            if (victim.alive()) {
                victim.stunnedUntil = e.motionTick + ticks(settings.stunDuration());
                victim.dashRequested = false;
            }
        }
        if (!hit || !e.targets.canAct(e.targets.primary())) return;
        Engine.Player next = target(e, false, bookHits);
        chaseTarget = next == null ? 0 : next.id;
        if (next != null) e.body().angle = Math.atan2(next.y - e.body().y, next.x - e.body().x);
    }

    private static void chase(Engine e, Engine.Player victim, double gap, KirillSettings settings) {
        if (victim == null) return;
        double dx = victim.x - e.body().x, dy = victim.y - e.body().y, distance = Math.hypot(dx, dy);
        if (distance == 0) return;
        e.body().angle = Math.atan2(dy, dx);
        double move = Math.min(e.settings.bossSpeed() * Engine.DT * e.classes.movementScale(e, e.targets.primary()), Math.max(0, distance - gap));
        // Leave enough room to separate a fly on every side of the ellipse.
        double marginX = settings.bodyRadiusX() + 2 * Engine.PLAYER_RADIUS + BODY_CLEARANCE;
        double marginY = settings.bodyRadiusY() + 2 * Engine.PLAYER_RADIUS + BODY_CLEARANCE;
        e.body().x = Engine.clamp(e.body().x + dx / distance * move, marginX, ArenaBounds.WIDTH - marginX);
        e.body().y = Engine.clamp(e.body().y + dy / distance * move, marginY, ArenaBounds.HEIGHT - marginY);
    }

    static Engine.Player target(Engine e, boolean farthest) {
        return target(e, farthest, Set.of());
    }

    private static Engine.Player target(Engine e, boolean farthest, Set<Integer> excluded) {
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
        hazards.clear();
    }

    void advanceCutscene(Engine e) {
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
        double rx = e.settings.kirill().bodyRadiusX() + Engine.PLAYER_RADIUS;
        double ry = e.settings.kirill().bodyRadiusY() + Engine.PLAYER_RADIUS;
        double sx = (p.beforeX - oldX) / rx, sy = (p.beforeY - oldY) / ry;
        double nx = (p.x - e.body().x) / rx, ny = (p.y - e.body().y) / ry;
        double t = Engine.ellipseEntry(sx, sy, nx, ny);
        if (!Double.isFinite(t)) return false;
        double cx = sx + (nx - sx) * t, cy = sy + (ny - sy) * t;
        // A new position exactly at the center has no surface normal.
        if (cx == 0 && cy == 0) cx = 1;
        double length = Math.hypot(cx, cy);
        cx /= length;
        cy /= length;
        double push = Math.max(0, 1 + BODY_CLEARANCE / Math.min(rx, ry) - cx * nx - cy * ny);
        p.x = Engine.clamp(e.body().x + (nx + cx * push) * rx, Engine.PLAYER_RADIUS, ArenaBounds.WIDTH - Engine.PLAYER_RADIUS);
        p.y = Engine.clamp(e.body().y + (ny + cy * push) * ry, Engine.PLAYER_RADIUS, ArenaBounds.HEIGHT - Engine.PLAYER_RADIUS);
        return true;
    }

    int frameBytes(int actors, boolean snapshot, double scale) {
        return 28 + actors * 12 + hazards.frameBytes(snapshot, scale);
    }

    void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(MAGIC).putInt(phase.ordinal()).putInt(started).putInt(embarrassedUntil)
                .putInt(bookTick).putFloat((float) bookAngle).putInt(actors);
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            out.putInt(p.id).putInt(p.stunnedUntil).putInt(p.pullUntil);
        }
        hazards.frame(e, out, snapshot, scale);
    }
}
