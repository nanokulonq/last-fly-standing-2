package game;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static game.DefenseContent.*;
import static game.DefenseMutation.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseEliteTest {
    private static EnemyGroup group(String model, int pairs) {
        return new EnemyGroup(new Enemy(model, model, Element.FIRE, 125, 60, 1, 60), pairs, 1, 1.25);
    }

    private static TowerDefense start(int number, Wave wave, DefenseMutation mutation) {
        var game = new TowerDefense(new DefenseContent(TOWERS, n -> wave));
        game.random = new Random(7);
        game.join(1, "Host");
        game.join(2, "Partner");
        game.join(3, "Solo");
        game.reset(1, true);
        game.wave = number - 1;
        game.mutation = mutation;
        game.spawnAt = 1;
        return game;
    }

    @ParameterizedTest
    @CsvSource({
            "1,20,0", "25,20,0", "26,20,1", "35,20,1", "36,20,2", "45,20,2",
            "46,20,3", "55,20,3", "56,20,4", "65,20,4", "66,20,5", "150,20,5",
            "26,30,2", "26,1,1", "66,21,6"
    })
    void roundsUpPerDoorAndSharesReleaseOrderAcrossTeams(int wave, int pairs, int expected) {
        var game = start(wave, new Wave(List.of(group("ANDREY", pairs)), false, false), null);
        for (int i = 0; i < pairs; i++) game.step();
        int[] counts = new int[2];
        for (int i = 0; i < 2 * pairs; i++) {
            var c = game.lanes[0].enemies[i];
            assertEquals(c.elite(), game.lanes[1].enemies[i].elite());
            if (c.elite()) counts[c.routeIndex]++;
        }
        assertArrayEquals(new int[]{expected, expected}, counts);
    }

    @Test void mixedWaveCountsOrdinaryReleasesOnceAndSkipsTheEntireBossWave() {
        var groups = List.of(group("ANDREY", 9), group("BRUNO", 20), group("YARIK", 21));
        for (boolean boss : new boolean[]{false, true}) {
            var game = start(26, new Wave(groups, boss, true), ESCORT);
            game.lanes[1].doubleNext = true;
            for (int i = 0; i < 50 + 2 * GROUP_GAP_TICKS; i++) game.step();
            int[] counts = new int[2];
            for (var c : game.frame(false).enemies()) {
                if (!c.elite()) continue;
                assertFalse(c.general());
                assertNotEquals(1, c.group());
                counts[c.team()]++;
            }
            assertArrayEquals(boss ? new int[]{0, 0} : new int[]{4, 6}, counts);
            for (var c : game.lanes[1].enemies) if (c != null && c.extra) assertEquals(0, c.bounty);
        }
    }

    @Test void statsPersistThroughPreparationAndGoldRushMultipliesBeforeTeamSplit() {
        var game = start(26, new Wave(List.of(group("ANDREY", 1)), false, true), GOLD_RUSH);
        game.step();
        var lane = game.lanes[0];
        var c = lane.enemies[0];
        assertEquals(250, c.hp);
        assertEquals(250, c.maxHp());
        game.step();
        assertEquals(1.1, c.distance(), 1e-8);
        for (int i = 0; i < AFTER_LAST_SPAWN_TICKS; i++) game.step();
        assertTrue(game.spawnAt > game.tick);
        var snapshot = game.snapshot("ROOM");
        assertEquals(125, snapshot.enemyTypes().get("26").hp());
        assertTrue(snapshot.frame().enemies().getFirst().elite());
        assertEquals(250, snapshot.frame().enemies().getFirst().maxHp());
        double expected = DefenseBalance.DEFAULT.enemyGold() * Math.pow(1.1, 25) * 1.25 * 1.5;
        double before = game.members.get(2).goldEarned;
        assertEquals(expected, game.hit(0, lane, 0, c.hp, Element.PHYSICAL, 1), 1e-8);
        assertEquals(expected, game.members.get(2).goldEarned - before, 1e-8);
    }

    @Test void shortensPersonalControlButKeepsStrengthAndRepeatBans() {
        var game = start(26, new Wave(List.of(group("ANDREY", 1)), false, true), WEALTH_TAX);
        game.step();
        var c = game.lanes[0].enemies[0];
        assertEquals(250, c.maxHp());
        c.slow(10, 180, 40);
        assertEquals(40, c.slowPercent(136));
        assertEquals(0, c.slowPercent(137));
        c.stun(10);
        assertEquals(31, c.stunUntil);
        assertFalse(c.stun(150, 45));
        assertTrue(c.stun(151, 45));
        assertEquals(183, c.stunUntil);
        c.freeze(10, 180);
        assertEquals(136, c.frozenUntil);
        assertFalse(c.freezable(315));
        assertTrue(c.freezable(316));
        var other = game.lanes[0].enemies[1];
        other.scare(game.tick, 60);
        for (int i = 0; i < 41; i++) game.step();
        assertTrue(game.frame(false).enemies().get(1).scared());
        game.step();
        assertFalse(game.frame(false).enemies().get(1).scared());
    }

    @Test void childrenKeepParentFractionsWithoutAnotherPromotionOrBounty() {
        var game = start(26, new Wave(List.of(group("ARTHUR", 1)), false, false), null);
        game.step();
        var lane = game.lanes[0];
        game.hit(0, lane, 0, 250, Element.PHYSICAL, 1);
        game.step();
        var children = game.frame(false).enemies().stream().filter(TowerDefense.Target::small).toList();
        assertEquals(3, children.size());
        for (var child : children) {
            assertFalse(child.elite());
            assertEquals(125, child.maxHp());
            assertEquals(125, child.hp());
        }
    }
}
