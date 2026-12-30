package game;

import java.util.*;
import java.util.random.RandomGenerator;

import static game.TowerDefense.*;

/** Personal equipment and team-local item effects. All deadlines use simulation ticks. */
final class DefenseItems {
    static final int EQUIPPED = 6;
    sealed interface Item permits DefenseContent.Element, Reward, DefenseBait.Item, DefenseMercenaries.Kind { String name(); }
    enum Reward implements Item {
        HONEY, COIN, MEDAL, ROD, TORPEDO, HANDS, ORDER, INJECTION, DEPOSITS,
        LOGIC, KEYCLOAK, STELE, ROADMAP, EXCHANGE, PLATING, CIGAR, WRENCH, GEYSERBEAM
    }

    record Settings(int honeyCooldown, int honeyDuration, int honeyRadius, int honeySpeed,
                    int honeySlow, int honeyVulnerability, int coinMultiplier,
                    double medalSeconds, double medalCap, int rodChance,
                    int torpedoCooldown, int torpedoRadius, int torpedoSpeed, int torpedoDamage,
                    int injectionCooldown, int injectionDuration, int injectionMultiplier, int discount,
                    int logicCooldown, int logicDuration, int logicMultiplier, int logicChance,
                    int keycloakCooldown, int keycloakDuration, int steleCooldown, int steleHp,
                    int roadmapHp, int roadmapMultiplier, int exchangeDuration,
                    int platingInterval, int platingHp,
                    int cigarCooldown, int cigarDuration, int cigarSlow, int wrenchCooldown,
                    int geyserbeamCooldown, int geyserbeamDuration, int geyserbeamRadius) {
        static final Settings DEFAULT = new Settings(30, 10, 360, 1400, 60, 25, 2, .5, 5, 50,
                30, 320, 1200, 15, 45, 15, 4, 15,
                20, 15, 4, 50, 20, 4, 90, 10, 5, 2, 3, 10, 1, 40, 10, 30, 15, 50, 5, 360);

        Settings {
            if (!between(honeyCooldown, 1, 600) || !between(honeyDuration, 1, 60)
                    || !between(honeyRadius, 1, 5000) || !between(honeySpeed, 100, 10000)
                    || !between(honeySlow, 0, 100) || !between(honeyVulnerability, 0, 500)
                    || !between(coinMultiplier, 1, 10) || !seconds(medalSeconds) || !seconds(medalCap)
                    || !between(rodChance, 0, 100) || !between(torpedoCooldown, 1, 600)
                    || !between(torpedoRadius, 1, 5000) || !between(torpedoSpeed, 100, 10000)
                    || !between(torpedoDamage, 1, 100) || !between(injectionCooldown, 1, 600)
                    || !between(injectionDuration, 1, 600) || !between(injectionMultiplier, 1, 12)
                    || !between(discount, 0, 100)
                    || !between(logicCooldown, 1, 600) || !between(logicDuration, 1, 600)
                    || !between(logicMultiplier, 1, 100) || !between(logicChance, 0, 100)
                    || !between(keycloakCooldown, 1, 600) || !between(keycloakDuration, 1, 600)
                    || !between(steleCooldown, 1, 600) || !between(steleHp, 1, 10000)
                    || !between(roadmapHp, 1, DefenseContent.GOAL_HP) || !between(roadmapMultiplier, 1, 10)
                    || !between(exchangeDuration, 1, 10)
                    || !between(platingInterval, 1, 600) || !between(platingHp, 1, DefenseContent.GOAL_HP)
                    || !between(cigarCooldown, 1, 600) || !between(cigarDuration, 1, 600)
                    || !between(cigarSlow, 0, 100) || !between(wrenchCooldown, 1, 600)
                    || !between(geyserbeamCooldown, 1, 600) || !between(geyserbeamDuration, 1, 60)
                    || !between(geyserbeamRadius, 1, 5000))
                throw new IllegalArgumentException("Invalid defense settings.");
        }

        private static boolean between(int value, int min, int max) { return value >= min && value <= max; }
        private static boolean seconds(double value) {
            return value >= .1 && value <= 60 && Math.round(value * 10) / 10.0 == value;
        }
    }

    static IllegalArgumentException invalid() { return new IllegalArgumentException("Cannot use this item."); }

    /** The drawn item is already stored. The deadline only times the reel on the client. */
    record Spin(Reward item, int start, int until) {}

    static final class Inventory {
        final Item[] slots = new Item[EQUIPPED + 18];
        final Set<Integer> lockedContracts = new HashSet<>();
        final Set<Item> locked = new HashSet<>();
        final EnumMap<Reward, Integer> cooldowns = new EnumMap<>(Reward.class);
        private final EnumSet<Reward> available = EnumSet.allOf(Reward.class);
        private int pending;
        int extraChoices;
        List<Reward> offer = List.of();
        Spin spin;
        int platingTicks;

        boolean equipped(Reward reward) {
            for (int i = 0; i < EQUIPPED; i++) if (slots[i] == reward) return !locked.contains(reward);
            return false;
        }

        Item ready(int slot, String expected, int tick) {
            if (slot < 0 || slot >= EQUIPPED || slots[slot] == null || !slots[slot].name().equals(expected)
                    || lockedContracts.contains(slot) || locked.contains(slots[slot]) || cooldowns.getOrDefault(slots[slot], 0) > tick) throw invalid();
            return slots[slot];
        }

        // Contracts can have duplicates. Moving one must not lock the others.
        private void lockMoved(int from, int to) {
            if (slots[from] instanceof DefenseMercenaries.Kind || slots[from] == DefenseBait.Item.BAIT ||
                    slots[from] == Reward.ORDER || slots[from] == Reward.EXCHANGE) lockedContracts.add(to);
            else {
                lockedContracts.remove(to);
                if (slots[from] != null && slots[from] != Reward.ROADMAP) locked.add(slots[from]);
            }
        }

        /** Returns true when the move puts the roadmap to work. It can never leave its equipped slot. */
        boolean move(int from, int to, String expected, String other, boolean roadmapActive) {
            if (from < 0 || from >= slots.length || to < 0 || to >= slots.length || from == to
                    || slots[from] == null || !slots[from].name().equals(expected)
                    || !(slots[to] == null ? "" : slots[to].name()).equals(other)
                    || from < EQUIPPED && slots[from] == Reward.ROADMAP
                    || to < EQUIPPED && slots[to] == Reward.ROADMAP) throw invalid();
            boolean activatesRoadmap = to < EQUIPPED && slots[from] == Reward.ROADMAP
                    || from < EQUIPPED && slots[to] == Reward.ROADMAP;
            if (activatesRoadmap && roadmapActive) throw new IllegalArgumentException("Your team already has a 1C roadmap equipped.");
            lockMoved(from, to);
            lockMoved(to, from);
            Item swap = slots[to];
            slots[to] = slots[from];
            slots[from] = swap;
            return activatesRoadmap;
        }

        private int free(int start) {
            for (int i = start; i < slots.length; i++) if (slots[i] == null) return i;
            return -1;
        }

        // Full storage defers delivery without expanding the inventory.
        final Map<Item, Integer> pendingCatches = new LinkedHashMap<>();

        void deliver() {
            var entries = pendingCatches.entrySet().iterator();
            while (entries.hasNext()) {
                var e = entries.next();
                int slot;
                while (e.getValue() > 0 && (slot = free(0)) >= 0) {
                    slots[slot] = e.getKey();
                    e.setValue(e.getValue() - 1);
                }
                if (e.getValue() > 0) break;
                entries.remove();
            }
        }

        void exchange(int slot, int tick, int duration, RandomGenerator random) {
            // Without backpack space the prize takes the exchange's place, where the roadmap would apply unasked.
            boolean room = free(EQUIPPED) >= 0;
            var options = new ArrayList<>(available);
            options.remove(Reward.EXCHANGE);
            if (!room) options.remove(Reward.ROADMAP);
            if (options.isEmpty()) throw invalid();
            Reward item = options.get(random.nextInt(options.size()));
            slots[slot] = null;
            slots[free(room ? EQUIPPED : 0)] = item;
            available.remove(item);
            pending = Math.min(pending, available.size());
            if (offer.contains(item)) roll(random);
            spin = new Spin(item, tick, tick + duration);
        }

        void cleared(RandomGenerator random) {
            if (pending >= available.size()) return;
            if (++pending == 1) roll(random);
        }

        void choose(String name, RandomGenerator random) {
            Reward item = offer.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow(DefenseItems::invalid);
            int slot = free(item == Reward.ROADMAP ? EQUIPPED : 0);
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
            offer = List.copyOf(options.subList(0, Math.min(3 + extraChoices, options.size())));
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
                tick, impact, impact + (honey ? m.talents.slow(s.honeyDuration * 60) : 24)));
        m.items.cooldowns.put(item, tick + (honey ? s.honeyCooldown : s.torpedoCooldown) * 60);
    }

    /** An intact wall across every route within reach. Distances are measured from each entrance. */
    static final class Stele {
        static final int REACH = 120, STANDOFF = 70, CLEARANCE = 90;
        static final int LIMIT_PER_PLAYER = 3;
        final int id, owner, maxHp;
        final double x, y;
        final double[] at = new double[DefenseMap.ROUTES.size()];
        int hp;

        private Stele(int id, int owner, double x, double y, int hp) {
            this.id = id;
            this.owner = owner;
            this.hp = maxHp = hp;
            var nearest = DefenseMap.ROUTES.stream().map(route -> DefenseMap.project(route, x, y))
                    .min(Comparator.comparingDouble(DefenseMap.Spot::gap)).orElseThrow();
            if (nearest.gap() > REACH) throw invalid();
            double sumX = 0, sumY = 0;
            int count = 0;
            for (int i = 0; i < at.length; i++) {
                var route = DefenseMap.ROUTES.get(i);
                var spot = DefenseMap.project(route, nearest.x(), nearest.y());
                at[i] = Double.NaN;
                if (spot.gap() > REACH) continue;
                if (spot.distance() < REACH || spot.distance() > route.getLast().distance() - DefenseMap.TILE) throw invalid();
                at[i] = spot.distance();
                sumX += spot.x();
                sumY += spot.y();
                count++;
            }
            this.x = sumX / count;
            this.y = sumY / count;
        }

        static Stele place(Lane lane, int owner, double x, double y, int hp) {
            if (!(x >= 0 && x <= DefenseMap.WIDTH && y >= 0 && y <= DefenseMap.HEIGHT)) throw invalid();
            var stele = new Stele(lane.nextWall, owner, x, y, hp);
            int owned = 0;
            for (Stele other : lane.walls) {
                if (other.owner == owner && ++owned >= LIMIT_PER_PLAYER) throw invalid();
                if (Math.hypot(other.x - stele.x, other.y - stele.y) < DefenseMap.TILE) throw invalid();
            }
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                // NaN never compares, so other routes stay out of the check.
                if (c != null && c.ghostUntil == 0 && c.unit != VadimUnit.DRONE && Math.abs(c.distance() - stele.at[c.routeIndex]) < CLEARANCE)
                    throw invalid();
            }
            lane.nextWall++;
            lane.walls.add(stele);
            return stele;
        }
    }

    record Wall(int id, int owner, double x, double y, int hp, int maxHp) {}

    static void beam(Lane lane, Member m, double x, double y, int tick, Settings s) {
        if (!(x >= 0 && x <= DefenseMap.WIDTH && y >= 0 && y <= DefenseMap.HEIGHT)) throw invalid();
        lane.casts.add(new Cast(Reward.GEYSERBEAM, m.id, m.x, m.y, x, y, s.geyserbeamRadius, tick, tick + 1, tick + 46));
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
            if (cast.item == Reward.HONEY || cast.impact != game.tick) continue;
            if (cast.item == Reward.GEYSERBEAM) {
                for (int i = 0; i < lane.size; i++) {
                    Creep c = lane.enemies[i];
                    if (c != null && c.targetable(game.tick) && cast.covers(c)) c.scare(game.tick, s.geyserbeamDuration * 60);
                }
                continue;
            }
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c != null && c.targetable(game.tick) && cast.covers(c))
                    game.effectHit(team, lane, i, c.maxHp() * s.torpedoDamage / 100, DefenseContent.Element.PHYSICAL, cast.owner,
                            cast.x, cast.y);
            }
            game.resolveShards(team, lane);
        }
    }
}
