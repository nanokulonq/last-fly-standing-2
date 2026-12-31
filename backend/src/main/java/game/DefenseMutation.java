package game;

import java.util.List;
import java.util.random.RandomGenerator;

import static game.DefenseContent.*;
import static game.TowerDefense.*;

/** One room-wide draw per wave. Only Apocalypse draws again for individual releases. */
enum DefenseMutation {
    ADRENALINE, PACK, LONER, SECOND_WIND, THICK_HIDE, BERSERK, HASTE, REBOUND, HEAVYWEIGHT,
    KINSHIP, MATRYOSHKA, PHASE, EMP, LINK, ADAPTATION,
    ONE_FOR_ALL, INVERSION, ESCORT, WEALTH_TAX, APOCALYPSE,
    GOLD_RUSH, FISHING, SALE, BLACK_FRIDAY, EMPLOYER;

    private static final DefenseMutation[] COMMON = {
            ADRENALINE, PACK, LONER, SECOND_WIND, THICK_HIDE, BERSERK, HASTE, REBOUND, HEAVYWEIGHT };
    private static final DefenseMutation[] RARE = { KINSHIP, PHASE, EMP, LINK, ADAPTATION, MATRYOSHKA };
    private static final DefenseMutation[] LEGENDARY = { ONE_FOR_ALL, INVERSION, ESCORT, WEALTH_TAX, APOCALYPSE };
    private static final DefenseMutation[] POSITIVE = { GOLD_RUSH, FISHING, SALE, BLACK_FRIDAY, EMPLOYER };

    record Odds(int fromWave, int common, int rare, int legendary, int positive) {
        Odds {
            if (common + rare + legendary + positive != 100)
                throw new IllegalArgumentException("Mutation chances must total 100%");
        }
    }
    static final List<Odds> ODDS = List.of(
            new Odds(16, 65, 20,  0, 15),
            new Odds(26, 50, 35,  5, 10),
            new Odds(36, 40, 40, 15,  5),
            new Odds(46, 30, 45, 20,  5),
            new Odds(61, 20, 45, 30,  5));
    static final int FIRST_WAVE = ODDS.getFirst().fromWave();

    static DefenseMutation roll(int number, Wave wave, RandomGenerator random) {
        if (number < FIRST_WAVE || !wave.mutation()) return null;
        int index = ODDS.size() - 1;
        while (number < ODDS.get(index).fromWave()) index--;
        Odds odds = ODDS.get(index);
        int n = random.nextInt(100);
        if (n < odds.common()) return common(random);
        if (n < odds.common() + odds.rare()) {
            boolean arthur = wave.groups().stream().anyMatch(g -> g.enemy().offspring() > 0);
            return RARE[random.nextInt(RARE.length - (arthur ? 1 : 0))];
        }
        if (n < 100 - odds.positive()) return LEGENDARY[random.nextInt(LEGENDARY.length)];
        return POSITIVE[random.nextInt(POSITIVE.length - (wave.boss() ? 1 : 0))];
    }

    private static DefenseMutation common(RandomGenerator random) {
        return COMMON[random.nextInt(COMMON.length)];
    }

    static int kills(Wave wave, DefenseMutation mutation, boolean doubled) {
        int base = wave.killCount() * (doubled ? 2 : 1);
        return mutation == MATRYOSHKA ? base * 3 : mutation == ESCORT ? base + DefenseMap.ROUTES.size() : base;
    }

    boolean areaEffect() {
        return this == INVERSION || this == FISHING || this == SALE || this == BLACK_FRIDAY;
    }

    static void assign(Creep c, DefenseMutation effect, RandomGenerator random, double gold) {
        c.waveMutation = effect;
        c.mutation = effect == APOCALYPSE ? common(random) : effect;
        if (c.mutation == ADAPTATION) c.adaptation = new Adaptation();
        c.hp = c.maxHp();
        if (effect == WEALTH_TAX) {
            int step = c.wave < 20 ? 1000 : c.wave < 40 ? 5000 : c.wave <= 60 ? 10000 : 25000;
            c.barrier = c.hp * Math.min(20, Math.floor(gold / step)) / 20;
        }
    }

    static boolean phased(Creep c, int tick) {
        if (c.mutation != PHASE || c.reachedDoor) return false;
        int age = tick - c.spawnedAt;
        return age >= 360 && age % 360 < 90;
    }

    private static int neighbors(Creep c, Lane lane, int cap) {
        int count = 0;
        for (int i = 0; i < lane.size; i++) {
            Creep other = lane.enemies[i];
            if (other == null || other == c || other.hp <= 0 || other.ghostUntil != 0 || other.unit == VadimUnit.EGG) continue;
            double dx = c.x - other.x, dy = c.y - other.y;
            if (dx * dx + dy * dy <= 300 * 300 && ++count == cap) break;
        }
        return count;
    }

    static double speed(Creep c, Lane lane, int tick) {
        return switch (c.mutation) {
            case ADRENALINE -> 1 + .7 * (1 - c.hp / c.maxHp());
            case LONER -> neighbors(c, lane, 1) == 0 ? 1.5 : 1;
            case HASTE -> tick - c.spawnedAt <= 300 ? 2 : 1;
            case REBOUND -> c.stunUntil != 0 && tick > c.stunUntil && tick <= c.stunUntil + 120 ? 2 : 1;
            case HEAVYWEIGHT -> .5;
            case KINSHIP -> 1 + .05 * c.kin;
            default -> 1;
        };
    }

    static double mitigate(Creep c, Lane lane, double damage, Element element, int tick) {
        return switch (c.mutation) {
            case PACK -> damage * (1 - .05 * neighbors(c, lane, 7));
            case LONER -> neighbors(c, lane, 1) == 0 ? damage * .75 : damage;
            case THICK_HIDE -> c.hits++ < 3 ? damage * .2 : damage;
            case ADAPTATION -> c.adaptation.adapt(element, damage, tick, 3, 15, 60, 10);
            case ESCORT -> protectedByGeneral(c, lane) ? damage * .5 : damage;
            case WEALTH_TAX -> {
                double absorbed = Math.min(damage, c.barrier);
                c.barrier -= absorbed;
                yield damage - absorbed;
            }
            default -> damage;
        };
    }

    private static boolean protectedByGeneral(Creep c, Lane lane) {
        if (c.general) return false;
        for (int i = 0; i < lane.size; i++) {
            Creep other = lane.enemies[i];
            if (other != null && other.general && other.wave == c.wave && other.routeIndex == c.routeIndex) return true;
        }
        return false;
    }

    static void strengthen(Lane lane, Creep fallen) {
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || c.mutation != KINSHIP || c.kin == 10 || c.hp <= 0) continue;
            double dx = c.x - fallen.x, dy = c.y - fallen.y;
            if (dx * dx + dy * dy <= 400 * 400) {
                double previous = c.maxHp();
                c.kin++;
                c.hp += c.maxHp() - previous;
            }
        }
    }

    static void charge(Turret tower, int tick) {
        if (tick < tower.empReadyAt) return;
        if (++tower.charges == 5) {
            tower.charges = 0;
            tower.disable(tick, 180);
            tower.empReadyAt = tower.disabledUntil + 300;
        }
    }

    static void pair(Creep left, Creep right) {
        left.partner = right;
        right.partner = left;
    }

    static void unlink(Creep c) {
        c.partner.partner = null;
        c.partner = null;
    }
}
