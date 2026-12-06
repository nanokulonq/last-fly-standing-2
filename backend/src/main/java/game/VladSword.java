package game;

import java.nio.ByteBuffer;

/** Locked dash telegraphs and swept blade arcs. Phantom attacks retain a bounded independent clock. */
final class VladSword {
    static final int CAP = 16, GHOST_BYTES = 20;
    static final class Swing {
        int id, hits;
        final int[] players = new int[Engine.MAX_PLAYERS * (1 + AceEcho.LIMIT)];
        double x, y, angle, age;
        boolean active;
    }
    final Swing[] ghosts = new Swing[CAP];
    private final Swing blade = new Swing();
    private final double[] oldHand = new double[2], newHand = new double[2];
    int phase, interruptedDash, interruptedSwing, nextId;
    double nextDash, nextGhost;
    double age, angle, targetX, targetY;
    VladSword() { for (int i = 0; i < CAP; i++) ghosts[i] = new Swing(); }
    void reset(Engine e) {
        clear(); nextId = interruptedDash = interruptedSwing = 0;
        angle = targetX = targetY = 0;
        nextDash = VladEncounter.ticks(e.settings.vladDashInterval()); nextGhost = VladEncounter.ticks(e.settings.vladGhostInterval());
    }
    void clear() { phase = 0; age = 0; blade.hits = 0; for (Swing g : ghosts) g.active = false; }
    void interrupt(Engine e, int now, double clock) {
        if (phase == 0) return;
        if (phase < 3) { interruptedDash = now + VladEncounter.ticks(e.settings.vladDashInterval()); nextDash = clock; }
        interruptedSwing = now + VladEncounter.ticks(duration(e)); phase = 0; age = 0; blade.hits = 0;
    }
    static double duration(Engine e) { return e.settings.vladSwordWindup() + e.settings.vladSwordActive() + e.settings.vladSwordRecovery(); }
    private void swing(Engine e, VladEncounter v, Engine.Player target) {
        phase = 3; age = 0; blade.hits = 0;
        angle = Math.atan2(target.y - v.body().y, target.x - v.body().x);
        targetX = target.x; targetY = target.y;
        v.facing = Math.cos(angle) < 0 ? -1 : 1;
    }
    void step(Engine e, VladEncounter v, boolean advance, double rate) {
        if (!v.vulnerable(e)) return;
        Engine.Player target = VladEncounter.nearest(e, v.body().x, v.body().y);
        if (phase == 0 && advance && target != null) {
            if (v.clock >= nextDash && e.motionTick >= interruptedDash) {
                nextDash = v.clock + VladEncounter.ticks(e.settings.vladDashInterval());
                phase = 1; age = 0; targetX = target.x; targetY = target.y;
                angle = Math.atan2(targetY - v.body().y, targetX - v.body().x); v.facing = Math.cos(angle) < 0 ? -1 : 1;
            } else if (e.motionTick >= interruptedSwing && Engine.intersects(target.beforeX - v.oldX, target.beforeY - v.oldY,
                    target.x - v.body().x, target.y - v.body().y, 0, 0, e.settings.vladSwordReach() * .85)) swing(e, v, target);
        }
        double previousAge = age;
        if (advance) age += Engine.DT * rate;
        if (phase == 1 && age + 1e-9 >= e.settings.vladDashWarning()) {
            phase = 2; age = 0;
            double distance = Math.min(e.settings.vladDashDistance(), Math.max(0, Math.hypot(targetX - v.body().x, targetY - v.body().y) - 70));
            targetX = Engine.clamp(v.body().x + Math.cos(angle) * distance, VladEncounter.RX * v.size(e), ArenaBounds.WIDTH - VladEncounter.RX * v.size(e));
            targetY = Engine.clamp(v.body().y + Math.sin(angle) * distance, VladEncounter.RY * v.size(e), ArenaBounds.HEIGHT - VladEncounter.RY * v.size(e));
        } else if (phase == 2 && advance) {
            double dx = targetX - v.body().x, dy = targetY - v.body().y, distance = Math.hypot(dx, dy);
            double move = Math.min(distance, e.settings.vladDashSpeed() * Engine.DT * rate * e.classes.movementScale(e, e.targets.primary()));
            if (distance > 0) { v.body().x += dx / distance * move; v.body().y += dy / distance * move; }
            v.walkTime += move / 230;
            if (distance <= move + .01 || age > 2) {
                // Sample the target again only at the end of the dash, then lock the swing.
                if (target != null) swing(e, v, target); else { phase = 0; age = 0; }
            }
        } else if (phase == 3 && e.classes.scale(e, e.targets.primary()) > 0) {
            sweep(e, blade, v.oldX, v.oldY, v.body().x, v.body().y, angle,
                    previousAge, age, e.combat().vladSword());
            if (age + 1e-9 >= duration(e)) { phase = 0; age = 0; }
        }
        if (advance && v.clock >= nextGhost) {
            nextGhost = v.clock + VladEncounter.ticks(e.settings.vladGhostInterval());
            for (Engine.Player p : e.players.values()) if (p.alive()) spawnGhost(e, p);
        }
    }
    void spawnGhost(Engine e, Engine.Player p) {
        for (Swing g : ghosts) if (!g.active) {
            double side = p.x < ArenaBounds.CENTER_X ? 1 : -1;
            g.id = ++nextId; g.x = Engine.clamp(p.x + side * e.settings.vladSwordReach() * .55, 100, ArenaBounds.WIDTH - 100);
            g.y = Engine.clamp(p.y - 20, 100, ArenaBounds.HEIGHT - 100);
            g.angle = Math.atan2(p.y - g.y, p.x - g.x); g.age = 0; g.hits = 0; g.active = true; return;
        }
    }
    void ghosts(Engine e) {
        for (Swing g : ghosts) if (g.active) {
            double old = g.age; g.age += Engine.DT * e.pickups.timeScale(e);
            sweep(e, g, g.x, g.y, g.x, g.y, g.angle, old - e.settings.vladGhostWarning(), g.age - e.settings.vladGhostWarning(), e.combat().vladGhost());
            if (g.age + 1e-9 >= e.settings.vladGhostWarning() + duration(e)) g.active = false;
        }
    }
    private static double bladeAngle(Engine e, double aim, double age) {
        return aim - 1.25 + 2.5 * Engine.clamp((age - e.settings.vladSwordWindup()) / e.settings.vladSwordActive(), 0, 1);
    }
    /** Same shoulder/elbow/wrist geometry as vladArmPose.mjs; the blade begins in the actual hand. */
    static void grip(Engine e, double x, double y, double aim, double age, double[] out) {
        double progress = Engine.clamp((age - e.settings.vladSwordWindup()) / e.settings.vladSwordActive(), 0, 1);
        double heading = bladeAngle(e, aim, age), facing = Math.cos(aim) < 0 ? -1 : 1;
        double local = Math.atan2(Math.sin(heading), Math.cos(heading) * facing), lean = -.055 * Math.cos(progress * Math.PI);
        double elbow = -.65 - .22 * Math.sin(progress * Math.PI);
        double vx = -10 + Math.cos(elbow) * 3 - Math.sin(elbow) * 26, vy = 34 + Math.sin(elbow) * 3 + Math.cos(elbow) * 26;
        double shoulder = local - lean + .75 - Math.atan2(vy, vx);
        double hx = -40 + Math.cos(shoulder) * vx - Math.sin(shoulder) * vy;
        double hy = -72 + Math.sin(shoulder) * vx + Math.cos(shoulder) * vy;
        double scale = .72 * e.settings.vladPhaseMultiplier();
        out[0] = x + (Math.cos(lean) * hx - Math.sin(lean) * hy) * scale * facing;
        out[1] = y + (48 + Math.sin(lean) * hx + Math.cos(lean) * hy) * scale;
    }
    private void sweep(Engine e, Swing swing, double oldX, double oldY, double x, double y, double aim, double from, double to, double damage) {
        double begin = e.settings.vladSwordWindup(), end = begin + e.settings.vladSwordActive();
        if (to < begin || from > end) return;
        grip(e, oldX, oldY, aim, from, oldHand); grip(e, x, y, aim, to, newHand);
        oldX = oldHand[0]; oldY = oldHand[1]; x = newHand[0]; y = newHand[1];
        double a = bladeAngle(e, aim, from), b = bladeAngle(e, aim, to), reach = e.settings.vladSwordReach();
        int pieces = Math.max(1, (int)Math.ceil(Math.abs(b - a) / .12));
        for (Engine.Player p : e.damageTargets) if (e.vulnerable(p)) {
            if (swing == blade && !e.targets.canAct(e.targets.primary())) break;
            boolean hit = false; for (int i = 0; i < swing.hits; i++) if (swing.players[i] == p.id) { hit = true; break; }
            if (hit || p.id < 0 && swing.hits >= swing.players.length - Engine.MAX_PLAYERS) continue;
            for (int piece = 0; piece < pieces; piece++) {
                double t0 = piece / (double)pieces, t1 = (piece + 1.0) / pieces;
                double ax = oldX + (x - oldX) * t0 - (p.beforeX + (p.x - p.beforeX) * t0);
                double ay = oldY + (y - oldY) * t0 - (p.beforeY + (p.y - p.beforeY) * t0);
                double dx = oldX + (x - oldX) * t1 - (p.beforeX + (p.x - p.beforeX) * t1);
                double dy = oldY + (y - oldY) * t1 - (p.beforeY + (p.y - p.beforeY) * t1);
                double a0 = a + (b - a) * t0, a1 = a + (b - a) * t1;
                if (ArrowRain.sweptQuad(ax, ay, ax + Math.cos(a0) * reach, ay + Math.sin(a0) * reach,
                        dx + Math.cos(a1) * reach, dy + Math.sin(a1) * reach, dx, dy, Engine.PLAYER_RADIUS + e.settings.vladSwordWidth() / 2)) {
                    Classes.hurt(e, p, damage, x, y);
                    if (swing.hits < swing.players.length) swing.players[swing.hits++] = p.id;
                    break;
                }
            }
        }
    }
    int ghostCount() { int count = 0; for (Swing g : ghosts) if (g.active) count++; return count; }
    void frame(ByteBuffer out) {
        out.putInt(phase).putFloat((float)age).putFloat((float)angle).putFloat((float)targetX).putFloat((float)targetY);
        out.putInt(ghostCount());
        for (Swing g : ghosts) if (g.active) out.putInt(g.id).putFloat((float)g.x).putFloat((float)g.y).putFloat((float)g.angle).putFloat((float)g.age);
    }
}
