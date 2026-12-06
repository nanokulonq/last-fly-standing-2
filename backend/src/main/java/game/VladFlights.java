package game;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;

/** Straight flights with bounded deltas; active records, never birth references, are encoded. */
final class VladFlights implements ArenaHazards.Source {
    static final int CAP = 128, BYTES = 32;
    static final class Flight {
        int id, hits, owner;
        final int[] hitIds = new int[Engine.MAX_PLAYERS];
        double x, y, angle, speed, radius, age;
        boolean dirty;
    }
    final boolean combines;
    final boolean kisses;
    final ArrayList<Flight> flights = new ArrayList<>(CAP);
    private final ArrayDeque<Flight> pool = new ArrayDeque<>(CAP);
    private final int[] removed = new int[2048];
    private int nextId, removalCount;
    private double encodedScale = 1;
    VladFlights(boolean combines) { this(combines, false); }
    VladFlights(boolean combines, boolean kisses) { this.combines = combines; this.kisses = kisses; }
    public int size() { return flights.size(); }
    public void endEncounter(Engine e) { clear(); }
    void reset() { clear(); nextId = removalCount = 0; encodedScale = 1; }
    void clear() { for (int i = size() - 1; i >= 0; i--) remove(i); }
    void spawn(Engine e, double x, double y, double angle, double multiplier) {
        spawn(e, x, y, angle, multiplier, -1);
    }
    void spawn(Engine e, double x, double y, double angle, double multiplier, int owner) {
        if (size() >= CAP || e.projectileCount() >= Engine.CAP || removalCount >= removed.length - CAP) return;
        Flight f = pool.pollFirst(); if (f == null) f = new Flight();
        f.id = ++nextId; f.x = x; f.y = y; f.angle = angle; f.age = 0; f.hits = 0; f.dirty = true; f.owner = owner;
        f.radius = combines ? e.settings.vladCombineRadius() : kisses ? e.settings.vladGothKissRadius() : e.settings.vladKeyRadius() * multiplier;
        f.speed = combines ? e.settings.vladCombineSpeed() : kisses ? e.settings.vladGothKissSpeed() : e.settings.vladKeySpeed() * multiplier;
        flights.add(f);
    }
    private void remove(int i) {
        Flight f = flights.get(i);
        if (removalCount < removed.length) removed[removalCount++] = f.id;
        flights.set(i, flights.getLast()); flights.removeLast(); pool.addLast(f);
    }
    public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
        for (int i = size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            if (Math.hypot(f.x - x, f.y - y) <= radius + f.radius) remove(i);
        }
    }
    private boolean hit(Flight f, int id) {
        for (int i = 0; i < f.hits; i++) if (f.hitIds[i] == id) return true;
        return false;
    }
    void step(Engine e) {
        double dt = Engine.DT * e.pickups.timeScale(e);
        for (int i = size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            double vx = Math.cos(f.angle) * f.speed, vy = Math.sin(f.angle) * f.speed;
            double nx = f.x + vx * dt, ny = f.y + vy * dt;
            Engine.Player victim = null; double first = Double.POSITIVE_INFINITY;
            for (Engine.Player p : e.damageTargets) if ((!combines || p.id > 0) && e.vulnerable(p) && !hit(f, p.id)) {
                double r = Engine.PLAYER_RADIUS + f.radius;
                double entry = Engine.ellipseEntry((f.x - p.beforeX) / r, (f.y - p.beforeY) / r, (nx - p.x) / r, (ny - p.y) / r);
                if (!Double.isFinite(entry)) continue;
                if (combines) {
                    Classes.hurt(e, p, e.combat().vladCombine(), p.x - vx, p.y - vy);
                    if (f.hits < f.hitIds.length) f.hitIds[f.hits++] = p.id;
                } else if (entry < first || entry == first && victim != null && p.id < victim.id) { first = entry; victim = p; }
            }
            f.age += dt;
            if (victim != null) {
                double before = victim.hp;
                if (Classes.hurt(e, victim, kisses ? e.combat().vladGothKiss() : e.combat().vladKey(), victim.x - vx, victim.y - vy) && kisses && victim.id > 0)
                    ((VladEncounter)e.encounter).goths.heal(e, f.owner, Math.max(0, before - victim.hp));
                remove(i);
            } else if (nx < -f.radius * 2 || nx > ArenaBounds.WIDTH + f.radius * 2 || ny < -f.radius * 2 || ny > ArenaBounds.HEIGHT + f.radius * 2
                    || f.age + 1e-9 >= (combines ? e.settings.vladCombineLifetime() : kisses ? e.settings.vladGothKissLifetime() : e.settings.vladKeyLifetime())) remove(i);
            else { f.x = nx; f.y = ny; }
        }
    }
    private int updates(boolean snapshot, double scale) {
        int count = 0; for (Flight f : flights) if (snapshot || f.dirty || scale != encodedScale) count++; return count;
    }
    int bytes(boolean snapshot, double scale) { return 12 + updates(snapshot, scale) * (BYTES + (kisses ? 4 : 0)) + (snapshot ? 0 : removalCount * 4); }
    void frame(Engine e, ByteBuffer out, boolean snapshot, double scale) {
        out.putInt(size()).putInt(updates(snapshot, scale));
        for (Flight f : flights) if (snapshot || f.dirty || scale != encodedScale) {
            out.putInt(f.id).putInt(e.motionTick).putFloat((float)f.x).putFloat((float)f.y)
                    .putFloat((float)(Math.cos(f.angle) * f.speed * scale)).putFloat((float)(Math.sin(f.angle) * f.speed * scale))
                    .putFloat((float)f.angle).putFloat((float)f.radius);
            if (kisses) out.putInt(f.owner);
            if (!snapshot) f.dirty = false;
        }
        out.putInt(snapshot ? 0 : removalCount);
        if (!snapshot) { for (int i = 0; i < removalCount; i++) out.putInt(removed[i]); removalCount = 0; encodedScale = scale; }
    }
}
