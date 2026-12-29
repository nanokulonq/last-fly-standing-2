package game;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static game.DefenseContent.*;

/** Wave definitions shared by the initial file import and the database editor. */
final class DefenseWaves {
    private static final String FILE = "content/td/waves.json";
    // Keep a complete editor save within the admin message budget.
    static final int MAX_WAVES = 128;
    // Bound per-area enemy slots, targeting work and frame size independently of rotation length.
    static final int MAX_PER_DOOR = 256;

    // Keep the first group flat so existing SQLite rows and files need no migration.
    @JsonDeserialize(builder = Definition.Builder.class)
    record Definition(@JsonUnwrapped Group first, boolean boss, @JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean mutation,
                      @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Group> additionalEnemies) {
        static final class Builder extends Fields {
            public boolean boss, mutation;
            public List<Group> additionalEnemies = List.of();

            public Definition build() {
                return new Definition(group(), boss, mutation, additionalEnemies);
            }
        }

        Definition(Group first, boolean boss, List<Group> additionalEnemies) {
            this(first, boss, false, additionalEnemies);
        }

        Definition {
            additionalEnemies = List.copyOf(additionalEnemies);
            long count = first.countPerDoor();
            long ticks = first.releaseTicks();
            for (Group group : additionalEnemies) {
                count += group.countPerDoor();
                ticks += GROUP_GAP_TICKS + group.releaseTicks();
            }
            if (count > MAX_PER_DOOR || ticks > Integer.MAX_VALUE)
                throw new IllegalArgumentException("Invalid total wave size or duration");
        }

        Wave wave(int number, DefenseBalance balance) {
            var groups = new ArrayList<EnemyGroup>();
            groups.add(first.resolve(number, balance));
            for (Group group : additionalEnemies) groups.add(group.resolve(number, balance));
            return new Wave(groups, boss, mutation);
        }
    }

    // Old files and SQLite rotations can omit either multiplier. Explicit nulls remain invalid.
    static class Fields {
        public int countPerDoor;
        public EnemyType enemyType;
        public Element element;
        public double speed, spawnIntervalSeconds, hpMultiplier = 1, goldMultiplier = 1;

        Group group() {
            return new Group(countPerDoor, enemyType, element, speed, spawnIntervalSeconds, hpMultiplier, goldMultiplier);
        }
    }

    @JsonDeserialize(builder = Group.Builder.class)
    record Group(int countPerDoor, EnemyType enemyType, Element element, double speed, double spawnIntervalSeconds,
                 double hpMultiplier, double goldMultiplier) {
        static final class Builder extends Fields {
            public Group build() { return group(); }
        }

        Group {
            if (countPerDoor < 1 || countPerDoor > MAX_PER_DOOR)
                throw new IllegalArgumentException("countPerDoor must be between 1 and " + MAX_PER_DOOR);
            if (enemyType == null || element == null || element == Element.PHYSICAL || element == Element.NEUTRAL)
                throw new IllegalArgumentException("enemyType and element are required");
            if (!Double.isFinite(speed) || speed <= 0)
                throw new IllegalArgumentException("speed must be finite and positive");
            if (!(hpMultiplier > 0 && hpMultiplier <= 10000 && goldMultiplier >= 0 && goldMultiplier <= 10000))
                throw new IllegalArgumentException("Invalid wave HP or gold multiplier");
            if (!(spawnIntervalSeconds >= Engine.DT && spawnIntervalSeconds / Engine.DT <= Integer.MAX_VALUE / countPerDoor))
                throw new IllegalArgumentException("spawnIntervalSeconds must allow at least one tick and fit the wave clock");
        }

        long releaseTicks() { return (countPerDoor - 1L) * Math.round(spawnIntervalSeconds / Engine.DT); }

        EnemyGroup resolve(int number, DefenseBalance balance) {
            return new EnemyGroup(enemyType.enemy(element, number, speed, balance, hpMultiplier), countPerDoor,
                    (int) Math.round(spawnIntervalSeconds / Engine.DT), goldMultiplier);
        }
    }

    static DefenseSettings load(DefenseBalance balance) {
        return load(Path.of(FILE), balance);
    }

    static DefenseSettings load(Path file, DefenseBalance balance) {
        boolean bundled = Files.notExists(file);
        try (InputStream input = bundled ? DefenseWaves.class.getResourceAsStream("/" + FILE) : Files.newInputStream(file)) {
            if (input == null) throw new IOException("Missing bundled " + FILE);
            Definition[] values = DefenseSettings.JSON.readValue(input, Definition[].class);
            if (values == null || values.length == 0) throw new IOException("Expected a non-empty array of waves");
            for (int i = 0; i < values.length; i++)
                if (values[i] == null) throw new IOException("Missing wave " + (i + 1));
            return new DefenseSettings(balance, List.of(values));
        } catch (IOException | IllegalArgumentException ex) {
            throw new IllegalStateException("Invalid TD waves in " + (bundled ? "bundled " + FILE : file) + ": " + ex.getMessage(), ex);
        }
    }
}
