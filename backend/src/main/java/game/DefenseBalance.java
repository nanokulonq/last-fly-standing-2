package game;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.List;

import static game.DefenseContent.*;

/** Installation-wide saved values. A match keeps one immutable snapshot. */
record DefenseBalance(int enemyHp, double enemyHpMultiplier, int burnSeconds, double attacksPerSecond, List<Level> fire,
                      List<SkillLevel> water, List<SkillLevel> electric, List<SkillLevel> frost,
                      int floodPercent, int bouncePercent) {
    static final JsonMapper JSON = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    static final DefenseBalance DEFAULT = defaults(1.214);

    static DefenseBalance defaults(double enemyHpMultiplier) {
        return new DefenseBalance(75, enemyHpMultiplier, 3, 3.2, List.of(
                new Level(10, 3, 360, 180, 175),
                new Level(70, 21, 360, 180, 700),
                new Level(490, 150, 360, 180, 2500),
                new Level(4900, 1500, 360, 180, 8000)),
                levels(180, 35, 245, 1720, 17200),
                levels(5000, 50, 350, 2450, 24500),
                levels(360, 20, 210, 1470, 14700), 50, 50);
    }

    private static List<SkillLevel> levels(int radius, int first, int second, int third, int fourth) {
        return List.of(new SkillLevel(first, 360, radius, 175), new SkillLevel(second, 360, radius, 700),
                new SkillLevel(third, 360, radius, 2500), new SkillLevel(fourth, 360, radius, 8000));
    }

    DefenseBalance {
        if (enemyHp < 1 || enemyHp > 1_000_000 || burnSeconds < 1 || burnSeconds > 60 || fire.size() != 4
                || !(enemyHpMultiplier >= 1 && enemyHpMultiplier <= 10)
                || Math.round(enemyHpMultiplier * 1000) / 1000.0 != enemyHpMultiplier
                || water.size() != 4 || electric.size() != 4 || frost.size() != 4
                || floodPercent < 0 || floodPercent > 100 || bouncePercent < 0 || bouncePercent > 100
                || !(attacksPerSecond >= .1 && attacksPerSecond <= 5)
                || Math.round(attacksPerSecond * 10) / 10.0 != attacksPerSecond)
            throw new IllegalArgumentException("Invalid defense settings.");
        fire = List.copyOf(fire);
        water = List.copyOf(water);
        electric = List.copyOf(electric);
        frost = List.copyOf(frost);
    }

    Tower tower(Element element, int index) {
        return switch (element) {
            case FIRE -> {
                Level level = fire.get(index);
                yield new Tower("FIRE_BASIC", "Fire fly", element, level.cost, level.range, level.damage, 60 / attacksPerSecond);
            }
            case WATER -> water.get(index).tower(element, "Water fly", 60);
            case ELECTRIC -> electric.get(index).tower(element, "Electric fly", 120);
            case FROST -> frost.get(index).tower(element, "Cryofly", 60);
            case NONE -> throw new IllegalArgumentException("Unknown tower.");
        };
    }

    record SkillLevel(int damage, int range, int effectRadius, int cost) {
        SkillLevel {
            validate(damage, range, effectRadius, cost);
        }

        Tower tower(Element element, String label, int ticks) {
            return new Tower(element.name() + "_BASIC", label, element, cost, range, damage, ticks);
        }
    }

    private static void validate(int damage, int range, int radius, int cost) {
        if (damage < 1 || damage > 1_000_000 || range < 1 || range > 5000 || radius < 0 || radius > 5000
                || cost < 0 || cost > 1_000_000)
            throw new IllegalArgumentException("Invalid defense settings.");
    }

    record Level(int damage, int burnDamage, int range, int burnRadius, int cost) {
        Level {
            validate(damage, range, burnRadius, cost);
            if (burnDamage < 0 || burnDamage > 1_000_000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }
}
