package game;

import java.nio.ByteBuffer;

/** Independent Bruno-style warning, locked strike and swept tracking rays for one target. */
final class MentorEyes {
    static final int BYTES = 32;
    int phase, clock, started, target;
    double left, right, strikeX, strikeY;
    boolean locked;
    private int interruptedUntil;
    private final int[] ids = new int[Engine.MAX_PLAYERS * (1 + AceEcho.LIMIT)], ready = new int[ids.length];
    void reset() {
        phase = clock = started = target = interruptedUntil = 0; locked = false;
        left = right = Math.PI / 2; strikeX = strikeY = 0;
        java.util.Arrays.fill(ids, 0); java.util.Arrays.fill(ready, 0);
    }
    void interrupt(Engine e, int now) {
        if (phase == 0) return;
        phase = 0; started = clock; target = 0; locked = false;
        interruptedUntil = now + (int)Math.round(e.settings.mentorEyeCooldown() / Engine.DT);
    }
    void step(Engine e, CombatTarget owner, double eyeLeft, double eyeRight, double eyeY, boolean advance) {
        if (advance) {
            clock++;
            double age = (clock - started) * Engine.DT;
            if (phase == 0 && (interruptedUntil > 0 ? e.motionTick >= interruptedUntil : age + 1e-9 >= e.settings.mentorEyeCooldown())) {
                Engine.Player p = MentorEncounter.nearest(e, owner.x(), owner.y());
                if (p != null) {
                    target = p.id == 0 ? e.pickups.decoyTarget(e, owner.x(), owner.y()) : p.id;
                    strikeX = p.x; strikeY = p.y; locked = false; phase = 1; started = clock; interruptedUntil = 0;
                }
            } else if (phase == 1) {
                Engine.Player p = e.pickups.target(e, target);
                if (!locked && p != null && p.alive()) {
                    double t = Engine.clamp((.42 - (age - Engine.DT)) / Engine.DT, 0, 1);
                    strikeX = p.beforeX + (p.x - p.beforeX) * t; strikeY = p.beforeY + (p.y - p.beforeY) * t;
                }
                if (age + 1e-9 >= .42 || p == null || !p.alive()) locked = true;
                if (age + 1e-9 >= .6) {
                    left = Math.atan2(strikeY - eyeY, strikeX - eyeLeft);
                    right = Math.atan2(strikeY - eyeY, strikeX - eyeRight);
                    phase = 2; started = clock; java.util.Arrays.fill(ready, 0);
                }
            } else if (phase == 2 && age + 1e-9 >= 3) { phase = 0; started = clock; target = 0; }
        }
        if (phase != 2 || !e.targets.canAct(owner) || e.classes.scale(e, owner) <= 0) return;
        double oldLeft = left, oldRight = right;
        Engine.Player p = e.pickups.target(e, target);
        if (advance && clock != started && p != null && p.alive()) {
            left = turn(e, left, eyeLeft, eyeY, p); right = turn(e, right, eyeRight, eyeY, p);
        }
        for (Engine.Player fly : e.damageTargets) {
            if (!e.targets.canAct(owner)) break;
            if (!e.vulnerable(fly)) continue;
            int slot = slot(e, fly.id);
            if (clock < ready[slot]) continue;
            if (Bruno.sweptBeam(eyeLeft, eyeY, oldLeft, left, fly) || Bruno.sweptBeam(eyeRight, eyeY, oldRight, right, fly)) {
                Classes.hurt(e, fly, e.combat().mentorEye(), owner.x(), owner.y()); ready[slot] = clock + 30;
            }
        }
    }
    private int slot(Engine e, int id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        for (int i = 0; i < ids.length; i++) if (e.pickups.target(e, ids[i]) == null) { ids[i] = id; ready[i] = 0; return i; }
        throw new IllegalStateException("Eye laser player slots exhausted");
    }
    private double turn(Engine e, double angle, double x, double y, Engine.Player p) {
        double dx = p.x - x, dy = p.y - y;
        double delta = Math.atan2(Math.sin(Math.atan2(dy, dx) - angle), Math.cos(Math.atan2(dy, dx) - angle));
        double limit = e.settings.brunoLaserSpeed() * Engine.DT / Math.max(120, Math.hypot(dx, dy));
        return angle + Engine.clamp(delta, -limit, limit);
    }
    void frame(ByteBuffer out) {
        out.putInt(phase).putFloat((float)((clock - started) * Engine.DT)).putInt(target)
                .putFloat((float)left).putFloat((float)right).putFloat((float)strikeX).putFloat((float)strikeY).putInt(locked ? 1 : 0);
    }
}
