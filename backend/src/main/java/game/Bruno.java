package game;

import java.nio.ByteBuffer;

/** Holds the encounter phase, gem hitbox and swept twin-eye attack. */
final class Bruno {
    enum Phase { DORMANT, INTRO, APPROACH, WARNING, FIRING, COOLDOWN, OUTRO, COMPLETE, REVIVING }
    static final int FRAME_BYTES = 40;
    static final double Y = 190;
    // Eye centres and silhouette from the supplied 512 x 512 SVG displayed at 180 x 180.
    static final double EYE_Y = Y - 43 * 180.0 / 512, EYE_X = 68 * 180.0 / 512;
    private static final double HALF_HEIGHT = 148 * 180.0 / 512, HALF_WIDTH = 199 * 180.0 / 512;
    private static final double SLOPE = 84.0 / 148;
    private static final double CENTER = ArenaBounds.CENTER_X, LEFT = 160, RIGHT = ArenaBounds.WIDTH - 160, SPEED = 300;
    private static final double HIT_RADIUS = 26; // 20-unit fly body plus a 6-unit beam radius.
    private static final int INTRO_TICKS = 180, OUTRO_TICKS = 240, WARNING = 36, FIRING = 180, COOLDOWN = 300, DAMAGE_INTERVAL = 30;

    Phase phase = Phase.DORMANT;
    int started, target;
    private int interruptedCooldownUntil;
    double x, hp, leftAngle, rightAngle, strikeX, strikeY;
    boolean strikeLocked;
    private double side, patrolOffset;

    void reset(Settings settings) {
        phase = Phase.DORMANT; started = target = 0;
        interruptedCooldownUntil = 0;
        x = CENTER; hp = Engine.round(settings.brunoHp()); side = LEFT; patrolOffset = (RIGHT - LEFT) / 2;
        leftAngle = rightAngle = Math.PI / 2;
        strikeX = CENTER; strikeY = ArenaBounds.CENTER_Y; strikeLocked = false;
    }

    boolean cinematic() { return phase == Phase.INTRO || phase == Phase.OUTRO; }
    boolean active() { return phase.ordinal() >= Phase.APPROACH.ordinal() && phase.ordinal() <= Phase.COOLDOWN.ordinal(); }

    void intro(Engine e) {
        side = e.body().x <= CENTER ? LEFT : RIGHT;
        x = side;
        enter(Phase.INTRO, e.tick);
    }

    void outro(Engine e) { enter(Phase.OUTRO, e.tick); }

    void advanceCutscene(Engine e) {
        if (e.tick - started < (phase == Phase.INTRO ? INTRO_TICKS : OUTRO_TICKS)) return;
        if (phase == Phase.INTRO) enter(Phase.APPROACH, e.tick);
        else enter(Phase.COMPLETE, e.tick);
    }

    void revive(Engine e) {
        reset(e.settings); hp = e.combat().brunoHp();
        enter(Phase.REVIVING, e.tick);
    }

    void resume(Engine e) { enter(Phase.APPROACH, e.tick); }
    void defeat(Engine e) { target = 0; enter(Phase.COMPLETE, e.tick); }
    void interrupt(Engine e, int now) {
        if (phase != Phase.APPROACH && phase != Phase.WARNING && phase != Phase.FIRING) return;
        target = 0; strikeLocked = false;
        strikeX = x; strikeY = Y; leftAngle = rightAngle = Math.PI / 2;
        side = side == LEFT ? RIGHT : LEFT;
        interruptedCooldownUntil = now + COOLDOWN;
        enter(Phase.COOLDOWN, e.tick);
    }

    void step(Engine e) {
        int age = e.tick - started;
        switch (phase) {
            case APPROACH -> {
                move(CENTER);
                if (x == CENTER) {
                    target = 0;
                    double nearest = Double.POSITIVE_INFINITY;
                    for (Engine.Player p : e.players.values()) if (p.alive()) {
                        double distance = Math.hypot(p.x - x, p.y - Y);
                        if (distance < nearest) { nearest = distance; target = p.id; }
                    }
                    int decoy = e.pickups.decoyTarget(e,x,Y); if (decoy != 0) target = decoy;
                    Engine.Player tracked = e.pickups.target(e,target);
                    if (tracked != null) { strikeX = tracked.x; strikeY = tracked.y; }
                    strikeLocked = false;
                    enter(Phase.WARNING, e.tick);
                }
            }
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
                    leftAngle = Math.atan2(strikeY - EYE_Y, strikeX - (x - EYE_X));
                    rightAngle = Math.atan2(strikeY - EYE_Y, strikeX - (x + EYE_X));
                    for (Engine.Player p : e.players.values()) p.nextLaserHitTick = e.tick;
                    enter(Phase.FIRING, e.tick);
                    // The first contact uses only the locked rays, without sweeping from the old angles.
                    fire(e, false);
                }
            }
            case FIRING -> {
                if (age >= FIRING) {
                    target = 0;
                    side = side == LEFT ? RIGHT : LEFT;
                    enter(Phase.COOLDOWN, e.tick);
                } else fire(e, true);
            }
            case COOLDOWN -> {
                patrol(age);
                if (interruptedCooldownUntil > 0 ? e.motionTick >= interruptedCooldownUntil : age >= COOLDOWN) {
                    interruptedCooldownUntil = 0;
                    enter(Phase.APPROACH, e.tick);
                }
            }
            default -> { }
        }
    }

    private void enter(Phase next, int tick) {
        if (next == Phase.COOLDOWN) patrolOffset = side == RIGHT ? x - LEFT : RIGHT - x;
        phase = next; started = tick;
    }
    void stationaryContact(Engine e) { if (phase == Phase.FIRING) fire(e, false); }

    private void move(double destination) {
        double step = SPEED * Engine.DT;
        x += Engine.clamp(destination - x, -step, step);
    }

    private void patrol(int age) {
        double laneWidth = RIGHT - LEFT;
        double travel = (patrolOffset + age * SPEED * Engine.DT) % (2 * laneWidth);
        // Continue from the cooldown entry position, reflecting at each edge.
        double fromEdge = Math.min(travel, 2 * laneWidth - travel);
        x = side == RIGHT ? LEFT + fromEdge : RIGHT - fromEdge;
    }

    private void fire(Engine e, boolean tracking) {
        double oldLeft = leftAngle, oldRight = rightAngle;
        Engine.Player tracked = e.pickups.target(e,target);
        double travel = e.settings.brunoLaserSpeed() * Engine.DT;
        if (tracking && tracked != null && tracked.alive()) {
            leftAngle = turn(leftAngle, x - EYE_X, tracked, travel);
            rightAngle = turn(rightAngle, x + EYE_X, tracked, travel);
        }
        for (Engine.Player p : e.players.values()) {
            if (!e.targets.canAct(e.targets.get(Engine.HitBoss.BRUNO))) break;
            if (!e.vulnerable(p) || e.tick < p.nextLaserHitTick) continue;
            if (sweptBeam(x - EYE_X, oldLeft, leftAngle, p) || sweptBeam(x + EYE_X, oldRight, rightAngle, p)) {
                Classes.hurt(e, p, e.combat().laser(), x, Y);
                p.nextLaserHitTick = e.tick + DAMAGE_INTERVAL;
            }
        }
    }

    private static double turn(double angle, double eyeX, Engine.Player p, double travel) {
        double dx = p.x - eyeX, dy = p.y - EYE_Y;
        double delta = Math.atan2(dy, dx) - angle;
        double limit = travel / Math.max(120, Math.hypot(dx, dy));
        return angle + Engine.clamp(Math.atan2(Math.sin(delta), Math.cos(delta)), -limit, limit);
    }

    static boolean sweptBeam(double eyeX, double oldAngle, double angle, Engine.Player p) {
        double dx = p.x - p.beforeX, dy = p.y - p.beforeY, rotation = angle - oldAngle;
        double ox = p.beforeX - eyeX, oy = p.beforeY - EYE_Y;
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
            double endY = Math.abs(((uy < 0 ? 0 : ArenaBounds.HEIGHT) - EYE_Y) / uy);
            double along = Engine.clamp(rx * ux + ry * uy, 0, Math.min(endX, endY));
            if (Math.hypot(rx - along * ux, ry - along * uy) <= radius) return true;
        }
        return false;
    }

    /** Entry fraction for a projectile sweeping against the horizontally moving hexagon. */
    double entry(double sx, double sy, double nx, double ny, double oldX) {
        double ax = sx - oldX, ay = sy - Y, bx = nx - x, by = ny - Y;
        double low = 0, high = 1;
        for (int axis = -1; axis <= 1; axis++) {
            double a = axis == 0 ? ay : ax + axis * SLOPE * ay;
            double b = axis == 0 ? by : bx + axis * SLOPE * by;
            double bound = axis == 0 ? HALF_HEIGHT : HALF_WIDTH;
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
