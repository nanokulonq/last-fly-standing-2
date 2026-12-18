package game;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseElementsTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("TIMUR", "Timur", Element.NONE, 500, 60, 1, 60), 4, 1)));

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Creep[] start(Element element) {
        game.join(1, "Host");
        game.reset(1, true);
        steps(OPENING_TICKS + 4);
        game.build(1, 1, 0, CELL, element.name() + "_BASIC");
        return game.lanes[0].enemies;
    }

    @ParameterizedTest
    @CsvSource({
            "WATER, 5, 1.5, 17.5, 10",
            "FROST, 20, 6, 17.5, 10",
            "FIRE, 10, 3, 35, 5",
            "ELECTRIC, 10, 3, 8.75, 20",
            "NONE, 10, 3, 17.5, 10"
    })
    void secondaryDamageUsesTheVictimsElementOnce(Element victim, double hit, double burn, double flood, double bounce) {
        var enemy = new Enemy("TIMUR", "Timur", victim, 500, 60, 1, 60);
        for (var element : List.of(Element.FIRE, Element.WATER, Element.FROST)) {
            var room = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(enemy, 2, 1)));
            room.join(1, "Host");
            room.reset(1, true);
            for (int i = 0; i < OPENING_TICKS + 2; i++) room.step();
            room.build(1, 1, 0, CELL, element.name() + "_BASIC");
            room.step();
            var enemies = room.lanes[0].enemies;
            if (element == Element.FIRE) {
                assertEquals(500 - hit, enemies[0].hp);
                for (int i = 0; i < 19; i++) room.step();
                room.sell(1, 1, 0, CELL, 1);
                for (int i = 0; i < 60; i++) room.step();
                assertEquals(500 - 2 * hit - burn, enemies[0].hp);
                assertEquals(500 - burn, enemies[2].hp);
                assertEquals(enemies[2].hp, room.frame(false).enemies().get(2).hp());
            } else if (element == Element.WATER) {
                for (int i = 0; i < 30; i++) room.step();
                assertEquals(500 - flood, enemies[2].hp);
            } else {
                assertEquals(500 - bounce, enemies[2].hp);
            }
        }
    }

    @Test void floodResolvesAtOriginalPointAfterLethalHitAndSale() {
        var enemies = start(Element.WATER);
        enemies[0].hp = 35;
        game.step();
        var hit = game.shots.getFirst();
        assertNull(enemies[0]);
        game.sell(1, 1, 0, CELL, 1);
        enemies[2].hp = 17.5;
        // Put two enemies on opposite sides of the wave boundary.
        enemies[4].attackAt = enemies[6].attackAt = game.tick + 100;
        enemies[4].y = hit.y() + 180;
        enemies[6].y = hit.y() + 181;
        steps(29);
        assertEquals(17.5, enemies[2].hp);
        int gold = game.members.get(1).gold;
        game.step();
        assertNull(enemies[2]);
        assertEquals(482.5, enemies[4].hp);
        assertEquals(500, enemies[6].hp);
        assertEquals(2, game.lanes[0].kills);
        assertEquals(gold + 15, game.members.get(1).gold);
        var pulse = game.shots.get(1);
        assertEquals(hit.tick() + 30, pulse.tick());
        assertEquals(hit.y(), pulse.y());
        assertEquals(180, pulse.floodRadius());
        assertTrue(game.frame(true).shots().isEmpty());
    }

    @Test void thunderStunsExactlyThreeWithoutSplashDamageAndPausesGoalAttack() {
        var enemies = start(Element.ELECTRIC);
        enemies[2].attackAt = game.tick + 1;
        game.step();
        assertEquals(450, enemies[0].hp);
        assertEquals(500, enemies[2].hp);
        assertEquals(3, game.frame(true).enemies().stream().filter(TowerDefense.Target::stunned).count());
        assertEquals(List.of(2, 4), game.shots.getFirst().links().stream().map(TowerDefense.Link::target).toList());
        double y = enemies[0].y, unaffected = enemies[6].y;
        steps(29);
        assertEquals(GOAL_HP, game.lanes[0].hp);
        game.step();
        assertEquals(GOAL_HP - 1, game.lanes[0].hp);
        assertEquals(y, enemies[0].y);
        assertEquals(unaffected + 30, enemies[6].y, .00001);
        game.step();
        assertEquals(y + 1, enemies[0].y, .00001);
        steps(88);
        assertEquals(1, game.shots.size());
        game.step();
        assertEquals(2, game.shots.size());
    }

    @Test void frostBouncesTwiceAndRefreshDoesNotStackOrSnapBack() {
        var enemies = start(Element.FROST);
        game.step();
        assertEquals(480, enemies[0].hp);
        assertEquals(490, enemies[2].hp);
        assertEquals(490, enemies[4].hp);
        assertEquals(500, enemies[6].hp);
        assertEquals(3, game.frame(true).enemies().stream().filter(TowerDefense.Target::slowed).count());
        double y = enemies[0].y;
        steps(60);
        assertEquals(2, game.shots.size());
        assertEquals(game.tick + 180, enemies[0].slowUntil);
        game.sell(1, 1, 0, CELL, 1);
        steps(180);
        assertEquals(y + 240 * .7, enemies[0].y, .00001);
        assertFalse(game.frame(true).enemies().getFirst().slowed());
        game.step();
        assertEquals(y + 240 * .7 + 1, enemies[0].y, .00001);
    }

    @Test void allNewTowersKeepTheirElementAndChargeTheListedUpgradeCost() {
        int[][] damage = {{35,245,1720,17200}, {50,350,2450,24500}, {20,210,1470,14700}};
        int i = 0;
        game.join(1, "Host");
        for (var element : List.of(Element.WATER, Element.ELECTRIC, Element.FROST)) {
            game.reset(1, true);
            game.members.get(1).gold = 11375;
            game.build(1, game.epoch, 0, CELL, element.name() + "_BASIC");
            for (int tier = 0; tier < 4; tier++) {
                if (tier > 0) game.upgrade(1, game.epoch, 0, CELL, tier);
                var tower = game.lanes[0].towers[CELL].type;
                assertEquals(element, tower.element());
                assertEquals(damage[i][tier], tower.damage());
                assertEquals(element == Element.ELECTRIC ? 120 : 60, tower.reloadTicks());
            }
            assertEquals(0, game.members.get(1).gold);
            game.sell(1, game.epoch, 0, CELL, 4);
            assertEquals(9100, game.members.get(1).gold);
            game.surrender(1);
            i++;
        }
    }

    @Test void existingBalanceGetsConfiguredMultiplierOnlyOnce(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.enemyHpMultiplier'),
                        '$.enemyHp', 140, '$.water[2].damage', 1234)
                    """);
        }
        new AuthDatabase(file, DefenseBalance.defaults(1.325)).close();
        var reopened = new AuthDatabase(file);
        try {
            var balance = reopened.defenseBalance().block();
            assertEquals(1.325, balance.enemyHpMultiplier());
            assertEquals(140, balance.enemyHp());
            assertEquals(1234, balance.water().get(2).damage());
        } finally { reopened.close(); }
    }

    @Test void previousFireOnlySaveGainsNewDefaultsWithoutLosingEdits(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.frost', '$.electric',
                        '$.water', '$.bouncePercent', '$.floodPercent', '$.enemyHpMultiplier'), '$.fire[1].cost', 345, '$.enemyHp', 170)
                    """);
        }
        var reopened = new AuthDatabase(file);
        try {
            var balance = reopened.defenseBalance().block();
            assertEquals(345, balance.fire().get(1).cost());
            assertEquals(170, balance.enemyHp());
            assertEquals(1.214, balance.enemyHpMultiplier());
            assertEquals(DefenseBalance.DEFAULT.water(), balance.water());
            assertEquals(DefenseBalance.DEFAULT.frost(), balance.frost());
            assertEquals(DefenseBalance.DEFAULT.electric(), balance.electric());
        } finally { reopened.close(); }
    }
}
