package game;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;

/** Independent, bounded flights. Steering corrections are sampled every six motion ticks. */
final class MentorTorpedoes implements ArenaHazards.Source {
    private final boolean planes;
    MentorTorpedoes() { this(false); }
    MentorTorpedoes(boolean planes) { this.planes = planes; }
    static final int CAP = 128, BYTES = 32;
    static final double RADIUS = Engine.PLAYER_RADIUS;
    static final class Flight {
        int id, target;
        double x, y, angle, speed, age;
        boolean dirty;
    }
    final ArrayList<Flight> flights = new ArrayList<>(CAP);
    private final ArrayDeque<Flight> pool = new ArrayDeque<>(CAP);
    private final int[] removed = new int[2048];
    private int nextId, removalCount;
    private double encodedScale = 1;

    public int size() { return flights.size(); }
    void reset() { clear(); removalCount = nextId = 0; encodedScale = 1; }
    void clear() { for (int i = size() - 1; i >= 0; i--) remove(i); }
    public void endEncounter(Engine e) { clear(); }
    public void affectArea(Engine e, double x, double y, double radius, ArenaHazards.RemovalCause cause) {
        for (int i = size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            if (Math.hypot(f.x - x, f.y - y) <= radius + RADIUS) remove(i);
        }
    }
    void spawn(Engine e, double angle, int target) {
        spawn(e, e.body().x, e.body().y, angle, target);
    }
    void spawn(Engine e, double x, double y, double angle, int target) {
        if (size() >= CAP || e.projectileCount() >= Engine.CAP || removalCount >= removed.length - CAP) return;
        Flight f = pool.pollFirst();
        if (f == null) f = new Flight();
        f.id = ++nextId; f.target = target; f.angle = angle; f.age = 0;
        f.x = x; f.y = y;
        f.speed = planes ? e.settings.alexanderPlaneSpeed() : e.settings.mentorTorpedoSpeed(); f.dirty = true;
        flights.add(f);
    }
    private void remove(int i) {
        Flight f = flights.get(i);
        if (removalCount < removed.length) removed[removalCount++] = f.id;
        // Upserts are selected from active objects at encoding, never retained by reference.
        pool.addLast(f); flights.set(i, flights.getLast()); flights.removeLast();
    }
    void step(Engine e) {
        double scale = e.pickups.timeScale(e), dt = Engine.DT * scale;
        for (int i = size() - 1; i >= 0; i--) {
            Flight f = flights.get(i);
            Engine.Player target = e.pickups.target(e, f.target);
            if (f.target != 0 && (target == null || !target.alive())) { f.target = 0; f.dirty = true; }
            if (target != null && target.alive()) {
                double wanted = Math.atan2(target.y - f.y, target.x - f.x);
                double delta = Math.atan2(Math.sin(wanted - f.angle), Math.cos(wanted - f.angle));
                f.angle += Engine.clamp(delta, -e.settings.mentorTorpedoTurnSpeed() * dt, e.settings.mentorTorpedoTurnSpeed() * dt);
                if (e.motionTick % 6 == 0) f.dirty = true;
            }
            double nx = f.x + Math.cos(f.angle) * f.speed * dt, ny = f.y + Math.sin(f.angle) * f.speed * dt;
            Engine.Player victim = null;
            double first = Double.POSITIVE_INFINITY;
            for (Engine.Player p : e.damageTargets) if (e.vulnerable(p)) {
                double entry = Engine.ellipseEntry((f.x - p.beforeX) / (20 + RADIUS), (f.y - p.beforeY) / (20 + RADIUS),
                        (nx - p.x) / (20 + RADIUS), (ny - p.y) / (20 + RADIUS));
                if (entry < first || entry == first && victim != null && p.id < victim.id) { first = entry; victim = p; }
            }
            f.age += dt;
            if (victim != null) {
                Classes.hurt(e, victim, planes ? e.combat().alexanderPlane() : e.combat().mentorTorpedo(), victim.x - Math.cos(f.angle) * 40, victim.y - Math.sin(f.angle) * 40);
                remove(i);
            } else if (nx < -RADIUS || nx > ArenaBounds.WIDTH + RADIUS || ny < -RADIUS || ny > ArenaBounds.HEIGHT + RADIUS
                    || f.age + 1e-9 >= (planes ? e.settings.alexanderPlaneLifetime() : e.settings.mentorTorpedoLifetime())) remove(i);
            else { f.x = nx; f.y = ny; }
        }
    }
    private int updates(boolean snapshot, double scale) {
        int count = 0;
        for (Flight f : flights) if (snapshot || f.dirty || scale != encodedScale) count++;
        return count;
    }
    int bytes(boolean snapshot, double scale) { return 12 + updates(snapshot, scale) * BYTES + (snapshot ? 0 : removalCount * 4); }
    void frame(Engine e, ByteBuffer out, boolean snapshot, double scale) {
        out.putInt(size()).putInt(updates(snapshot, scale));
        for (Flight f : flights) if (snapshot || f.dirty || scale != encodedScale) {
            out.putInt(f.id).putInt(e.motionTick).putFloat((float)f.x).putFloat((float)f.y)
                    .putFloat((float)(Math.cos(f.angle) * f.speed * scale)).putFloat((float)(Math.sin(f.angle) * f.speed * scale))
                    .putInt(f.target).putFloat((float)f.angle);
            if (!snapshot) f.dirty = false;
        }
        out.putInt(snapshot ? 0 : removalCount);
        if (!snapshot) { for (int i = 0; i < removalCount; i++) out.putInt(removed[i]); removalCount = 0; encodedScale = scale; }
    }
}
