package game;

import java.util.*;
import java.util.random.RandomGenerator;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;
import static game.DefenseMercenaries.Kind.*;

/** Contracts and their living units belong to the receiving arena. */
final class DefenseMercenaries {
    enum Kind implements DefenseItems.Item {
        BODYGUARD(75), DRUMMER(75), MEDIC(100), QUEEN(100), CHARMER(125),
        ADMIN(150), VAT(150), MIRROR(175), INFECTOR(175), BUS(250), GOMEL(250), ZHUKOV(500),
        MINI_RITA(0), PARASITE(0);

        final int cost;
        Kind(int cost) { this.cost = cost; }
    }

    record Stats(double hpMultiplier, double speed) {
        Stats {
            if (!(hpMultiplier > 0 && hpMultiplier <= 10000 && speed > 0 && speed <= 5000))
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }

    static Map<Kind, Stats> defaults() {
        return Map.ofEntries(Map.entry(BODYGUARD, new Stats(5, 200)), Map.entry(DRUMMER, new Stats(3, 200)),
                Map.entry(MEDIC, new Stats(3, 200)), Map.entry(QUEEN, new Stats(4, 150)),
                Map.entry(CHARMER, new Stats(6, 200)), Map.entry(ADMIN, new Stats(2.5, 150)),
                Map.entry(VAT, new Stats(4, 200)), Map.entry(MIRROR, new Stats(3.5, 200)),
                Map.entry(INFECTOR, new Stats(3, 250)), Map.entry(BUS, new Stats(10, 150)),
                Map.entry(GOMEL, new Stats(5, 200)), Map.entry(ZHUKOV, new Stats(15, 200)));
    }

    record Order(Kind item, int route, int sender) {}
    private static final Kind[] CHEAP = Arrays.stream(Kind.values()).filter(k -> k.cost > 0 && k.cost < 150).toArray(Kind[]::new);
    private static final int ALLY_RADIUS = 600;
    private static final int ENTRANCE_INTERVAL = 3 * 60;
    // Keep recurring summons bounded independently of normal releases and reserved wave splits.
    private static final int LIMIT = 256;
    final List<Order> orders = new ArrayList<>(3);
    int tapes, lastWave, count;
    boolean damaged;
    private final List<Creep> active = new ArrayList<>();
    private final List<Creep> waiting = new ArrayList<>(3);
    private final List<Creep> pending = new ArrayList<>();
    private final Map<Integer, Creep> seats = new HashMap<>();
    private int ordinal;

    static final class Unit {
        final Kind kind;
        final int sender;
        final double baseHp;
        Turret previous;
        int threshold = 3;
        boolean used;
        double savings;
        List<Creep> passengers;
        final int[] hits, until;

        Unit(Kind kind, int sender, double baseHp) {
            this.kind = kind;
            this.sender = sender;
            this.baseHp = baseHp;
            hits = kind == MIRROR ? new int[Element.values().length] : null;
            until = kind == MIRROR ? new int[hits.length] : null;
        }

        double resist(double damage, Element element, int tick) {
            int i = element.ordinal();
            if (tick < until[i]) return damage * .1;
            if (++hits[i] == 5) {
                hits[i] = 0;
                until[i] = tick + 300;
            }
            return damage;
        }

        Map<Element, Integer> resistance(int tick) {
            var result = new EnumMap<Element, Integer>(Element.class);
            for (Element e : Element.values()) if (tick < until[e.ordinal()]) result.put(e, 90);
            return result;
        }
    }

    boolean available(int wave) {
        return (lastWave == 0 || lastWave < wave) && orders.size() < 3 && count + orders.size() < LIMIT;
    }

    void clear() {
        active.clear();
        waiting.clear();
        pending.clear();
        orders.clear();
        seats.clear();
        count = 0;
    }

    void begin(Lane lane, int wave, Wave definition, DefenseBalance balance, int tick, RandomGenerator random) {
        seats.clear();
        ordinal = 0;
        if (orders.isEmpty()) return;
        lastWave = wave;
        double base = definition.enemy().hp() / (definition.enemy().model().equals("TIMUR") ? 2 : 1);
        int total = definition.groups().stream().mapToInt(EnemyGroup::countPerDoor).sum() * 2 * (lane.doubled ? 2 : 1);
        int[] positions = new int[ROUTES.size()];
        for (Order order : orders) {
            Stats stats = balance.mercenaries().get(order.item);
            int arrival = tick + positions[order.route]++ * ENTRANCE_INTERVAL;
            // Reserve capacity and passenger seats now, but start ability clocks on arrival.
            Creep c = create(lane, order.item, order.sender, base, base * stats.hpMultiplier, stats.speed,
                    arrival, wave, order.route, 0);
            waiting.add(c);
            if (order.item == BUS) {
                c.merc.passengers = new ArrayList<>(5);
                // Sample distinct release positions, including later groups, without duplicating enemies.
                var remaining = new ArrayList<Integer>();
                for (int i = 0; i < total; i++) if (!seats.containsKey(i)) remaining.add(i);
                for (int n = 0; n < 5 && !remaining.isEmpty(); n++)
                    seats.put(remaining.remove(random.nextInt(remaining.size())), c);
            }
        }
        orders.clear();
    }

    void release(Lane lane, int tick) {
        if (waiting.isEmpty()) return;
        for (int i = 0; i < waiting.size();) {
            if (waiting.get(i).spawnedAt <= tick) pending.add(waiting.remove(i));
            else i++;
        }
        flush(lane);
    }

    void board(Lane lane, int start) {
        for (int slot = start; slot < lane.size; slot++) {
            Creep bus = seats.remove(ordinal++);
            if (bus == null || bus.merc.used) continue;
            bus.merc.passengers.add(lane.enemies[slot]);
            lane.enemies[slot] = null;
        }
    }

    private Creep create(Lane lane, Kind kind, int sender, double base, double hp, double speed,
                         int tick, int wave, int route, double distance) {
        var type = new Enemy(kind.name(), kind.name(), Element.NONE, hp, speed, 1, 60);
        var c = new Creep(type, tick, ROUTES.get(route), lane.nextId++, wave, 0, 0, 0, null, route, false);
        c.merc = new Unit(kind, sender, base);
        c.extra = true;
        c.place(distance, tick);
        count++;
        return c;
    }

    private void spawn(Lane lane, Creep parent, Kind kind, int amount, double hp, double speed, int tick) {
        for (int i = 0; i < amount && count + orders.size() < LIMIT; i++) {
            var u = parent.merc;
            pending.add(create(lane, kind, u == null ? -1 : u.sender, u == null ? hp : u.baseHp, hp, speed, tick,
                    parent.wave, parent.routeIndex, Math.max(0, parent.distance() - i * 36)));
        }
    }

    // A passenger from a previous wave can restore an enemy type no longer in the room snapshot.
    boolean flush(Lane lane) {
        if (pending.isEmpty()) return false;
        boolean restored = false;
        lane.makeRoom(pending.size());
        for (Creep c : pending) {
            lane.enemies[lane.size++] = c;
            if (c.merc == null) restored = true;
            else if (c.merc.kind.cost > 0) active.add(c);
        }
        pending.clear();
        return restored;
    }

    private void unload(Creep bus, int tick) {
        if (bus.merc.used) return;
        bus.merc.used = true;
        for (Creep passenger : bus.merc.passengers) {
            passenger.place(bus.distance(), tick);
            pending.add(passenger);
        }
        bus.merc.passengers.clear();
        seats.values().removeIf(c -> c == bus);
    }

    private static boolean near(Creep a, Creep b, int radius) {
        double dx = a.x - b.x, dy = a.y - b.y;
        return dx * dx + dy * dy <= radius * radius;
    }

    private static boolean ally(Creep other, Creep source) {
        return other != null && other != source && other.hp > 0 && other.unit != VadimUnit.EGG && other.ghostUntil == 0;
    }

    private static List<Creep> allies(Lane lane, Creep source) {
        var list = new ArrayList<Creep>();
        for (int i = 0; i < lane.size; i++) if (ally(lane.enemies[i], source)) list.add(lane.enemies[i]);
        return list;
    }

    void act(TowerDefense game, int team, Lane lane, DefenseBalance balance) {
        int tick = game.tick;
        for (Creep c : active) {
            Unit u = c.merc;
            int age = tick - c.spawnedAt;
            if (u.kind == GOMEL && !u.used) {
                var targets = allies(lane, c);
                targets.removeIf(a -> a.is(GOMEL) || a.protectedBy != null);
                if (targets.isEmpty()) continue;
                u.used = true;
                targets.sort(Comparator.comparingDouble(a -> Math.hypot(a.x - c.x, a.y - c.y)));
                targets.stream().limit(3).forEach(a -> a.bind(c, tick));
            }
            if (age <= 0) continue;
            switch (u.kind) {
                case DRUMMER -> {
                    if (age % 300 != 0) continue;
                    for (int i = 0; i < lane.size; i++) {
                        Creep a = lane.enemies[i];
                        if ((a != c && !ally(a, c)) || !near(a, c, 600)) continue;
                        a.clearSlows();
                        a.drumUntil = tick + 180;
                    }
                }
                case MEDIC -> {
                    if (age % 300 != 0) continue;
                    Creep patient = null;
                    double lowest = 1;
                    for (int i = 0; i < lane.size; i++) {
                        Creep a = lane.enemies[i];
                        if (!ally(a, c) || a.is(MEDIC) || !near(a, c, ALLY_RADIUS)) continue;
                        double fraction = a.hp / a.maxHp();
                        if (fraction < lowest) {
                            lowest = fraction;
                            patient = a;
                        }
                    }
                    if (patient == null) continue;
                    patient.hp = Math.min(patient.maxHp(), patient.hp + patient.maxHp() * .08);
                    if (game.shots.size() < TEAMS * CELLS.size())
                        game.shots.add(new Shot(team, -1, patient.id, patient.x, patient.y, tick, 0, List.of(), null, TILE / 2));
                }
                case QUEEN -> {
                    if (age % 240 == 0) spawn(lane, c, MINI_RITA, 3, u.baseHp * .15, c.type.speed() * 2, tick);
                }
                case CHARMER -> {
                    if (age % 360 == 0) c.tauntUntil = tick + 120;
                }
                case ADMIN -> {
                    if (age % 480 != 0) continue;
                    Turret best = null, fallback = null;
                    for (Turret t : lane.towers) {
                        if (t == null || t.disabledUntil > tick || t.coolUntil > tick || t.updateAt != 0) continue;
                        if (t == u.previous) fallback = t;
                        else if (best == null || t.invested > best.invested) best = t;
                    }
                    if (best == null) best = fallback;
                    if (best != null) {
                        u.previous = best;
                        best.updateAt = tick + 120;
                        game.dirty = true;
                    }
                }
                case VAT -> {
                    if (c.reachedDoor && !u.used) {
                        u.used = true;
                        game.payTeam(u.sender, u.savings);
                        u.savings = 0;
                    }
                }
                case BUS -> {
                    if (!u.used && c.distance() >= c.route.get(c.route.size() - 2).distance()) unload(c, tick);
                }
                case INFECTOR -> {
                    if (age % 180 != 0) continue;
                    var targets = allies(lane, c);
                    targets.removeIf(a -> !a.ordinary() || a.echo || a.infected);
                    targets.sort(Comparator.comparingDouble(a -> Math.hypot(a.x - c.x, a.y - c.y)));
                    targets.stream().limit(2).forEach(a -> a.infected = true);
                }
                case ZHUKOV -> {
                    if (age % 600 != 0) continue;
                    Kind kind = CHEAP[game.random.nextInt(CHEAP.length)];
                    var stats = balance.mercenaries().get(kind);
                    spawn(lane, c, kind, 1, u.baseHp * stats.hpMultiplier, stats.speed, tick);
                }
                default -> {}
            }
        }
    }

    void shield(Lane lane, Creep c) {
        while (c.merc.threshold > 0 && c.hp <= c.maxHp() * c.merc.threshold / 4) {
            c.merc.threshold--;
            for (int i = 0; i < lane.size; i++) {
                Creep a = lane.enemies[i];
                if (ally(a, c) && near(a, c, ALLY_RADIUS)) a.barrier += a.maxHp() * .3;
            }
        }
    }

    int taunt(Lane lane, Cell cell, int tick) {
        for (Creep c : active) if (tick < c.tauntUntil && Math.hypot(c.x - cell.x(), c.y - cell.y()) <= 500)
            for (int i = 0; i < lane.size; i++) if (lane.enemies[i] == c) return i;
        return -1;
    }

    Creep guard(Creep target, int tick) {
        for (Creep c : active)
            if (c.is(BODYGUARD) && c != target && !c.invulnerable(tick) && near(c, target, 500)) return c;
        return null;
    }

    double tax(Creep victim, double gold) {
        for (Creep c : active) if (c.is(VAT) && !c.merc.used && near(c, victim, 700)) {
            c.merc.savings += gold * .25;
            return gold * .5;
        }
        return gold;
    }

    void fallen(TowerDefense game, int team, Lane lane, Creep c) {
        if (c.merc != null) {
            count--;
            active.remove(c);
            switch (c.merc.kind) {
                case QUEEN -> spawn(lane, c, MINI_RITA, 8, c.merc.baseHp * .15, c.type.speed() * 2, game.tick);
                case VAT -> game.payTeam(team, c.merc.savings);
                case BUS -> unload(c, game.tick);
                case GOMEL -> {
                    for (Creep a : lane.enemies) if (a != null && a.protectedBy == c) a.protectedBy = null;
                }
                default -> {}
            }
        }
        if (c.is(INFECTOR) || c.infected)
            spawn(lane, c, PARASITE, 1, c.maxHp() * .35, c.type.speed() * 1.5, game.tick);
    }
}
