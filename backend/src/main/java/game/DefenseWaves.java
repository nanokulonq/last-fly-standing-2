package game;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static game.DefenseContent.*;

/** Read once before the game loop starts. Rooms share the immutable rotation. */
final class DefenseWaves {
    private static final String FILE = "content/td/waves.json";
    // Bound per-area enemy slots, targeting work and frame size independently of rotation length.
    static final int MAX_PER_DOOR = 256;

    record Definition(int countPerDoor, EnemyType enemyType, Element element, double speed, double spawnIntervalSeconds) {
        Definition {
            if (countPerDoor < 1 || countPerDoor > MAX_PER_DOOR)
                throw new IllegalArgumentException("countPerDoor must be between 1 and " + MAX_PER_DOOR);
            if (enemyType == null || element == null)
                throw new IllegalArgumentException("enemyType and element are required");
            if (!Double.isFinite(speed) || speed <= 0)
                throw new IllegalArgumentException("speed must be finite and positive");
            if (!(spawnIntervalSeconds >= Engine.DT && spawnIntervalSeconds / Engine.DT <= Integer.MAX_VALUE / countPerDoor))
                throw new IllegalArgumentException("spawnIntervalSeconds must allow at least one tick and fit the wave clock");
        }

        Wave wave(int number, DefenseBalance balance) {
            return new Wave(enemyType.enemy(element, number, speed, balance), countPerDoor,
                    (int) Math.round(spawnIntervalSeconds / Engine.DT));
        }
    }

    static DefenseContent load() {
        return load(Path.of(FILE));
    }

    static DefenseContent load(Path file) {
        boolean bundled = Files.notExists(file);
        try (InputStream input = bundled ? DefenseWaves.class.getResourceAsStream("/" + FILE) : Files.newInputStream(file)) {
            if (input == null) throw new IOException("Missing bundled " + FILE);
            var mapper = JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
                    .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                    .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                            DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                            DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                            DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
                    .build();
            Definition[] values = mapper.readValue(input, Definition[].class);
            if (values == null || values.length == 0) throw new IOException("Expected a non-empty array of waves");
            for (int i = 0; i < values.length; i++)
                if (values[i] == null) throw new IOException("Missing wave " + (i + 1));
            List<Definition> waves = List.of(values);
            return new DefenseContent(TOWERS, (number, balance) -> waves.get((number - 1) % waves.size()).wave(number, balance),
                    DefenseBalance.DEFAULT);
        } catch (IOException ex) {
            throw new IllegalStateException("Invalid TD waves in " + (bundled ? "bundled " + FILE : file) + ": " + ex.getMessage(), ex);
        }
    }
}
