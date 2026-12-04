package game;

import java.nio.ByteBuffer;

/** Holds the encounter phase, gem hitbox and swept twin-eye attack. */
final class Bruno {
    enum Phase { DORMANT, INTRO, APPROACH, WARNING, FIRING, COOLDOWN, OUTRO, COMPLETE, REVIVING }
    static final int FRAME_BYTES = 40;
    static final int POSITION_FRAME_BYTES = 8;
    static final double Y = 190;
    // Eye centres and silhouette from the supplied 512 x 512 SVG displayed at 180 x 180.
    static final double EYE_Y = Y - 43 * 180.0 / 512, EYE_X = 68 * 180.0 / 512;
    private static final double HALF_HEIGHT = 148 * 180.0 / 512, HALF_WIDTH = 199 * 180.0 / 512;
    private static final double SLOPE = 84.0 / 148;
    private static final double CENTER = ArenaBounds.CENTER_X, SPAWN_OFFSET = 180, SPEED = 300;
    private static final double HIT_RADIUS = 26; // 20-unit fly body plus a 6-unit beam radius.
    private static final int INTRO_TICKS = 180, OUTRO_TICKS = 240, WARNING = 36, FIRING = 180, COOLDOWN = 120, DAMAGE_INTERVAL = 30;
    static final double SPIN_SPEED = Math.toRadians(300), SPIN_ROTATION = Math.PI * 4;
    static final int SPIN_FIRING = KirillSettings.ticks(SPIN_ROTATION / SPIN_SPEED);
    int spinPhase, spinStarted, spinIn = TimurEncounter.SPECIAL_INTERVAL, spinReadyAt;
    double spinLeft, spinRight;
    private int attackPause;

    Phase phase = Phase.DORMANT;
    int started, target;
    private int interruptedCooldownUntil;
    double x, y, hp, leftAngle, rightAngle, strikeX, strikeY;
    boolean strikeLocked;

    void reset(Settings settings) {
        phase = Phase.DORMANT; started = target = 0;
        interruptedCooldownUntil = 0;
        attackPause = 0;
        resetSpin(0);
        x = CENTER; y = Y; hp = Engine.round(settings.brunoHp());
        leftAngle = rightAngle = Math.PI / 2;
        strikeX = CENTER; strikeY = ArenaBounds.CENTER_Y; strikeLocked = false;
    }

    boolean cinematic() { return phase == Phase.INTRO || phase == Phase.OUTRO; }
    boolean active() { return phase.ordinal() >= Phase.APPROACH.ordinal() && phase.ordinal() <= Phase.COOLDOWN.ordinal(); }

    void intro(Engine e) {
        spawnAboveTimur(e);
        enter(Phase.INTRO, e.tick);
    }

    void outro(Engine e) { resetSpin(e.tick); enter(Phase.OUTRO, e.tick); }

    void advanceCutscene(Engine e) {
        if (e.tick - started < (phase == Phase.INTRO ? INTRO_TICKS : OUTRO_TICKS)) return;
        if (phase == Phase.INTRO) enter(Phase.APPROACH, e.tick);
        else enter(Phase.COMPLETE, e.tick);
    }

    void revive(Engine e) {
        reset(e.settings); hp = e.combat().brunoHp();
        spawnAboveTimur(e);
        enter(Phase.REVIVING, e.tick);
    }

    private void spawnAboveTimur(Engine e) {
        x = Engine.clamp(e.body().x, HALF_WIDTH, ArenaBounds.WIDTH - HALF_WIDTH);
        y = Engine.clamp(e.body().y - SPAWN_OFFSET, HALF_HEIGHT, ArenaBounds.HEIGHT - HALF_HEIGHT);
    }

    void resume(Engine e) { resetSpin(e.tick); attackPause = 0; enter(Phase.APPROACH, e.tick); }
    void defeat(Engine e) { target = 0; resetSpin(e.tick); enter(Phase.COMPLETE, e.tick); }
    void interrupt(Engine e, int now) {
        if (spinPhase != 0) {
            resetSpin(e.tick); spinReadyAt = now + TimurEncounter.SPECIAL_INTERVAL;
        }
        if (phase != Phase.APPROACH && phase != Phase.WARNING && phase != Phase.FIRING) return;
        target = 0; strikeLocked = false;
        strikeX = x; strikeY = y; leftAngle = rightAngle = Math.PI / 2;
        interruptedCooldownUntil = now + COOLDOWN;
        enter(Phase.COOLDOWN, e.tick);
    }

    void step(Engine e) {
        attackPause = Math.max(0, attackPause - 1);
        if (stepSpin(e)) return;
        int age = e.tick - started;
        switch (phase) {
            case APPROACH -> { if (attackPause == 0) beginWarning(e); }
            case WARNING -> {
                if (!strikeLocked) {
                    Engine.Player tracked = e.pickups.target(e,target);
                    if (tracked != null && tracked.alive()) {
                        // Sample the exact 0.42 s lock point inside the crossing fixed step.
                        double t = Engine.clamp((TimurEncounter.LOCK_AT - (age - 1) * Engine.DT) / Engine.DT, 0, 1);
                        strikeX = tracked.beforeX + (tracked.x - tracked.beforeX) * t;
                        strikeY = tracked.beforeY + (tracked.y - tracked.beforeY) * t;
                    }
                    if (age * Engine.DT >= TimurEncounter.LOCK_AT || tracked == null || !tracked.alive()) strikeLocked = true;
                }
                if (age >= WARNING) {
                    leftAngle = Math.atan2(strikeY - eyeY(), strikeX - (x - EYE_X));
                    rightAngle = Math.atan2(strikeY - eyeY(), strikeX - (x + EYE_X));
                    for (Engine.Player p : e.players.values()) p.nextLaserHitTick = e.tick;
                    enter(Phase.FIRING, e.tick);
                    // The first contact uses only the locked rays, without sweeping from the old angles.
                    fire(e, false);
                }
            }
            case FIRING -> {
                if (age >= FIRING) {
                    target = 0;
                    attackPause = TimurEncounter.ATTACK_GAP;
                    enter(Phase.COOLDOWN, e.tick);
                } else fire(e, true);
            }
            case COOLDOWN -> {
                pursue(e);
                if (attackPause == 0 && (interruptedCooldownUntil > 0 ? e.motionTick >= interruptedCooldownUntil : age >= COOLDOWN)) {
                    interruptedCooldownUntil = 0;
                    beginWarning(e);
                }
            }
            default -> { }
        }
    }

    private void beginWarning(Engine e) {
        target = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double distance = Math.hypot(p.x - x, p.y - y);
            if (distance < nearest) { nearest = distance; target = p.id; }
        }
        int decoy = e.pickups.decoyTarget(e,x,y); if (decoy != 0) target = decoy;
        Engine.Player tracked = e.pickups.target(e,target);
        if (tracked != null) { strikeX = tracked.x; strikeY = tracked.y; }
        if (tracked != null && tracked.alive()) {
            strikeLocked = false;
            enter(Phase.WARNING, e.tick);
        }
    }

    private void enter(Phase next, int tick) {
        phase = next; started = tick;
    }
    void stationaryContact(Engine e) {
        if (phase == Phase.FIRING) fire(e, false);
        if (spinPhase == 2) damageBeams(e, spinLeft, spinRight, spinLeft, spinRight);
    }

    void resetSpin(int tick) {
        spinPhase = 0; spinStarted = tick; spinIn = TimurEncounter.SPECIAL_INTERVAL; spinReadyAt = 0;
        spinLeft = spinRight = 0;
    }
    private boolean stepSpin(Engine e) {
        spinIn = Math.max(0, spinIn - 1);
        if (spinPhase != 0) {
            if (spinPhase == 1 && e.tick - spinStarted >= WARNING) {
                spinPhase = 2; spinStarted = e.tick;
                for (Engine.Player p : e.players.values()) p.nextLaserHitTick = e.tick;
                damageBeams(e, spinLeft, spinRight, spinLeft, spinRight);
            } else if (spinPhase == 2) {
                double oldLeft = spinLeft, oldRight = spinRight;
                spinLeft = spinRight = Math.min(SPIN_ROTATION, spinLeft + Engine.DT * SPIN_SPEED
                        * e.classes.movementScale(e, e.targets.get(Engine.HitBoss.BRUNO)));
                if (e.tick - spinStarted >= SPIN_FIRING) {
                    spinPhase = 0; spinStarted = e.tick;
                    attackPause = TimurEncounter.ATTACK_GAP;
                }
                damageBeams(e, oldLeft, oldRight, spinLeft, spinRight);
            }
            return true;
        }
        if (spinReadyAt > 0) {
            if (e.motionTick < spinReadyAt) return false;
            spinReadyAt = 0; spinIn = 0;
        }
        // A due spin takes the next free slot, never interrupting a tracked salvo.
        if (spinIn == 0 && attackPause == 0 && (phase == Phase.COOLDOWN || phase == Phase.APPROACH)) {
            spinIn = TimurEncounter.SPECIAL_INTERVAL;
            spinPhase = 1; spinStarted = e.tick; spinLeft = spinRight = 0;
            return true;
        }
        return false;
    }

    private void pursue(Engine e) {
        Engine.Player nearest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Engine.Player p : e.players.values()) if (p.alive()) {
            double next = Math.hypot(p.x - x, p.y - y);
            if (next < distance) { distance = next; nearest = p; }
        }
        int decoy = e.pickups.decoyTarget(e, x, y);
        if (decoy != 0) nearest = e.pickups.target(e, decoy);
        if (nearest == null) return;
        double dx = nearest.x - x, dy = nearest.y - y, length = Math.hypot(dx, dy);
        if (length == 0) return;
        double move = Math.min(length, SPEED * Engine.DT * e.classes.movementScale(e, e.targets.get(Engine.HitBoss.BRUNO)));
        x = Engine.clamp(x + dx / length * move, HALF_WIDTH, ArenaBounds.WIDTH - HALF_WIDTH);
        y = Engine.clamp(y + dy / length * move, HALF_HEIGHT, ArenaBounds.HEIGHT - HALF_HEIGHT);
    }

    double eyeY() { return y + EYE_Y - Y; }

    private void fire(Engine e, boolean tracking) {
        double oldLeft = leftAngle, oldRight = rightAngle;
        Engine.Player tracked = e.pickups.target(e,target);
        double travel = e.settings.brunoLaserSpeed() * Engine.DT * e.classes.movementScale(e, e.targets.get(Engine.HitBoss.BRUNO));
        if (tracking && tracked != null && tracked.alive()) {
            leftAngle = turn(leftAngle, x - EYE_X, tracked, travel);
            rightAngle = turn(rightAngle, x + EYE_X, tracked, travel);
        }
        damageBeams(e, oldLeft, oldRight, leftAngle, rightAngle);
    }

    private void damageBeams(Engine e, double oldLeft, double oldRight, double leftAngle, double rightAngle) {
        for (Engine.Player p : e.players.values()) {
            if (!e.targets.canAct(e.targets.get(Engine.HitBoss.BRUNO))) break;
            if (!e.vulnerable(p) || e.tick < p.nextLaserHitTick) continue;
            if (sweptBeam(x - EYE_X, eyeY(), oldLeft, leftAngle, p) || sweptBeam(x + EYE_X, eyeY(), oldRight, rightAngle, p)) {
                Classes.hurt(e, p, e.combat().laser(), x, y);
                p.nextLaserHitTick = e.tick + DAMAGE_INTERVAL;
            }
        }
    }

    private double turn(double angle, double eyeX, Engine.Player p, double travel) {
        double dx = p.x - eyeX, dy = p.y - eyeY();
        double delta = Math.atan2(dy, dx) - angle;
        double limit = travel / Math.max(120, Math.hypot(dx, dy));
        return angle + Engine.clamp(Math.atan2(Math.sin(delta), Math.cos(delta)), -limit, limit);
    }

    static boolean sweptBeam(double eyeX, double eyeY, double oldAngle, double angle, Engine.Player p) {
        double dx = p.x - p.beforeX, dy = p.y - p.beforeY, rotation = angle - oldAngle;
        double ox = p.beforeX - eyeX, oy = p.beforeY - eyeY;
        double reach = Math.max(Math.hypot(ox, oy), Math.hypot(ox + dx, oy + dy));
        // Bound the relative travel between samples and inflate by half that gap to cover grazing crossings.
        double travel = Math.hypot(dx, dy) + reach * Math.abs(rotation);
        int steps = Math.max(1, (int)Math.ceil(travel / 4));
        double radius = HIT_RADIUS + travel / (2 * steps);
        for (int s = 0; s <= steps; s++) {
            double t = (double)s / steps, a = oldAngle + rotation * t;
            double rx = ox + dx * t, ry = oy + dy * t;
            double ux = Math.cos(a), uy = Math.sin(a);
            double endX = Math.abs(((ux < 0 ? 0 : ArenaBounds.WIDTH) - eyeX) / ux);
            double endY = Math.abs(((uy < 0 ? 0 : ArenaBounds.HEIGHT) - eyeY) / uy);
            double along = Engine.clamp(rx * ux + ry * uy, 0, Math.min(endX, endY));
            if (Math.hypot(rx - along * ux, ry - along * uy) <= radius) return true;
        }
        return false;
    }

    /** Entry fraction for a projectile sweeping against the moving hexagon. */
    double entry(double sx, double sy, double nx, double ny, double oldX, double oldY) {
        return entry(sx, sy, nx, ny, oldX, oldY, 0);
    }
    double entry(double sx, double sy, double nx, double ny, double oldX, double oldY, double padding) {
        double ax = sx - oldX, ay = sy - oldY, bx = nx - x, by = ny - y;
        double low = 0, high = 1;
        for (int axis = -1; axis <= 1; axis++) {
            double a = axis == 0 ? ay : ax + axis * SLOPE * ay;
            double b = axis == 0 ? by : bx + axis * SLOPE * by;
            double bound = axis == 0 ? HALF_HEIGHT + padding : HALF_WIDTH + padding * Math.hypot(1, SLOPE);
            if (a == b) {
                if (Math.abs(a) > bound) return Double.POSITIVE_INFINITY;
                continue;
            }
            double first = (-bound - a) / (b - a), last = (bound - a) / (b - a);
            low = Math.max(low, Math.min(first, last)); high = Math.min(high, Math.max(first, last));
            if (low > high) return Double.POSITIVE_INFINITY;
        }
        return low;
    }

    void frame(ByteBuffer b, int tick) {
        b.putInt(phase.ordinal()).putFloat((float)((tick - started) * Engine.DT)).putFloat((float)x)
                .putFloat((float)hp).putInt(target).putFloat((float)leftAngle).putFloat((float)rightAngle)
                .putFloat((float)strikeX).putFloat((float)strikeY).putInt(strikeLocked ? 1 : 0);
    }
}
