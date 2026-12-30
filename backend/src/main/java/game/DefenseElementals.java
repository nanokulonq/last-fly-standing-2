package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** One area's swords, portals and surges cast by elemental Vlad, Alexander and Timur. All of them outlive the caster. */
final class DefenseElementals {
    static final int SWORD_PERIOD = 10 * 60, SWORDS = 2, SWORD_HITS = 10, SWORD_OFFSET = 72;
    static final int PORTAL_PERIOD = 8 * 60, PORTAL_TICKS = 6 * 60, PORTAL_RADIUS = 200;
    static final double ECHO_HP = .4;
    static final int SURGE_PERIOD = 7 * 60, SURGE_TICKS = 3 * 60, SURGE_RADIUS = 200, SURGE_SPEED = 500;
    // Whole groups of elementals can cast together. Bound contact checks and frame size per area.
    static final int MAX_PORTALS = 32, MAX_SURGES = 32;

    /** Stands between a plot and the closest road. It stays in the ground when the tower is sold or moved. */
    record Sword(int cell, double x, double y, int hits, int start) {}

    record Portal(double x, double y, int radius, int start, int until,
                  @JsonInclude(JsonInclude.Include.NON_DEFAULT) int souls) {}

    record Surge(int team, int id, double x, double y, double direction, int radius, int until) {}

    private static final class Rift {
        final double x, y;
        final int start;
        final List<Creep> fallen = new ArrayList<>();

        Rift(Bearing at, int start) {
            x = at.x();
            y = at.y();
            this.start = start;
        }

        int until() { return start + PORTAL_TICKS; }
    }

    private static final class Flow {
        final int id, start;
        final List<Knot> route;
        double distance;
        Bearing at;

        Flow(int id, Creep timur, int start) {
            this.id = id;
            this.start = start;
            route = timur.route;
            distance = timur.distance();
            at = along(route, distance);
        }
    }

    private final Sword[] swords = new Sword[CELLS.size()];
    private int swordCount, nextSurge;
    private final List<Rift> rifts = new ArrayList<>();
    private final List<Flow> flows = new ArrayList<>();

    void clear() {
        java.util.Arrays.fill(swords, null);
        swordCount = 0;
        rifts.clear();
        flows.clear();
    }

    private static boolean within(double dx, double dy, int radius) { return dx * dx + dy * dy <= radius * radius; }

    /** Returns true when the area snapshot changes. */
    boolean cast(Creep boss, Lane lane, int tick, RandomGenerator random) {
        int age = tick - boss.spawnedAt;
        if (boss.boss(Element.FIRE) && age % SWORD_PERIOD == 0) {
            boolean planted = false;
            for (int i = 0; i < SWORDS; i++) planted |= plant(lane, tick, random);
            return planted;
        }
        if (boss.boss(Element.FROST) && age % PORTAL_PERIOD == 0 && rifts.size() < MAX_PORTALS) {
            rifts.add(new Rift(along(boss.route, boss.distance() + PORTAL_RADIUS), tick));
            return true;
        }
        if (boss.boss(Element.WATER) && age % SURGE_PERIOD == 0 && flows.size() < MAX_SURGES) flows.add(new Flow(nextSurge++, boss, tick));
        return false;
    }

    private boolean plant(Lane lane, int tick, RandomGenerator random) {
        int cell = -1, count = 0;
        for (int i = 0; i < swords.length; i++)
            if (lane.towers[i] != null && swords[i] == null && (++count == 1 || random.nextInt(count) == 0)) cell = i;
        if (cell < 0) return false;
        Cell p = CELLS.get(cell);
        Spot road = null;
        for (var route : ROUTES) {
            Spot spot = project(route, p.x(), p.y());
            if (road == null || spot.gap() < road.gap()) road = spot;
        }
        double angle = Math.atan2(road.y() - p.y(), road.x() - p.x());
        swords[cell] = new Sword(cell, p.x() + SWORD_OFFSET * Math.cos(angle), p.y() + SWORD_OFFSET * Math.sin(angle),
                SWORD_HITS, tick);
        swordCount++;
        return true;
    }

    /** The sword covering this direction from its own plot: a 90° sector, borders included. */
    Sword guarding(int cell, double dx, double dy) {
        Sword s = swords[cell];
        if (s == null) return null;
        Cell p = CELLS.get(cell);
        double ux = s.x - p.x(), uy = s.y - p.y();
        double along = ux * dx + uy * dy;
        return along > 0 && along >= Math.abs(ux * dy - uy * dx) ? s : null;
    }

    boolean hasSwords() { return swordCount > 0; }

    /** An idle tower clears its own sword first, then the closest one in range. */
    Sword target(int cell, int range) {
        if (swordCount == 0) return null;
        if (swords[cell] != null) return swords[cell];
        Cell p = CELLS.get(cell);
        Sword target = null;
        double nearest = (double) range * range;
        for (Sword s : swords) {
            if (s == null) continue;
            double dx = s.x - p.x(), dy = s.y - p.y(), distance = dx * dx + dy * dy;
            if (distance > nearest || target != null && distance == nearest) continue;
            nearest = distance;
            target = s;
        }
        return target;
    }

    /** Every attack counts once, whatever its damage. */
    void strike(Sword s) {
        if (s.hits > 1) {
            swords[s.cell] = new Sword(s.cell, s.x, s.y, s.hits - 1, s.start);
            return;
        }
        swords[s.cell] = null;
        swordCount--;
    }

    /** One shot of a fixed line weapon also hits every sword on its strip. */
    boolean pierce(int cell, double direction, int range, int halfWidth) {
        if (swordCount == 0) return false;
        Cell p = CELLS.get(cell);
        double ux = Math.cos(direction), uy = Math.sin(direction);
        boolean hit = false;
        for (Sword s : swords) {
            if (s == null) continue;
            double dx = s.x - p.x(), dy = s.y - p.y();
            if (dx * ux + dy * uy < 0 || !within(dx, dy, range) || Math.abs(dx * uy - dy * ux) > halfWidth) continue;
            strike(s);
            hit = true;
        }
        return hit;
    }

    /** Overlapping portals share their victims: the oldest one keeps the soul. */
    void fallen(Creep c, int tick) {
        if (!c.ordinary() || c.echo) return;
        for (Rift rift : rifts) {
            if (tick >= rift.until() || !within(c.x - rift.x, c.y - rift.y, PORTAL_RADIUS)) continue;
            if (rift.fallen.size() < Lane.CAPACITY) rift.fallen.add(c);
            return;
        }
    }

    boolean carries(Creep c, int tick) {
        if (flows.isEmpty() || !c.ordinary()) return false;
        for (Flow flow : flows)
            if (flow.start < tick && within(c.x - flow.at.x(), c.y - flow.at.y(), SURGE_RADIUS)) return true;
        return false;
    }

    /** Runs after all movement. Returns true when a portal closes. */
    boolean step(Lane lane, int tick) {
        for (Flow flow : flows) {
            if (flow.start == tick) continue;
            flow.distance += SURGE_SPEED * Engine.DT;
            flow.at = along(flow.route, flow.distance);
        }
        if (!flows.isEmpty()) flows.removeIf(flow -> tick >= flow.start + SURGE_TICKS);
        boolean closed = false;
        while (!rifts.isEmpty() && rifts.getFirst().until() <= tick) {
            for (Creep c : rifts.removeFirst().fallen) lane.echo(c, tick);
            closed = true;
        }
        return closed;
    }

    List<Sword> swords() {
        if (swordCount == 0) return List.of();
        return java.util.Arrays.stream(swords).filter(java.util.Objects::nonNull).toList();
    }

    List<Portal> portals() {
        return rifts.stream().map(r -> new Portal(r.x, r.y, PORTAL_RADIUS, r.start, r.until(), r.fallen.size())).toList();
    }

    void sample(int team, List<Surge> surges) {
        for (Flow f : flows) surges.add(new Surge(team, f.id, f.at.x(), f.at.y(), f.at.direction(),
                SURGE_RADIUS, f.start + SURGE_TICKS));
    }
}
