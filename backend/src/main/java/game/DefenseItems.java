package game;

import java.util.*;
import java.util.random.RandomGenerator;

import static game.TowerDefense.*;

/** Personal equipment and team-local item effects. All deadlines use simulation ticks. */
final class DefenseItems {
    static final int EQUIPPED = 3;
    sealed interface Item permits DefenseContent.Element, Reward { String name(); }
    enum Reward implements Item { HONEY, COIN, MEDAL, ROD, TORPEDO, HANDS, ORDER, INJECTION, DEPOSITS }

    record Settings(int honeyCooldown, int honeyDuration, int honeyRadius, int honeySpeed,
                    int honeySlow, int honeyVulnerability, int coinMultiplier,
                    double medalSeconds, double medalCap, int rodChance,
                    int torpedoCooldown, int torpedoRadius, int torpedoSpeed, int torpedoDamage,
                    int injectionCooldown, int injectionDuration, int injectionMultiplier, int discount) {
        static final Settings DEFAULT = new Settings(30, 10, 360, 1400, 60, 25, 2, .5, 5, 50,
                30, 320, 1200, 15, 45, 15, 4, 15);

        Settings {
            if (!between(honeyCooldown, 1, 600) || !between(honeyDuration, 1, 60)
                    || !between(honeyRadius, 1, 5000) || !between(honeySpeed, 100, 10000)
                    || !between(honeySlow, 0, 100) || !between(honeyVulnerability, 0, 500)
                    || !between(coinMultiplier, 1, 10) || !seconds(medalSeconds) || !seconds(medalCap)
                    || !between(rodChance, 0, 100) || !between(torpedoCooldown, 1, 600)
                    || !between(torpedoRadius, 1, 5000) || !between(torpedoSpeed, 100, 10000)
                    || !between(torpedoDamage, 1, 100) || !between(injectionCooldown, 1, 600)
                    || !between(injectionDuration, 1, 600) || !between(injectionMultiplier, 1, 12)
                    || !between(discount, 0, 100))
                throw new IllegalArgumentException("Invalid defense settings.");
        }

        private static boolean between(int value, int min, int max) { return value >= min && value <= max; }
        private static boolean seconds(double value) {
            return value >= .1 && value <= 60 && Math.round(value * 10) / 10.0 == value;
        }
    }

    static IllegalArgumentException invalid() { return new IllegalArgumentException("Cannot use this item."); }

    static final class Inventory {
        final Item[] slots = new Item[EQUIPPED + 9];
        final Set<Item> locked = new HashSet<>();
        final EnumMap<Reward, Integer> cooldowns = new EnumMap<>(Reward.class);
        private final EnumSet<Reward> available = EnumSet.allOf(Reward.class);
        private int pending;
        List<Reward> offer = List.of();

        boolean equipped(Reward reward) {
            for (int i = 0; i < EQUIPPED; i++) if (slots[i] == reward) return !locked.contains(reward);
            return false;
        }

        Item ready(int slot, String expected, int tick) {
            if (slot < 0 || slot >= EQUIPPED || slots[slot] == null || !slots[slot].name().equals(expected)
                    || locked.contains(slots[slot]) || cooldowns.getOrDefault(slots[slot], 0) > tick) throw invalid();
            return slots[slot];
        }

        void move(int from, int to, String expected, String other) {
            if (from < 0 || from >= slots.length || to < 0 || to >= slots.length || from == to
                    || slots[from] == null || !slots[from].name().equals(expected)
                    || !(slots[to] == null ? "" : slots[to].name()).equals(other)) throw invalid();
            locked.add(slots[from]);
            if (slots[to] != null) locked.add(slots[to]);
            Item swap = slots[to];
            slots[to] = slots[from];
            slots[from] = swap;
        }

        void cleared(RandomGenerator random) {
            if (pending >= available.size()) return;
            if (++pending == 1) roll(random);
        }

        void choose(String name, RandomGenerator random) {
            Reward item = offer.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow(DefenseItems::invalid);
            int slot = Arrays.asList(slots).indexOf(null);
            if (slot < 0) throw invalid();
            slots[slot] = item;
            available.remove(item);
            pending--;
            roll(random);
        }

        private void roll(RandomGenerator random) {
            if (pending == 0) { offer = List.of(); return; }
            var options = new ArrayList<>(available);
            Collections.shuffle(options, random);
            offer = List.copyOf(options.subList(0, Math.min(3, options.size())));
        }
    }

    record Cast(Reward item, int owner, double fromX, double fromY, double x, double y,
                int radius, int start, int impact, int until) {
        boolean covers(Creep c) {
            double dx = c.x - x, dy = c.y - y;
            return dx * dx + dy * dy <= radius * radius;
        }
    }

    // Bounded by two owners, minimum cooldown, maximum flight distance and duration.
    static void launch(Lane lane, Member m, Reward item, double x, double y, int tick, Settings s) {
        if (!(x >= 0 && x <= DefenseMap.WIDTH && y >= 0 && y <= DefenseMap.HEIGHT)) throw invalid();
        boolean honey = item == Reward.HONEY;
        int speed = honey ? s.honeySpeed : s.torpedoSpeed;
        int impact = tick + Math.max(1, (int) Math.ceil(Math.hypot(m.x - x, m.y - y) * 60 / speed));
        lane.casts.add(new Cast(item, m.id, m.x, m.y, x, y, honey ? s.honeyRadius : s.torpedoRadius,
                tick, impact, impact + (honey ? s.honeyDuration * 60 : 24)));
        m.items.cooldowns.put(item, tick + (honey ? s.honeyCooldown : s.torpedoCooldown) * 60);
    }

    static double honeyFactor(Lane lane, Creep c, int tick, double multiplier) {
        double factor = 1;
        for (Cast cast : lane.casts)
            if (cast.item == Reward.HONEY && tick >= cast.impact && tick < cast.until && cast.covers(c))
                factor *= multiplier;
        return factor;
    }

    static void impacts(TowerDefense game, int team, Lane lane, Settings s) {
        for (Cast cast : lane.casts) {
            if (cast.item != Reward.TORPEDO || cast.impact != game.tick) continue;
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c != null && c.targetable(game.tick) && cast.covers(c))
                    game.secondaryHit(team, lane, i, c.maxHp() * s.torpedoDamage / 100, DefenseContent.Element.PHYSICAL, cast.owner);
            }
            game.resolveShards(team, lane);
        }
    }
}
