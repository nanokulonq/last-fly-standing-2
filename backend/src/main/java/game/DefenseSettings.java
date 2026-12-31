package game;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Objects;

/** One atomic editor save. Only the balance and active enemies appear in room snapshots. */
record DefenseSettings(DefenseBalance balance, List<DefenseWaves.Definition> waves) {
    static final JsonMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                    DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    DefenseSettings {
        Objects.requireNonNull(balance);
        waves = List.copyOf(waves);
        if (waves.isEmpty() || waves.size() > DefenseWaves.MAX_WAVES)
            throw new IllegalArgumentException("Invalid wave count.");
        for (int i = 0; i < waves.size() && i + 1 < DefenseMutation.FIRST_WAVE; i++)
            if (waves.get(i).mutation()) throw new IllegalArgumentException("Mutation on an early wave.");
    }

    // Older files and databases may have enabled mutations before the first eligible row.
    static DefenseSettings fromStored(DefenseBalance balance, DefenseWaves.Definition[] waves) {
        for (int i = 0; i < waves.length && i + 1 < DefenseMutation.FIRST_WAVE; i++) {
            var wave = waves[i];
            if (wave.mutation())
                waves[i] = new DefenseWaves.Definition(wave.first(), wave.boss(), wave.additionalEnemies());
        }
        return new DefenseSettings(balance, List.of(waves));
    }

    DefenseContent content() {
        return new DefenseContent(DefenseContent.TOWERS,
                (number, stats) -> waves.get((number - 1) % waves.size()).wave(number, stats),
                balance).withBalance(balance);
    }
}
