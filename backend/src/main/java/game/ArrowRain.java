package game;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.random.RandomGenerator;

/** Background hazard owned by the simulation thread. Straight arrows need only birth/removal deltas. */
final class ArrowRain implements ArenaHazards.Source {
    static final int CAP = 128, NODES = 9, RECORD_BYTES = 96;
    static final double LENGTH = 120, SPACING = LENGTH / (NODES - 1), RADIUS = 22;
    static final class Arrow {
        int id, mode, hits;
        final int[] hitIds = new int[8];
        final double[] x = new double[NODES], y = new double[NODES], oldX = new double[NODES], oldY = new double[NODES];
        double vx, vy, speed, angle;
        boolean announced, entered;
    }
    final ArrayList<Arrow> arrows = new ArrayList<>();
    private final ArrayDeque<Arrow> pool = new ArrayDeque<>();
    private final ArrayList<Arrow> retired = new ArrayList<>();
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final RandomGenerator random;
    double nextSpawn;
    double timeScale = 1, encodedScale = 1;
    int nextId, mouthOpenUntil = -1, swallowedTick = -100, allocated;
    ArrowRain() { this(new Random()); }
    ArrowRain(RandomGenerator random) { this.random = random; }

    void reset(Settings settings) {
        pool.addAll(arrows); pool.addAll(retired); arrows.clear(); retired.clear(); removed.clear();
        nextId = 0; nextSpawn = settings.rainStartInterval(); mouthOpenUntil = -1; swallowedTick = -100;
        timeScale = encodedScale = 1;
    }
    void clear() {
        while (!arrows.isEmpty()) remove(arrows.size() - 1);
        mouthOpenUntil = -1; swallowedTick = -100;
    }
    static double ramp(double elapsed, Settings s) {
        double t = s.rainRampDuration() == 0 ? 1 : Engine.clamp(elapsed / s.rainRampDuration(), 0, 1);
        return 1 - Math.pow(1 - t, 3);
    }
    double interval(double elapsed, Settings s) {
        double base = s.rainStartInterval() + (s.rainEndInterval() - s.rainStartInterval()) * ramp(elapsed, s);
        return Math.max(s.rainEndInterval(), base * random.nextDouble(.9, 1.1));
    }
    double speed(double elapsed, Settings s) {
        double base = s.rainStartSpeed() + (s.rainEndSpeed() - s.rainStartSpeed()) * ramp(elapsed, s);
        return Math.min(s.rainEndSpeed(), base * random.nextDouble(.9, 1.1));
    }
    Arrow spawn(Engine e, double x, double y, double angle, double speed) {
        if (arrows.size() >= CAP || e.projectileCount() >= Engine.CAP) return null;
        Arrow a = pool.pollFirst(); if (a == null) { a = new Arrow(); allocated++; }
        a.id = ++nextId; a.mode = a.hits = 0; a.announced = a.entered = false;
        a.speed = speed; a.angle = angle; a.vx = Math.cos(angle) * speed; a.vy = Math.sin(angle) * speed;
        for (int n = 0; n < NODES; n++) {
            a.x[n] = x - Math.cos(angle) * SPACING * n; a.y[n] = y - Math.sin(angle) * SPACING * n;
        }
        arrows.add(a); return a;
    }
    private void spawnRandom(Engine e, double speed) {
        for (int attempt = 0; attempt < 16; attempt++) {
            double angle = random.nextInt(8) * Math.PI / 4, dx = Math.cos(angle), dy = Math.sin(angle);
            double x, y;
            if (Math.abs(dy) < .01 || Math.abs(dx) > .01 && random.nextBoolean()) {
                x = dx > 0 ? -64 : 1984; y = random.nextDouble(60, 1020);
            } else { x = random.nextDouble(60, 1860); y = dy > 0 ? -64 : 1144; }
            boolean safe = true;
            for (Engine.Player p : e.players.values()) if (p.alive() && Engine.intersects(x, y,
                    x + dx * (speed * .35 + 64), y + dy * (speed * .35 + 64), p.x, p.y, 20 + RADIUS + 40)) { safe = false; break; }
            if (safe) { spawn(e, x, y, angle, speed); return; }
        }
    }
    void step(Engine e, double oldBossX, double oldBossY) {
        timeScale = e.pickups.timeScale(e);
        boolean finalFight = e.phase == Engine.Phase.FINAL;
        boolean timurAlive = e.bossHp > 0;
        double elapsed = e.motionTick * Engine.DT;
        if (timurAlive && (nextSpawn -= Engine.DT) <= 1e-9) {
            spawnRandom(e, finalFight ? e.settings.rainEndSpeed() : speed(elapsed, e.settings));
            nextSpawn += finalFight ? e.settings.rainEndInterval() : interval(elapsed, e.settings);
        }
        double mx = e.bossX + Engine.MOUTH_X, my = e.bossY + Engine.MOUTH_Y;
        for (int index = arrows.size() - 1; index >= 0; index--) {
            Arrow a = arrows.get(index);
            if (!timurAlive && a.mode != 0) { remove(index); continue; }
            System.arraycopy(a.x, 0, a.oldX, 0, NODES); System.arraycopy(a.y, 0, a.oldY, 0, NODES);
            // Anticipate the complete shaft, including its tail, before contact.
            if (timurAlive && (a.mode != 0 || touchesBoss(a, e.bossX, e.bossY, .28))) mouthOpenUntil = Math.max(mouthOpenUntil, e.motionTick + 18);
            double distance = a.speed * Engine.DT * timeScale;
            if (a.mode == 0) {
                for (int n = 0; n < NODES; n++) { a.x[n] += a.vx * Engine.DT * timeScale; a.y[n] += a.vy * Engine.DT * timeScale; }
                if (timurAlive && sweptBoss(a, oldBossX, oldBossY, e.bossX, e.bossY)) { a.mode = 1; mouthOpenUntil = e.motionTick + 18; }
            } else {
                if (a.mode == 1) {
                    double dx = mx - a.x[0], dy = my - a.y[0], length = Math.hypot(dx, dy);
                    if (length <= distance) { a.x[0] = mx; a.y[0] = my; a.mode = 2; }
                    else {
                        double delta = Math.atan2(dy, dx) - a.angle;
                        double turn = distance * Math.max(1.0 / 55, 2 / length);
                        a.angle += Engine.clamp(Math.atan2(Math.sin(delta), Math.cos(delta)), -turn, turn);
                        a.x[0] += Math.cos(a.angle) * distance; a.y[0] += Math.sin(a.angle) * distance;
                    }
                } else { a.x[0] = mx; a.y[0] = my; }
                for (int n = 1; n < NODES; n++) {
                    double dx = a.x[n - 1] - a.x[n], dy = a.y[n - 1] - a.y[n], length = Math.hypot(dx, dy);
                    double move = Math.min(distance, Math.max(0, length - (a.mode == 2 ? 0 : SPACING)));
                    if (length > 0) { a.x[n] += dx / length * move; a.y[n] += dy / length * move; }
                }
            }
            if (intercept(e, a)) { remove(index); continue; }
            damage(e, a);
            if (a.mode == 2 && Math.hypot(a.x[NODES - 1] - mx, a.y[NODES - 1] - my) < .01) {
                swallowedTick = e.motionTick; mouthOpenUntil = e.motionTick + 13; remove(index);
            } else if (a.mode == 0) {
                if (segmentRect(a.x[0], a.y[0], a.x[NODES - 1], a.y[NODES - 1], -RADIUS, -RADIUS, 1920 + RADIUS, 1080 + RADIUS)) a.entered = true;
                else if (a.entered) remove(index);
            }
        }
    }
    private static boolean intercept(Engine e, Arrow a) {
        for (Engine.Player p : e.players.values()) if (p.alive() && p.kit.shield > 0 && e.motionTick < p.kit.eUntil) {
            for (int n = 1; n < NODES; n++) {
                if (sweptQuad(a.oldX[n - 1] - p.beforeX, a.oldY[n - 1] - p.beforeY,
                        a.oldX[n] - p.beforeX, a.oldY[n] - p.beforeY, a.x[n] - p.x, a.y[n] - p.y,
                        a.x[n - 1] - p.x, a.y[n - 1] - p.y, Classes.SHIELD_RADIUS + RADIUS)) {
                    p.kit.shield--; p.kit.shieldHit = e.motionTick;
                    if (p.kit.shield == 0) p.kit.eUntil = e.motionTick;
                    return true;
                }
            }
        }
        return false;
    }
    private static void damage(Engine e, Arrow a) {
        for (Engine.Player p : e.players.values()) if (e.vulnerable(p)) {
            boolean already = false;
            for (int h = 0; h < a.hits; h++) if (a.hitIds[h] == p.id) { already = true; break; }
            if (already) continue;
            // Relative swept quadrilaterals cover every shaft segment and moving fly.
            for (int n = 1; n < NODES; n++) {
                double ax = a.oldX[n - 1] - p.beforeX, ay = a.oldY[n - 1] - p.beforeY;
                double bx = a.oldX[n] - p.beforeX, by = a.oldY[n] - p.beforeY;
                double cx = a.x[n] - p.x, cy = a.y[n] - p.y, dx = a.x[n - 1] - p.x, dy = a.y[n - 1] - p.y;
                if (sweptQuad(ax, ay, bx, by, cx, cy, dx, dy, 20 + RADIUS)) {
                    Classes.hurt(e, p, e.combat().rain(), p.x - a.vx, p.y - a.vy); a.hitIds[a.hits++] = p.id; break;
                }
            }
        }
    }
    static boolean sweptQuad(double ax, double ay, double bx, double by, double cx, double cy, double dx, double dy, double radius) {
        return Engine.intersects(ax, ay, bx, by, 0, 0, radius) || Engine.intersects(bx, by, cx, cy, 0, 0, radius)
                || Engine.intersects(cx, cy, dx, dy, 0, 0, radius) || Engine.intersects(dx, dy, ax, ay, 0, 0, radius)
                || triangle(ax, ay, bx, by, cx, cy) || triangle(ax, ay, cx, cy, dx, dy);
    }
    private static boolean triangle(double ax, double ay, double bx, double by, double cx, double cy) {
        double area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(area) < 1e-9) return false;
        double a = ax * by - ay * bx, b = bx * cy - by * cx, c = cx * ay - cy * ax;
        return a >= 0 && b >= 0 && c >= 0 || a <= 0 && b <= 0 && c <= 0;
    }
    private static boolean sweptBoss(Arrow a, double bx, double by, double nx, double ny) {
        for (int n = 1; n < NODES; n++) {
            // Transform both endpoints into the moving boss's frame.
            if (segmentRect(a.oldX[n - 1] - bx, a.oldY[n - 1] - by, a.oldX[n] - bx, a.oldY[n] - by, -53-RADIUS, -105-RADIUS, 53+RADIUS, 105+RADIUS)
                    || segmentRect(a.x[n - 1] - nx, a.y[n - 1] - ny, a.x[n] - nx, a.y[n] - ny, -53-RADIUS, -105-RADIUS, 53+RADIUS, 105+RADIUS)
                    || segmentRect(a.oldX[n] - bx, a.oldY[n] - by, a.x[n] - nx, a.y[n] - ny, -53-RADIUS, -105-RADIUS, 53+RADIUS, 105+RADIUS)
                    || segmentRect(a.oldX[n - 1] - bx, a.oldY[n - 1] - by, a.x[n - 1] - nx, a.y[n - 1] - ny, -53-RADIUS, -105-RADIUS, 53+RADIUS, 105+RADIUS)) return true;
        }
        return false;
    }
    private static boolean touchesBoss(Arrow a, double bx, double by, double ahead) {
        return segmentRect(a.x[NODES-1], a.y[NODES-1], a.x[0] + a.vx * ahead, a.y[0] + a.vy * ahead,
                bx-53-RADIUS, by-105-RADIUS, bx+53+RADIUS, by+105+RADIUS);
    }
    static boolean segmentRect(double x, double y, double nx, double ny, double left, double top, double right, double bottom) {
        double low = 0, high = 1, dx = nx - x, dy = ny - y;
        if (Math.abs(dx) < 1e-10) { if (x < left || x > right) return false; }
        else { double a = (left-x)/dx, b = (right-x)/dx; low = Math.max(low, Math.min(a,b)); high = Math.min(high, Math.max(a,b)); }
        if (Math.abs(dy) < 1e-10) { if (y < top || y > bottom) return false; }
        else { double a = (top-y)/dy, b = (bottom-y)/dy; low = Math.max(low, Math.min(a,b)); high = Math.min(high, Math.max(a,b)); }
        return low <= high;
    }
    private void remove(int index) {
        Arrow a = arrows.get(index); removed.add(a.id); retired.add(a);
        arrows.set(index, arrows.getLast()); arrows.removeLast();
    }
    private int updateCount(boolean snapshot) {
        if (snapshot || timeScale != encodedScale) return arrows.size();
        int count = 0; for (Arrow a : arrows) if (!a.announced || a.mode != 0) count++;
        return count;
    }
    int frameBytes(boolean snapshot) {
        return 20 + updateCount(snapshot) * RECORD_BYTES + (snapshot ? 0 : removed.size() * 4);
    }
    void frame(ByteBuffer b, int tick, boolean snapshot) {
        b.putInt(mouthOpenUntil).putInt(swallowedTick).putInt(arrows.size());
        b.putInt(updateCount(snapshot));
        for (Arrow a : arrows) if (snapshot || timeScale != encodedScale || !a.announced || a.mode != 0) {
            b.putInt(a.id).putInt(a.mode).putInt(tick).putFloat((float)(a.speed*timeScale)).putFloat((float)(a.vx*timeScale)).putFloat((float)(a.vy*timeScale));
            for (int n = 0; n < NODES; n++) b.putFloat((float)a.x[n]).putFloat((float)a.y[n]);
            if (!snapshot) a.announced = true;
        }
        if (snapshot) { b.putInt(0); return; }
        encodedScale = timeScale;
        b.putInt(removed.size()); for (int id : removed) b.putInt(id);
        removed.clear(); pool.addAll(retired); retired.clear();
    }
    @Override public int size() { return arrows.size(); }
    @Override public void endEncounter(Engine e) { clear(); }
    @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
        if (cause != ArenaHazards.RemovalCause.DISCHARGE && cause != ArenaHazards.RemovalCause.DECOY) return;
        for (int i=arrows.size()-1;i>=0;i--) {
            Arrow a=arrows.get(i);
            for (int n=1;n<NODES;n++) if (Engine.intersects(a.x[n-1],a.y[n-1],a.x[n],a.y[n],x,y,radius+RADIUS)) { remove(i); break; }
        }
    }
}
