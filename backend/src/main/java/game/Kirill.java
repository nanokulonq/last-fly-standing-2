package game;

import java.nio.ByteBuffer;

/** Kirill's phase clock is independent of the clock for movement and book attacks. */
final class Kirill {
    enum Phase { PREPARATION, INTERVIEW, TRANSFORMATION, FINAL }

    static final int MAGIC = 0x4b495231;
    static final int PHASE_TICKS = 1800, TRANSFORMATION_TICKS = 60;
    static final int BOOK_HIT_TICK = 21, BOOK_END_TICK = 46, STUN_TICKS = 30, LASER_COOLDOWN_TICKS = 180;
    static final double BODY_X = 51, BODY_Y = 91;
    private static final double BOOK_REACH = 140, BOOK_DAMAGE = 2;
    private static final double BOOK_OFFSET = 88, BOOK_SWING_RADIUS = 64, BOOK_CLOSE_RADIUS = 48;
    private static final int BOOK_RECOVERY_TICKS = 54;

    final KirillHazards hazards = new KirillHazards();
    Phase phase = Phase.PREPARATION;
    int started, embarrassedUntil, bookTick, bookTarget, bookRecovery, chaseTarget;
    double bookAngle;

    void reset() {
        phase = Phase.PREPARATION;
        started = embarrassedUntil = bookTick = bookTarget = bookRecovery = chaseTarget = 0;
        bookAngle = 0;
        hazards.reset();
    }

    void step(Engine e, double oldX, double oldY) {
        if (phase != Phase.FINAL && e.tick - started >= PHASE_TICKS) {
            started = e.tick;
            if (phase == Phase.PREPARATION) {
                phase = Phase.INTERVIEW;
                bookTick = bookTarget = bookRecovery = chaseTarget = 0;
                e.bossHp = Math.min(e.settings.bossHp(), Engine.round(e.bossHp * 1.2));
            } else {
                phase = Phase.PREPARATION;
                hazards.throwKeyboard(e, target(e, true));
            }
        }
        if (phase != Phase.INTERVIEW && e.classes.advance(e, false)) {
            if (phase == Phase.PREPARATION) bookAttack(e);
            else chase(e, target(e, false), 86);
        }
        hazards.step(e, this, oldX, oldY);
    }

    private void bookAttack(Engine e) {
        if (bookTick > 0) {
            bookTick++;
            if (bookTick == BOOK_HIT_TICK) strike(e);
            if (bookTick == BOOK_END_TICK) {
                bookTick = bookTarget = 0;
                bookRecovery = BOOK_RECOVERY_TICKS;
            }
            return;
        }
        if (bookRecovery > 0) bookRecovery--;
        Engine.Player victim = e.players.get(chaseTarget);
        if (victim == null || !victim.alive() || victim.stunned(e.motionTick)) {
            chaseTarget = 0;
            victim = target(e, false);
        }
        if (victim == null) return;
        chase(e, victim, BOOK_REACH - 13);
        if (bookRecovery == 0 && distance(e, victim) <= BOOK_REACH) {
            chaseTarget = 0;
            bookTick = 1;
            bookTarget = victim.id;
            bookAngle = e.bossAngle;
        }
    }

    private void strike(Engine e) {
        Engine.Player victim = e.players.get(bookTarget);
        if (victim == null || !e.vulnerable(victim)) return;
        double reachX = e.bossX + Math.cos(bookAngle) * BOOK_OFFSET, reachY = e.bossY + Math.sin(bookAngle) * BOOK_OFFSET;
        if (!Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, reachX, reachY, BOOK_SWING_RADIUS)
                && !Engine.intersects(victim.beforeX, victim.beforeY, victim.x, victim.y, e.bossX, e.bossY, BOOK_CLOSE_RADIUS)) return;
        double before = victim.hp;
        Classes.hurt(e, victim, BOOK_DAMAGE);
        if (victim.hp >= before) return;
        if (victim.alive()) {
            victim.stunnedUntil = e.motionTick + STUN_TICKS;
            victim.dashRequested = false;
        }
        Engine.Player next = target(e, false);
        chaseTarget = next == null ? 0 : next.id;
        if (next != null) e.bossAngle = Math.atan2(next.y - e.bossY, next.x - e.bossX);
    }

    private static void chase(Engine e, Engine.Player victim, double gap) {
        if (victim == null) return;
        double dx = victim.x - e.bossX, dy = victim.y - e.bossY, distance = Math.hypot(dx, dy);
        if (distance == 0) return;
        e.bossAngle = Math.atan2(dy, dx);
        double move = Math.min(e.settings.bossSpeed() * Engine.DT, Math.max(0, distance - gap));
        e.bossX = Engine.clamp(e.bossX + dx / distance * move, BODY_X, 1920 - BODY_X);
        e.bossY = Engine.clamp(e.bossY + dy / distance * move, BODY_Y, 1080 - BODY_Y);
    }

    static Engine.Player target(Engine e, boolean farthest) {
        Engine.Player best = null;
        double distance = farthest ? -1 : Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) {
            if (!p.alive() || !farthest && p.stunned(e.motionTick)) continue;
            double candidate = distance(e, p);
            if (farthest ? candidate > distance : candidate < distance) {
                distance = candidate;
                best = p;
            }
        }
        return best;
    }

    private static double distance(Engine e, Engine.Player p) { return Math.hypot(p.x - e.bossX, p.y - e.bossY); }

    void transform(Engine e) {
        phase = Phase.TRANSFORMATION;
        started = e.tick;
        embarrassedUntil = bookTick = bookTarget = bookRecovery = chaseTarget = 0;
        hazards.clear();
    }

    void advanceCutscene(Engine e) {
        if (e.tick - started < TRANSFORMATION_TICKS) return;
        phase = Phase.FINAL;
        started = e.tick;
        e.bossHp = e.settings.bossHp();
        e.classes.timur.reset();
        hazards.beginFinal(e.motionTick);
    }

    void laser(Engine e, Engine.Player p, double x, double y) {
        if (phase != Phase.FINAL || e.motionTick < p.laserReady) return;
        p.laserReady = e.motionTick + LASER_COOLDOWN_TICKS;
        hazards.laser(e, p, Engine.clamp(x, 0, 1920), Engine.clamp(y, 0, 1080));
    }

    static double entry(double x, double y, double nx, double ny, double oldBossX, double oldBossY,
                        double bossX, double bossY, double padding) {
        double rx = BODY_X + padding, ry = BODY_Y + padding;
        return Engine.ellipseEntry((x - oldBossX) / rx, (y - oldBossY) / ry, (nx - bossX) / rx, (ny - bossY) / ry);
    }

    int frameBytes(int actors, boolean snapshot, double scale) {
        return 28 + actors * 16 + hazards.frameBytes(snapshot, scale);
    }

    void frame(Engine e, ByteBuffer out, int actors, boolean snapshot, double scale) {
        out.putInt(MAGIC).putInt(phase.ordinal()).putInt(started).putInt(embarrassedUntil)
                .putInt(bookTick).putFloat((float) bookAngle).putInt(actors);
        for (Engine.Player p : e.players.values()) if (p.inRound) {
            out.putInt(p.id).putInt(p.stunnedUntil).putInt(p.pullUntil).putInt(p.laserReady);
        }
        hazards.frame(e, out, snapshot, scale);
    }
}
