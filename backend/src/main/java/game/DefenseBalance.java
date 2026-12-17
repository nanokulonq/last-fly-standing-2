package game;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.List;

import static game.DefenseContent.*;

/** Installation-wide saved values. A match keeps one immutable snapshot. */
record DefenseBalance(int enemyHp, int burnSeconds, double attacksPerSecond, List<Level> fire) {
    static final JsonMapper JSON = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    static final DefenseBalance DEFAULT = new DefenseBalance(75, 3, 3.2, List.of(
            new Level(10, 3, 360, 180, 175),
            new Level(70, 21, 360, 180, 700),
            new Level(490, 150, 360, 180, 2500),
            new Level(4900, 1500, 360, 180, 8000)));

    DefenseBalance {
        if (enemyHp < 1 || enemyHp > 1_000_000 || burnSeconds < 1 || burnSeconds > 60 || fire.size() != 4
                || !(attacksPerSecond >= .1 && attacksPerSecond <= 5)
                || Math.round(attacksPerSecond * 10) / 10.0 != attacksPerSecond)
            throw new IllegalArgumentException("Invalid defense settings.");
        fire = List.copyOf(fire);
    }

    Tower fireTower(int index) {
        Level level = fire.get(index);
        return new Tower("FIRE_BASIC", "Fire fly", Element.FIRE, level.cost, level.range, level.damage,
                60 / attacksPerSecond);
    }

    record Level(int damage, int burnDamage, int range, int burnRadius, int cost) {
        Level {
            if (damage < 1 || damage > 1_000_000 || burnDamage < 0 || burnDamage > 1_000_000
                    || range < 1 || range > 5000 || burnRadius < 0 || burnRadius > 5000
                    || cost < 0 || cost > 1_000_000)
                throw new IllegalArgumentException("Invalid defense settings.");
        }
    }
}
