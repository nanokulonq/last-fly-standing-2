package game;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.Set;

import static game.Engine.*;
import static game.TimurEncounter.*;

/** Reusable tongue geometry and lifecycle for an ordinary strike or a volley branch. */
class TongueAttack {
    int target, tongueStarted, attackId;
    double strikeX, strikeY, tipX, tipY;
    TonguePhase tonguePhase = TonguePhase.IDLE;
    private double retractX, retractY;
    private boolean strikeLocked;
    final Set<Integer> tongueHits;

    TongueAttack() { this(new HashSet<>()); }
    TongueAttack(Set<Integer> hits) { tongueHits = hits; }
    void resetStrike(Engine e) {
        tonguePhase = TonguePhase.IDLE; tongueStarted = e.tick; target = 0;
        tipX = strikeX = e.body().x + MOUTH_X; tipY = strikeY = e.body().y + MOUTH_Y;
        strikeLocked = false; tongueHits.clear();
    }
    void beginTongue(Engine e, Player victim, int targetId, int serial) {
        target = targetId; attackId = serial; strikeLocked = false;
        strikeX = victim.x; strikeY = victim.y;
        tipX = e.body().x + MOUTH_X; tipY = e.body().y + MOUTH_Y;
        tonguePhase(e, TonguePhase.WARNING);
    }
    void tongueFrame(Engine e, ByteBuffer out) {
        out.putInt(tonguePhase.ordinal()).putFloat((float)((e.tick - tongueStarted) * DT)).putInt(target).putInt(attackId);
        out.putFloat((float)strikeX).putFloat((float)strikeY).putFloat((float)tipX).putFloat((float)tipY);
    }
    private void tonguePhase(Engine e, TonguePhase next) { tonguePhase = next; tongueStarted = e.tick; }
    private void retract(Engine e) {
        retractX = tipX; retractY = tipY; tonguePhase(e, TonguePhase.RETRACTING);
    }
    void stepTongue(Engine e, boolean facing) {
        double mouthX = e.body().x + MOUTH_X, mouthY = e.body().y + MOUTH_Y;
        double age = (e.tick - tongueStarted) * DT;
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
                if (facing) e.body().angle = Math.atan2(strikeY - mouthY, strikeX - mouthX);
                if (age + 1e-9 >= WARNING) tonguePhase(e, TonguePhase.EXTENDING);
            }
            case EXTENDING -> {
                double t = Math.min(1, age / e.settings.tongueExtendDuration());
                tipX = mouthX + (strikeX - mouthX) * t; tipY = mouthY + (strikeY - mouthY) * t;
                damageTongue(e, oldX, oldY);
                if (age + 1e-9 >= e.settings.tongueExtendDuration()) tonguePhase(e, TonguePhase.CHASING);
            }
            case CHASING -> {
                double dx = victim.x - tipX, dy = victim.y - tipY, distance = Math.hypot(dx, dy);
                double move = Math.min(distance, e.settings.tongueChaseSpeed() * DT * e.classes.movementScale(e, e.targets.primary()));
                if (distance > 0) { tipX += dx / distance * move; tipY += dy / distance * move; }
                damageTongue(e, oldX, oldY);
                if (age + 1e-9 >= CHASE || victim.hp <= 0) retract(e);
            }
            case RETRACTING -> {
                double t = Math.min(1, age / RETRACT);
                tipX = retractX + (mouthX - retractX) * t; tipY = retractY + (mouthY - retractY) * t;
                if (age + 1e-9 >= RETRACT) {
                    tonguePhase(e, TonguePhase.IDLE); target = 0;
                }
            }
            default -> { }
        }
    }
    void damageTongue(Engine e, double oldTipX, double oldTipY) {
        double mx = e.body().x + MOUTH_X, my = e.body().y + MOUTH_Y;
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
                if (e.targets.canAct(e.targets.primary()) && e.vulnerable(p)) TimurEncounter.displace(e, p, mx - p.x, my - p.y);
            }
        }
    }
}
