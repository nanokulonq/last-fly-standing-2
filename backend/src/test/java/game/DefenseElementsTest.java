package game;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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

    private void choose(TowerDefense room, Element element) {
        for (DefenseClass fly : DefenseClass.values()) if (fly.element == element) room.chooseClass(1, fly.name());
    }

    private TowerDefense.Creep[] start(Element element) {
        game.join(1, "Host");
        choose(game, element);
        game.reset(1, true);
        steps(OPENING_TICKS + 4);
        game.build(1, 1, 0, CELL, element.name() + "_BASIC");
        return game.lanes[0].enemies;
    }

    @ParameterizedTest
    @CsvSource({
            "WATER, 5, 1.5, 17.5, 10, 30",
            "FROST, 20, 6, 17.5, 10, 7.5",
            "FIRE, 10, 3, 35, 5, 15",
            "ELECTRIC, 10, 3, 8.75, 20, 15",
            "NONE, 10, 3, 17.5, 10, 15"
    })
    void secondaryDamageUsesTheVictimsElementOnce(Element victim, double hit, double burn, double flood,
                                                 double bounce, double thunder) {
        var enemy = new Enemy("TIMUR", "Timur", victim, 500, 60, 1, 60);
        for (var element : List.of(Element.FIRE, Element.WATER, Element.FROST, Element.ELECTRIC)) {
            var room = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(enemy, 2, 1)));
            room.join(1, "Host");
            choose(room, element);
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
                assertEquals(500 - (element == Element.FROST ? bounce : thunder), enemies[2].hp);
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
        assertEquals(gold + 2, game.members.get(1).gold);
        var pulse = game.shots.get(1);
        assertEquals(hit.tick() + 30, pulse.tick());
        assertEquals(hit.y(), pulse.y());
        assertEquals(180, pulse.floodRadius());
        assertTrue(game.frame(true).shots().isEmpty());
    }

    @Test void thunderDamagesBothNeighborsStunsExactlyThreeAndPausesGoalAttack() {
        var enemies = start(Element.ELECTRIC);
        enemies[2].attackAt = game.tick + 1;
        game.step();
        assertEquals(450, enemies[0].hp);
        assertEquals(485, enemies[2].hp);
        assertEquals(485, enemies[4].hp);
        assertEquals(500, enemies[6].hp);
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

    @Test void thunderMeasuresBothBouncesFromThePrimaryTargetIncludingTheBoundary() {
        var enemies = start(Element.ELECTRIC);
        for (var c : enemies) if (c != null) {
            c.attackAt = game.tick + 100;
            c.x = CELLS.get(CELL).x() + 2000;
            c.y = CELLS.get(CELL).y();
        }
        enemies[0].x = CELLS.get(CELL).x() + 100;
        enemies[2].x = enemies[0].x + 1500;
        enemies[4].x = enemies[0].x + 1501;
        game.step();
        assertEquals(List.of(2), game.shots.getFirst().links().stream().map(TowerDefense.Link::target).toList());
        assertEquals(485, enemies[2].hp);
        assertEquals(game.tick + 30, enemies[2].stunUntil);
        assertEquals(500, enemies[4].hp);
        assertEquals(0, enemies[4].stunUntil);
    }

    @Test void thunderCannotExtendStunOrReapplyItUntilTwoSecondsAfterExpiry() {
        var enemies = start(Element.ELECTRIC);
        // Keep the same targets in range and force shots at the cooldown boundaries.
        for (var enemy : enemies) if (enemy != null) enemy.attackAt = game.tick + 300;
        var tower = game.lanes[0].towers[CELL];
        game.step();
        int expiry = game.tick + 30;
        for (int offset : new int[]{-1, 0, 119, 120}) {
            tower.readyAt = expiry + offset;
            steps(expiry + offset - game.tick);
            int expected = offset < 120 ? expiry : game.tick + 30;
            for (int slot : new int[]{0, 2, 4}) assertEquals(expected, enemies[slot].stunUntil);
        }
        assertEquals(250, enemies[0].hp);
        assertEquals(425, enemies[2].hp);
        assertEquals(425, enemies[4].hp);
    }

    @Test void upgradedThunderUsesFullShotDamageForNeighborsEvenOnOverkill() {
        var enemies = start(Element.ELECTRIC);
        game.members.get(1).gold = 700;
        game.upgrade(1, 1, 0, CELL, 1);
        enemies[0].hp = 1;
        enemies[2].hp = 105;
        game.step();
        assertNull(enemies[0]);
        assertNull(enemies[2]);
        assertEquals(395, enemies[4].hp);
        assertEquals(2, game.lanes[0].kills);
        assertEquals(4, game.members.get(1).gold);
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
            choose(game, element);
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

    @Test void everyUpgradeKeepsThePendingShotThenUsesItsOwnRate() throws Exception {
        ObjectNode draft = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        var elements = List.of(Element.FIRE, Element.WATER, Element.ELECTRIC, Element.FROST);
        int tenths = 10;
        for (String key : List.of("fire", "water", "electric", "frost"))
            for (var level : draft.get(key)) ((ObjectNode) level).put("attacksPerSecond", ++tenths / 10.0);
        var balance = DefenseSettings.JSON.treeToValue(draft, DefenseBalance.class);
        var content = new DefenseContent(TOWERS, n ->
                new Wave(new Enemy("TIMUR", "Timur", Element.NONE, 1_000_000, 1, 1, 60), 1, 1)).withBalance(balance);
        var room = new TowerDefense(content);
        room.join(1, "Host");
        tenths = 10;
        for (var element : elements) {
            choose(room, element);
            room.start(1, content);
            room.members.get(1).gold = 12000;
            room.build(1, room.epoch, 0, CELL, element.name() + "_BASIC");
            double due = OPENING_TICKS + 1;
            for (int level = 1; level <= 4; level++) {
                if (level > 1) room.upgrade(1, room.epoch, 0, CELL, level - 1);
                double interval = 60 / (++tenths / 10.0);
                for (int shot = 0; shot < 2; shot++) {
                    room.shots.clear();
                    while (room.tick < Math.ceil(due)) room.step();
                    var direct = room.shots.stream().filter(s -> s.cell() == CELL).toList();
                    assertEquals(1, direct.size());
                    assertEquals((int) Math.ceil(due), direct.getFirst().tick());
                    due += interval;
                }
            }
            room.surrender(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void migratesSharedFireRateAndPreservesSavedTiers(boolean fireOnly, @TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("11").load().migrate();
        ObjectNode saved = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        saved.remove(List.of("dual", "triple", "tripleSkills", "synthesizer"));
        saved.put("attacksPerSecond", 2.7);
        for (String key : List.of("fire", "water", "electric", "frost"))
            for (var level : saved.get(key)) ((ObjectNode) level).remove("attacksPerSecond");
        ((ObjectNode) saved.get("fire").get(1)).put("cost", 345);
        ((ObjectNode) saved.get("electric").get(2)).put("damage", 1234);
        if (fireOnly) saved.remove(List.of("water", "electric", "frost", "floodPercent", "bouncePercent", "enemyHpMultiplier"));
        try (var c = DriverManager.getConnection(url);
             var insert = c.prepareStatement("INSERT INTO defense_balance(id, settings) VALUES (1, ?)")) {
            insert.setString(1, saved.toString());
            insert.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var balance = db.defenseSettings().block().balance();
            assertEquals(DefenseBalance.DEFAULT.dual(), balance.dual());
            assertEquals(DefenseBalance.DEFAULT.triple(), balance.triple());
            assertEquals(DefenseBalance.DEFAULT.tripleSkills(), balance.tripleSkills());
            assertEquals(DefenseBalance.DEFAULT.synthesizer(), balance.synthesizer());
            assertEquals(345, balance.fire().get(1).cost());
            if (!fireOnly) assertEquals(1234, balance.electric().get(2).damage());
            for (int i = 0; i < 4; i++) {
                assertEquals(2.7, balance.fire().get(i).attacksPerSecond());
                assertEquals(1, balance.water().get(i).attacksPerSecond());
                assertEquals(.5, balance.electric().get(i).attacksPerSecond());
                assertEquals(1, balance.frost().get(i).attacksPerSecond());
            }
        } finally { db.close(); }
    }

    @Test void migratesOnlyTheOldMapWideThunderRadiusOnce(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("16").load().migrate();
        ObjectNode saved = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        for (var tier : saved.get("electric")) ((ObjectNode) tier).put("effectRadius", 5000);
        ((ObjectNode) saved.get("electric").get(1)).put("effectRadius", 825).put("range", 490);
        try (var c = DriverManager.getConnection(url);
             var insert = c.prepareStatement("INSERT INTO defense_balance(id, settings) VALUES (1, ?)")) {
            insert.setString(1, saved.toString());
            insert.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var levels = db.defenseSettings().block().balance().electric();
            assertEquals(List.of(1500, 825, 1500, 1500), levels.stream().map(DefenseBalance.SkillLevel::effectRadius).toList());
            assertEquals(490, levels.get(1).range());
        } finally { db.close(); }
        try (var c = DriverManager.getConnection(url); var s = c.createStatement()) {
            s.executeUpdate("UPDATE defense_balance SET settings=json_set(settings, '$.electric[0].effectRadius', 5000)");
        }
        var reopened = new AuthDatabase(file);
        try {
            assertEquals(5000, reopened.defenseSettings().block().balance().electric().getFirst().effectRadius());
        } finally { reopened.close(); }
    }

    @Test void replacesLegacyElementPricesWithoutChangingOtherSettings(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).target("13").load().migrate();
        ObjectNode saved = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        saved.remove("orbCosts");
        ((ObjectNode) saved.get("elementals")).remove(List.of("PHYSICAL", "NEUTRAL"));
        saved.remove("mentorSkills");
        for (var boss : saved.get("elementals")) ((ObjectNode) boss).put("cost", 45);
        ((ObjectNode) saved.get("elementals").get("FIRE")).put("speed", 137);
        saved.put("interestSeconds", 21);
        try (var c = DriverManager.getConnection(url);
             var insert = c.prepareStatement("INSERT INTO defense_balance(id, settings) VALUES (1, ?)")) {
            insert.setString(1, saved.toString());
            insert.executeUpdate();
        }
        var db = new AuthDatabase(file);
        try {
            var balance = db.defenseSettings().block().balance();
            assertEquals(DefenseBalance.DEFAULT.orbCosts(), balance.orbCosts());
            assertEquals(137, balance.elementals().get(Element.FIRE).speed());
            assertEquals(21, balance.interestSeconds());
        } finally { db.close(); }
    }

    @Test void olderBalanceGetsKillGoldAndWaveMultipliersWithoutResettingPrices(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.enemyGold'), '$.fire[0].cost', 123),
                        waves=json_remove(waves, '$[0].hpMultiplier', '$[0].goldMultiplier')
                    """);
        }
        var reopened = new AuthDatabase(file);
        try {
            var settings = reopened.defenseSettings().block();
            assertEquals(2, settings.balance().enemyGold());
            assertEquals(123, settings.balance().fire().getFirst().cost());
            assertEquals(1, settings.waves().getFirst().first().hpMultiplier());
            assertEquals(1, settings.waves().getFirst().first().goldMultiplier());
        } finally { reopened.close(); }
    }

    @Test void olderBalanceGetsInterestIntervalWithoutResettingPrices(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.interestSeconds'),
                        '$.fire[0].cost', 123)
                    """);
        }
        var reopened = new AuthDatabase(file);
        try {
            var balance = reopened.defenseSettings().block().balance();
            assertEquals(15, balance.interestSeconds());
            assertEquals(123, balance.fire().getFirst().cost());
        } finally { reopened.close(); }
    }

    @Test void existingBalanceGetsConfiguredMultiplierOnlyOnce(@TempDir Path temp) throws Exception {
        Path file = temp.resolve("game.sqlite");
        new AuthDatabase(file).close();
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement()) {
            s.executeUpdate("""
                    UPDATE defense_balance SET settings=json_set(json_remove(settings, '$.enemyHpMultiplier', '$.elementals'),
                        '$.enemyHp', 140, '$.water[2].damage', 1234)
                    """);
        }
        new AuthDatabase(file, DefenseBalance.defaults(1.325)).close();
        var reopened = new AuthDatabase(file);
        try {
            var balance = reopened.defenseSettings().block().balance();
            assertEquals(1.325, balance.enemyHpMultiplier());
            assertEquals(DefenseBalance.DEFAULT.elementals(), balance.elementals());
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
            var balance = reopened.defenseSettings().block().balance();
            assertEquals(345, balance.fire().get(1).cost());
            assertEquals(170, balance.enemyHp());
            assertEquals(1.214, balance.enemyHpMultiplier());
            assertEquals(DefenseBalance.DEFAULT.water(), balance.water());
            assertEquals(DefenseBalance.DEFAULT.frost(), balance.frost());
            assertEquals(DefenseBalance.DEFAULT.electric(), balance.electric());
        } finally { reopened.close(); }
    }
}
