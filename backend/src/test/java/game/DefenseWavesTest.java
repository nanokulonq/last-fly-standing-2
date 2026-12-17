package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static game.DefenseContent.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseWavesTest {
    private static final String FIRST = """
            {"countPerDoor":7,"enemyType":"timur","element":"frost","speed":91.5,"spawnIntervalSeconds":0.25}
            """.strip();
    private static final String SECOND = """
            {"countPerDoor":1,"enemyType":"kirill","element":"electric","speed":30,"spawnIntervalSeconds":1}
            """.strip();

    @TempDir Path directory;

    private DefenseContent load(String json) throws IOException {
        return DefenseWaves.load(Files.writeString(directory.resolve("waves.json"), json));
    }

    private static void advance(TowerDefense game, int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    @Test void neutralWavesUsePlainNamesAndDoNotAddTowerMatchups() throws IOException {
        var content = load("[" + SECOND.replace("electric", "none") + "]");
        var enemy = content.wave().apply(1).enemy();
        assertEquals(Element.NONE, enemy.element());
        assertEquals("Kirill", enemy.label());
        assertFalse(content.rules().strongAgainst().containsKey(Element.NONE));
        assertFalse(content.rules().strongAgainst().containsValue(Element.NONE));
    }

    @Test void enemyTitlesFollowTheElementAcrossModels() {
        assertEquals("Mentor", EnemyType.MENTOR.enemy(Element.NONE, 1, 100).label());
        assertEquals("AI Kirill", EnemyType.KIRILL.enemy(Element.ELECTRIC, 1, 100).label());
        assertEquals("Hot Timur", EnemyType.TIMUR.enemy(Element.FIRE, 1, 100).label());
        assertEquals("Hot Alexander", EnemyType.ALEXANDER.enemy(Element.FIRE, 1, 100).label());
        assertEquals("Mentor the Diver", EnemyType.MENTOR.enemy(Element.WATER, 1, 100).label());
    }

    @Test void rotationIsFrozenForNewRoomsAndRestartsUntilReloaded() throws IOException {
        DefenseContent initial = load("[" + FIRST + "," + SECOND + "]");
        DefenseContent updated = load("[" + SECOND + "]");
        assertEquals("KIRILL", updated.wave().apply(1).enemy().model());
        var game = new TowerDefense(initial);
        game.join(1, "Host");
        game.reset(1, true);
        var preview = game.snapshot("ABCDEF").enemy();
        assertEquals("TIMUR", preview.model());
        assertEquals("Frostbitten Timur", preview.label());
        assertEquals(Element.FROST, preview.element());
        assertEquals(91.5, preview.speed());
        advance(game, BREAK_TICKS + 14);
        assertEquals(2, game.frame(true).enemies().size());
        game.step();
        var targets = game.frame(true).enemies();
        assertEquals(4, targets.size());
        assertEquals(91.5 * .25, targets.getFirst().y() - targets.get(2).y(), .00001);
        game.surrender(1);
        game.reset(1, true);
        assertEquals(preview, game.snapshot("ABCDEF").enemy());
    }

    @Test void changingSizesAndRepeatedModelsUseMatchWaveForHpAndBothRewards() throws IOException {
        var content = load("[" + FIRST + "," + SECOND + "]");
        var tower = new Tower("TEST", "Test", Element.FIRE, 100, 10000, 1000, 1);
        var game = new TowerDefense(new DefenseContent(List.of(tower), content.wave()));
        game.join(1, "Host");
        game.join(2, "Guest");
        game.reset(1, true);
        game.build(1, game.epoch, 0, 0, tower.id());
        game.build(2, game.epoch, 0, 1, tower.id());
        advance(game, BREAK_TICKS + 1);
        assertEquals(158, game.members.get(1).gold);
        assertEquals(14, game.snapshot("ABCDEF").waveSize());
        assertEquals(0, game.spawnAt);
        advance(game, 6 * 15);
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        for (var member : game.members.values()) assertEquals(270, member.gold);
        assertEquals("KIRILL", game.snapshot("ABCDEF").enemy().model());
        advance(game, BREAK_TICKS + 1);
        assertEquals(2, game.snapshot("ABCDEF").waveSize());
        for (var member : game.members.values()) assertEquals(407, member.gold); // 270 × 1.02 + 132
        var third = game.snapshot("ABCDEF").enemy();
        assertEquals("TIMUR", third.model());
        assertEquals(75 * Math.pow(1.214, 2), third.hp());
        advance(game, BREAK_TICKS + 6 * 15 + 1);
        for (var member : game.members.values()) assertEquals(552, member.gold);
        assertEquals(4, game.wave + 1);
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void savedMultiplierCompoundsAcrossRotationWithoutRoundingOrChangingOtherMatches() throws IOException {
        var content = load("[" + FIRST + "," + SECOND + "]");
        var scaled = content.withBalance(DefenseBalance.defaults(1.275)).wave();
        assertEquals(75, scaled.apply(1).enemy().hp());
        assertEquals(95.625, scaled.apply(2).enemy().hp(), 1e-10);
        assertEquals(75 * Math.pow(1.275, 2), scaled.apply(3).enemy().hp());
        assertEquals(75, content.withBalance(DefenseBalance.defaults(1)).wave().apply(8).enemy().hp());
        assertEquals(75 * 1.214, content.wave().apply(2).enemy().hp());
    }

    @Test void onlyLastHitPaysAndAnAbsentBuilderDoesNotTransferBounties() throws IOException {
        var content = load("[" + SECOND + "]");
        var tower = new Tower("TEST", "Test", Element.ELECTRIC, 100, 10000, 40, 1);
        var game = new TowerDefense(new DefenseContent(List.of(tower), content.wave()));
        game.join(1, "Host");
        game.join(2, "Guest");
        game.reset(1, true);
        game.build(1, game.epoch, 0, 0, tower.id());
        game.build(2, game.epoch, 0, 1, tower.id());
        advance(game, BREAK_TICKS + 1);
        assertEquals(150, game.members.get(1).gold);
        assertEquals(210, game.members.get(2).gold);
        assertTrue(game.snapshot("ABCDEF").frame().shots().isEmpty());
        assertEquals(0, game.frame(false).shots().getFirst().bounty());
        assertEquals(60, game.frame(false).shots().getLast().bounty());
        assertEquals(1, game.snapshot("ABCDEF").areas().getFirst().kills());
        game.leave(2);
        game.step();
        assertTrue(game.frame(true).enemies().isEmpty());
        assertEquals(270, game.members.get(1).gold);
        assertEquals(0, game.frame(false).shots().getLast().bounty());
        assertEquals(2, game.snapshot("ABCDEF").areas().getFirst().kills());
        assertEquals(120, game.snapshot("ABCDEF").areas().getFirst().waveGold());
    }

    @Test void invalidConfigurationFailsWithoutFallingBackToBundledWaves() {
        for (String invalid : List.of("[]", "null", "[null]", "[{}]", "[] []", "[", "[" + FIRST + "] []",
                FIRST.replace("7,", "0,"), FIRST.replace("7,", "1.5,"), FIRST.replace("7,", "99999999,"),
                FIRST.replace("timur", "missing"), FIRST.replace("frost", "ice"), FIRST.replace("91.5", "0"),
                FIRST.replace("0.25", "0.001"), FIRST.replace("91.5", "\"91.5\""),
                FIRST.replace("}", ",\"hp\":10}"), FIRST.replace("}", ",\"gold\":100}"),
                FIRST.replace("}", ",\"speed\":100}"))) {
            String json = invalid.startsWith("{") ? "[" + FIRST + "," + invalid + "]" : invalid;
            var failure = assertThrows(IllegalStateException.class, () -> load(json), json);
            assertTrue(failure.getMessage().contains("waves.json"));
        }
    }
}
