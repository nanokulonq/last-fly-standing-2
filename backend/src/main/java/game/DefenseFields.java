package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import static game.DefenseContent.*;
import static game.TowerDefense.*;

/** Independent impact areas retain their firing stats after a sale or a target change. */
final class DefenseFields {
    // IDs are sparse. Reserve enough per cell for the maximum boosted attack rate or the longest Mint pool.
    private static final int SLOTS = Math.max(60 * 8, 5 * DefenseBalance.MintPool.MAX_SECONDS);
    private final int[] cursor = new int[DefenseMap.CELLS.size()];

    record Zone(int team, int id, Combination type, double x, double y, int radius, int until,
                @JsonInclude(JsonInclude.Include.NON_DEFAULT) int stacks) {}

    static final class Field {
        final int team, id, owner, start, radius;
        final double damage, burn;
        final DefenseBalance.ComboLevel tier;
        final double power;
        final Combination type;
        final List<DefenseMap.Knot> route;
        double x, y, distance;
        int segment, until, stacks, progress, crucibleLevel, slow;
        boolean changed = true;

        Field(int team, int id, Combination type, Creep target, DefenseBalance.ComboLevel tier,
              int owner, double power, int tick) {
            this.team = team;
            this.tier = tier;
            this.power = power;
            this.id = id;
            this.type = type;
            this.owner = owner;
            start = tick;
            until = tick + 180;
            x = target.x;
            y = target.y;
            radius = tier.effectRadius();
            damage = (type == Dual.MINT ? tier.damage() : tier.skillDamage()) * power;
            burn = tier.burnDamage() * power;
            route = target.route;
            segment = target.segment;
            distance = target.travelTenths / 10.0 * Engine.DT * target.type.speed();
        }

        Zone sample() { return new Zone(team, id, type, x, y, radius, until, stacks); }

        boolean contains(Creep c) {
            double dx = x - c.x, dy = y - c.y;
            return dx * dx + dy * dy <= radius * radius;
        }

        void move() {
            if (distance >= route.getLast().distance()) return;
            distance = Math.min(route.getLast().distance(), distance + 85 * Engine.DT);
            while (route.get(segment + 1).distance() < distance) segment++;
            var from = route.get(segment);
            var to = route.get(segment + 1);
            double t = (distance - from.distance()) / (to.distance() - from.distance());
            x = from.x() + (to.x() - from.x()) * t;
            y = from.y() + (to.y() - from.y()) * t;
            changed = true;
        }
    }

    // Death can happen while iterating active fields. Publish its pools after combat.
    private final List<Field> molten = new ArrayList<>();
    private int poolCursor;

    void molten(int team, Creep c, DefenseAlchemy.Credit credit, int tick) {
        int id = cursor.length * SLOTS + poolCursor;
        poolCursor = (poolCursor + 1) % (Lane.CAPACITY * TEAM_SIZE);
        Field pool = new Field(team, id, Dual.CRUCIBLE, c, credit.tier, credit.owner, credit.power, tick);
        pool.crucibleLevel = credit.crucibleLevel;
        molten.add(pool);
    }

    void flushMolten() {
        for (Field pool : molten) active.put(pool.id, pool);
        molten.clear();
    }

    private final TreeMap<Integer, Field> active = new TreeMap<>();
    // Reuse a packed list for contact checks. Storm areas only matter on discharge ticks.
    private final ArrayList<Field> contact = new ArrayList<>();

    void clear() {
        active.clear();
        molten.clear();
    }

    void sample(List<Zone> zones, boolean snapshot) {
        for (Field field : active.values()) {
            if (snapshot || field.changed) zones.add(field.sample());
            if (!snapshot) field.changed = false;
        }
    }

    Field place(int team, int cell, Combination type, Creep target, DefenseBalance.ComboLevel tier,
               int owner, double power, int tick) {
        int id = cell * SLOTS + cursor[cell];
        cursor[cell] = (cursor[cell] + 1) % SLOTS;
        Field field = new Field(team, id, type, target, tier, owner, power, tick);
        active.put(id, field);
        return field;
    }

    void death(Creep c, int tick, DefenseBalance.TripleSkills skills) {
        for (Field field : active.values()) {
            if (field.type != Triple.ION || field.stacks >= skills.ionMaxStacks() || tick > field.until
                    || !field.contains(c)) continue;
            field.stacks++;
            field.until += 30;
            field.changed = true;
        }
    }

    void step(TowerDefense game, int team, Lane lane, DefenseBalance balance) {
        if (active.isEmpty()) return;
        var skills = balance.tripleSkills();
        int tick = game.tick;
        for (Field field : active.values()) if ((field.type == Dual.STEAM || field.type == Dual.TIDE) && tick < field.until
                || field.type == Dual.ACID || field.type == Dual.CRUCIBLE)
            contact.add(field);
        // Count exposure once per enemy across overlapping circles of the same kind.
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(tick)) continue;
            boolean acid = false;
            int ice = -1;
            Field steam = null;
            for (int j = 0; j < contact.size(); j++) {
                Field field = contact.get(j);
                if (field.type == Dual.TIDE) {
                    if (field.slow > ice && field.contains(c)) ice = field.slow;
                } else if (field.type == Dual.ACID) {
                    if (!acid && field.contains(c)) acid = true;
                } else if (field.type == Dual.CRUCIBLE) {
                    if (field.contains(c)) DefenseAlchemy.ignite(game, c, field.tier, field.owner, field.power,
                            field.crucibleLevel, field.damage);
                } else if ((steam == null || field.burn > steam.burn) && field.contains(c)) {
                    steam = field;
                }
            }
            if (acid && !c.warded(tick)) {
                // The last contact is followed by 180 full ticks of lingering corrosion.
                if (tick >= c.acidUntil) c.corrosion = 0;
                if (tick > c.acidUntil - 180) c.acidTicks = 0;
                c.acidUntil = tick + 1 + 180;
                if (++c.acidTicks == 60) {
                    c.acidTicks = 0;
                    c.corrosion = Math.min(6, c.corrosion + 1);
                }
            } else c.acidTicks = 0;
            c.iceSlow = Math.max(0, ice);
            if (ice < 0 || c.ignoresSlowAndStun(tick)) c.iceTicks = 0;
            else if (++c.iceTicks == 101 && c.freezable(tick) && c.stun(tick, 45))
                c.freezeReadyAt = c.stunUntil + FREEZE_COOLDOWN_TICKS;
            if (c.steam != null && steam == null) game.burn(c, c.steam.burn, c.steam.owner, Element.FIRE);
            c.steam = steam;
        }

        contact.clear();
        for (Field field : active.values()) {
            int age = tick - field.start;
            if (field.type == Triple.CYCLONE) cyclone(game, team, lane, field, skills.cycloneMaxRate());
            else if (field.type == Dual.STORM && age % 30 == 0) discharge(game, team, lane, field);
            else if ((field.type == Dual.STEAM || field.type == Dual.ACID) && age % 30 == 0 ||
                    field.type == Dual.MINT && age % balance.mintPool().intervalTicks() == 0 ||
                    field.type == Triple.ION && age % skills.ionPulseTicks() == 0) {
                // Capture damage once so a death benefits the next pulse, independent of slot order.
                Element element = field.type instanceof Dual dual ? dual.damage : Triple.ION.damage;
                double damage = field.damage * (1 + field.stacks * skills.ionBonusPercent() / 100.0);
                for (int i = 0; i < lane.size; i++) {
                    Creep c = lane.enemies[i];
                    if (c != null && c.targetable(tick) && field.contains(c))
                        game.secondaryHit(team, lane, i, damage, element, field.owner, field.x, field.y);
                }
            }
            game.resolveShards(team, lane);
        }
        active.values().removeIf(field -> tick >= field.until);
    }

    private static void cyclone(TowerDefense game, int team, Lane lane, Field field, int limit) {
        field.move();
        int count = 0, target = -1;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(game.tick) || !field.contains(c)) continue;
            c.slow(game.tick, game.members.get(field.owner).talents.slow(2), field.slow);
            count++;
            double dx = c.x - field.x, dy = c.y - field.y;
            double distance = dx * dx + dy * dy;
            if (distance < nearest) {
                nearest = distance;
                target = i;
            }
        }
        field.progress += Math.min(count, limit);
        if (field.progress < 60) return;
        field.progress -= 60;
        Creep c = lane.enemies[target];
        if (game.shots.size() < TEAMS * DefenseMap.CELLS.size())
            game.shots.add(new Shot(team, -1, -1, c.x + 30, c.y - 150, game.tick, 0,
                    List.of(new Link(c.id, c.x, c.y)), null, null));
        if (c.parry()) return;
        game.secondaryHit(team, lane, target, field.damage, Element.FROST, field.owner, field.x, field.y);
    }

    private static boolean alreadyHit(List<Link> links, int id) {
        for (int i = 0; i < links.size(); i++) if (links.get(i).target() == id) return true;
        return false;
    }

    private static void discharge(TowerDefense game, int team, Lane lane, Field field) {
        double x = field.x, y = field.y;
        List<Link> links = new ArrayList<>(3);
        for (int jump = 0; jump < 3; jump++) {
            int target = -1;
            double nearest = Double.POSITIVE_INFINITY;
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c == null || !c.targetable(game.tick) || !field.contains(c)) continue;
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
            double fromX = x, fromY = y;
            x = c.x;
            y = c.y;
            links.add(new Link(c.id, x, y));
            if (c.parry()) break;
            c.stun(game.tick, 18);
            game.secondaryHit(team, lane, target, field.damage, Element.WATER, field.owner, fromX, fromY);
        }
        if (!links.isEmpty() && game.shots.size() < TEAMS * DefenseMap.CELLS.size())
            game.shots.add(new Shot(team, -1, -1, field.x, field.y, game.tick, 0, links, null, null));
    }
}
