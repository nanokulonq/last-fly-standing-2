package game;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Random;

/** Rotating, open-bottom gates. Each solid bar is a capsule swept against moving flies. */
final class Turnstiles implements ArenaHazards.Source {
    static final int CAP = 128, HEADER_BYTES = 20, RECORD_BYTES = 32;
    static final double HALF_WIDTH = 65, TOP = -54, BOTTOM = 58, BAR_RADIUS = 7;
    static final double SPIN = Math.PI / 2;
    private static final double REACH = 95, MARGIN = 100, FLY_RADIUS = 20, MOUTH_RADIUS = 18;

    static final class Gate {
        int id, hits;
        final int[] hitIds = new int[Engine.MAX_PLAYERS];
        double x, y, vx, vy, angle, scale, pullSpeed;
        boolean announced;
    }

    private final ArrayList<Gate> gates = new ArrayList<>();
    private final ArrayDeque<Gate> pool = new ArrayDeque<>();
    private final ArrayList<Integer> removed = new ArrayList<>();
    private final Random random = new Random();
    private int nextId;
    double nextSpawn;
    private double timeScale = 1, encodedScale = 1;

    @Override public int size() { return gates.size(); }
    @Override public void endEncounter(Engine e) {
        for (int i = gates.size() - 1; i >= 0; i--) remove(i);
    }

    void reset() {
        pool.addAll(gates); gates.clear(); removed.clear(); nextId = 0; nextSpawn = Engine.DT;
        timeScale = encodedScale = 1;
    }

    Gate spawn(Engine e, double x, double y, double vx, double vy, double angle) {
        if (size() >= CAP || e.projectileCount() >= Engine.CAP) return null;
        Gate g = pool.pollFirst();
        if (g == null) g = new Gate();
        g.id = ++nextId; g.hits = 0; g.announced = false;
        g.x = x; g.y = y; g.vx = vx; g.vy = vy; g.angle = angle; g.scale = 1;
        gates.add(g);
        return g;
    }

    private void spawnFromEdge(Engine e) {
        double speed = e.settings.turnstileSpeed(), angle = random.nextDouble(Math.TAU);
        switch (random.nextInt(4)) {
            case 0 -> spawn(e, -MARGIN, random.nextDouble(REACH, ArenaBounds.HEIGHT - REACH), speed, 0, angle);
            case 1 -> spawn(e, ArenaBounds.WIDTH + MARGIN, random.nextDouble(REACH, ArenaBounds.HEIGHT - REACH), -speed, 0, angle);
            case 2 -> spawn(e, random.nextDouble(REACH, ArenaBounds.WIDTH - REACH), -MARGIN, 0, speed, angle);
            case 3 -> spawn(e, random.nextDouble(REACH, ArenaBounds.WIDTH - REACH), ArenaBounds.HEIGHT + MARGIN, 0, -speed, angle);
        }
    }

    void step(Engine e) {
        timeScale = e.pickups.timeScale(e);
        if ((nextSpawn -= Engine.DT) <= 1e-9) {
            spawnFromEdge(e);
            nextSpawn += e.settings.turnstileInterval();
        }
        for (int i = gates.size() - 1; i >= 0; i--) {
            Gate g = gates.get(i);
            for (Engine.Player p : e.players.values()) {
                if (!e.vulnerable(p) || alreadyHit(g, p.id) || !swept(g, p, timeScale)) continue;
                Classes.hurt(e, p, e.combat().turnstile(), g.x, g.y);
                g.hitIds[g.hits++] = p.id;
            }
            g.x += g.vx * Engine.DT * timeScale; g.y += g.vy * Engine.DT * timeScale; g.angle += SPIN * Engine.DT;
            if (g.x < -MARGIN || g.x > ArenaBounds.WIDTH + MARGIN || g.y < -MARGIN || g.y > ArenaBounds.HEIGHT + MARGIN) remove(i);
        }
    }

    private static boolean alreadyHit(Gate g, int id) {
        for (int i = 0; i < g.hits; i++) if (g.hitIds[i] == id) return true;
        return false;
    }

    private static boolean swept(Gate g, Engine.Player p, double timeScale) {
        double x = p.beforeX - g.x, y = p.beforeY - g.y;
        double dx = p.x - p.beforeX - g.vx * Engine.DT * timeScale, dy = p.y - p.beforeY - g.vy * Engine.DT * timeScale;
        double radius = FLY_RADIUS + BAR_RADIUS;
        if (!Engine.intersects(x, y, x + dx, y + dy, 0, 0, REACH + radius)) return false;
        double rotation = SPIN * Engine.DT, travel = Math.hypot(dx, dy) + REACH * rotation;
        int steps = Math.max(1, (int) Math.ceil(travel / 4));
        radius += travel / (2 * steps);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps, a = g.angle + rotation * t;
            double cos = Math.cos(a), sin = Math.sin(a), rx = x + t * dx, ry = y + t * dy;
            double localX = Math.abs(rx * cos + ry * sin), localY = ry * cos - rx * sin;
            if (Engine.intersects(HALF_WIDTH, TOP, HALF_WIDTH, BOTTOM, localX, localY, radius)
                    || Engine.intersects(0, TOP, HALF_WIDTH, TOP, localX, localY, radius)) return true;
        }
        return false;
    }

    void beginPull(Engine e) {
        for (Gate g : gates) {
            double distance = Math.hypot(e.body().x + TimurEncounter.MOUTH_X - g.x, e.body().y + TimurEncounter.MOUTH_Y - g.y);
            g.pullSpeed = Math.max(90, distance / 3.8);
            g.vx = g.vy = 0;
        }
    }

    void pull(Engine e, boolean ending) {
        for (int i = gates.size() - 1; i >= 0; i--) {
            Gate g = gates.get(i);
            double dx = e.body().x + TimurEncounter.MOUTH_X - g.x, dy = e.body().y + TimurEncounter.MOUTH_Y - g.y;
            double distance = Math.hypot(dx, dy), step = g.pullSpeed * Engine.DT;
            if (ending || distance <= MOUTH_RADIUS + step) { remove(i); continue; }
            g.x += dx / distance * step; g.y += dy / distance * step; g.angle += SPIN * Engine.DT;
            g.scale = Math.min(1, (distance - step) / 120);
        }
    }

    private void remove(int i) {
        Gate g = gates.get(i);
        // A late-join snapshot may already have exposed a gate before its first broadcast.
        removed.add(g.id);
        pool.add(g); gates.set(i, gates.getLast()); gates.removeLast();
    }

    private int updates(boolean full) {
        if (full || timeScale != encodedScale) return size();
        int count = 0;
        for (Gate g : gates) if (!g.announced) count++;
        return count;
    }

    int frameBytes(boolean snapshot, boolean pulling) {
        return HEADER_BYTES + updates(snapshot || pulling) * RECORD_BYTES + (snapshot ? 0 : removed.size() * 4);
    }

    void frame(Engine e, ByteBuffer b, boolean snapshot, TimurEncounter.Phase phase, int phaseStarted) {
        boolean full = snapshot || phase == TimurEncounter.Phase.ABSORPTION || timeScale != encodedScale;
        b.putInt(phase.ordinal()).putFloat((float)((e.tick - phaseStarted) * Engine.DT));
        b.putInt(size()).putInt(updates(full));
        for (Gate g : gates) if (full || !g.announced) {
            b.putInt(g.id).putInt(e.motionTick).putFloat((float) g.x).putFloat((float) g.y)
                    .putFloat((float) (g.vx*timeScale)).putFloat((float) (g.vy*timeScale)).putFloat((float) g.angle).putFloat((float) g.scale);
            if (!snapshot) g.announced = true;
        }
        b.putInt(snapshot ? 0 : removed.size());
        if (!snapshot) { for (int id : removed) b.putInt(id); removed.clear(); encodedScale = timeScale; }
    }
    @Override public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
        if (cause != ArenaHazards.RemovalCause.DISCHARGE && cause != ArenaHazards.RemovalCause.DECOY) return;
        for (int i=gates.size()-1;i>=0;i--) {
            Gate g=gates.get(i); double dx=x-g.x, dy=y-g.y, cos=Math.cos(g.angle), sin=Math.sin(g.angle);
            double localX=Math.abs(dx*cos+dy*sin), localY=dy*cos-dx*sin;
            if (Engine.intersects(HALF_WIDTH,TOP,HALF_WIDTH,BOTTOM,localX,localY,radius+BAR_RADIUS)
                    || Engine.intersects(0,TOP,HALF_WIDTH,TOP,localX,localY,radius+BAR_RADIUS)) remove(i);
        }
    }
}
