package game;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import static game.DefenseContent.*;
import static game.TowerDefense.*;

/** Each impact has its own three-second lifetime, even after a sale or a target change. */
final class DefenseFields {
    // 5 attacks/s for 3 seconds. A sell/rebuild loop can only replace the oldest slot.
    private static final int SLOTS = 15;
    private final int[] cursor = new int[DefenseMap.CELLS.size()];

    record Zone(int team, int id, Dual type, double x, double y, int radius, int until) {
        boolean contains(Creep c) {
            double dx = x - c.x, dy = y - c.y;
            return dx * dx + dy * dy <= radius * radius;
        }
    }

    record Field(Zone zone, int owner, double damage, double burn, int start) {}

    private final TreeMap<Integer, Field> active = new TreeMap<>();
    private final TreeMap<Integer, Zone> updates = new TreeMap<>();
    // Reuse a packed list for contact checks. Storm areas only matter on discharge ticks.
    private final ArrayList<Field> contact = new ArrayList<>();

    void clear() {
        active.clear();
        updates.clear();
    }

    void sample(List<Zone> zones, boolean snapshot) {
        if (snapshot) {
            for (Field field : active.values()) zones.add(field.zone);
        } else {
            zones.addAll(updates.values());
            updates.clear();
        }
    }

    void place(int team, int cell, Dual type, double x, double y, DefenseBalance.DualLevel tier,
               int owner, double power, int tick) {
        int id = cell * SLOTS + cursor[cell];
        cursor[cell] = (cursor[cell] + 1) % SLOTS;
        Zone zone = new Zone(team, id, type, x, y, tier.effectRadius(), tick + 180);
        active.put(id, new Field(zone, owner, tier.skillDamage() * power, tier.burnDamage() * power, tick));
        updates.put(id, zone);
    }

    void step(TowerDefense game, int team, Lane lane) {
        if (active.isEmpty()) return;
        int tick = game.tick;
        for (Field field : active.values()) if (field.zone.type != Dual.STORM && tick < field.zone.until)
            contact.add(field);
        // Ice exposure and leaving steam are per enemy, including overlapping circles.
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(tick)) continue;
            boolean ice = false;
            Field steam = null;
            for (int j = 0; j < contact.size(); j++) {
                Field field = contact.get(j);
                if (field.zone.type == Dual.TIDE) {
                    if (!ice && field.zone.contains(c)) ice = true;
                } else if ((steam == null || field.burn > steam.burn) && field.zone.contains(c)) {
                    steam = field;
                }
            }
            if (!ice) c.iceTicks = 0;
            else if (++c.iceTicks == 101) c.stun(tick, 45);
            if (c.steam != null && steam == null) game.burn(c, c.steam.burn, c.steam.owner, Element.FIRE);
            c.steam = steam;
        }

        contact.clear();
        var iterator = active.values().iterator();
        while (iterator.hasNext()) {
            Field field = iterator.next();
            Zone z = field.zone;
            if ((tick - field.start) % 30 == 0) {
                if (z.type == Dual.STORM) discharge(game, team, lane, field);
                if (z.type == Dual.STEAM) for (int i = 0; i < lane.size; i++) {
                    Creep c = lane.enemies[i];
                    if (c != null && c.targetable(tick) && z.contains(c))
                        game.secondaryHit(team, lane, i, field.damage, Element.FIRE, field.owner);
                }
            }
            if (tick >= z.until) iterator.remove();
        }
    }

    private static boolean alreadyHit(List<Link> links, int id) {
        for (int i = 0; i < links.size(); i++) if (links.get(i).target() == id) return true;
        return false;
    }

    private static void discharge(TowerDefense game, int team, Lane lane, Field field) {
        Zone z = field.zone;
        double x = z.x, y = z.y;
        List<Link> links = new ArrayList<>(3);
        for (int jump = 0; jump < 3; jump++) {
            int target = -1;
            double nearest = Double.POSITIVE_INFINITY;
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c == null || !c.targetable(game.tick) || !z.contains(c)) continue;
                if (alreadyHit(links, c.id)) continue;
                double dx = x - c.x, dy = y - c.y;
                double distance = dx * dx + dy * dy;
                if (distance < nearest) {
                    nearest = distance;
                    target = i;
                }
            }
            if (target < 0) break;
            Creep c = lane.enemies[target];
            x = c.x;
            y = c.y;
            links.add(new Link(c.id, x, y));
            c.stun(game.tick, 18);
            game.secondaryHit(team, lane, target, field.damage, Element.WATER, field.owner);
        }
        if (!links.isEmpty() && game.shots.size() < TEAMS * DefenseMap.CELLS.size())
            game.shots.add(new Shot(team, -1, -1, z.x, z.y, game.tick, 0, links, null, null));
    }
}
