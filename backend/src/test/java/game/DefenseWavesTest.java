package game;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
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
        return DefenseWaves.load(Files.writeString(directory.resolve("waves.json"), json), DefenseBalance.DEFAULT).content();
    }

    private static void advance(TowerDefense game, int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    @Test void existingSqliteRotationLoadsUnchangedAndCanBeExtendedAndReopened() throws Exception {
        var file = directory.resolve("game.sqlite");
        new AuthDatabase(file).close();
        String old = "[" + FIRST.replace("}", ",\"boss\":true,\"mutation\":true,\"hpMultiplier\":1.5,\"goldMultiplier\":0.25}") + "," + SECOND + "]";
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file);
             var update = c.prepareStatement("UPDATE defense_balance SET waves=?")) {
            update.setString(1, old);
            update.executeUpdate();
        }
        var db = new AuthDatabase(file);
        DefenseSettings mixed;
        try {
            var settings = db.defenseSettings().block();
            var first = settings.waves().getFirst();
            assertTrue(first.boss());
            assertFalse(first.mutation());
            assertEquals(1.5, first.first().hpMultiplier());
            assertEquals(.25, first.first().goldMultiplier());
            assertEquals(14, settings.content().wave().apply(1).killCount());
            assertEquals(2, settings.content().wave().apply(2).killCount());
            assertFalse(DefenseSettings.JSON.writeValueAsString(settings).contains("additionalEnemies"));
            try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var query = c.createStatement();
                 var rows = query.executeQuery("SELECT waves FROM defense_balance")) {
                assertTrue(rows.next());
                assertEquals(old, rows.getString(1));
            }
            var second = settings.waves().getLast();
            var rotation = new java.util.ArrayList<>(java.util.Collections.nCopies(15, second));
            rotation.set(0, first);
            rotation.add(new DefenseWaves.Definition(first.first(), first.boss(), true, List.of(second.first())));
            mixed = new DefenseSettings(settings.balance(), rotation);
            db.saveDefenseSettings(new AuthSession("a", "b", 1, "Admin", "admin", Long.MAX_VALUE), mixed).block();
        } finally { db.close(); }
        var reopened = new AuthDatabase(file);
        try {
            assertEquals(mixed, reopened.initialDefenseSettings);
            var wave = reopened.initialDefenseSettings.content().wave();
            assertTrue(wave.apply(16).mutation());
            assertEquals(16, wave.apply(16).killCount());
            assertFalse(wave.apply(17).mutation());
            assertTrue(wave.apply(32).mutation());
        } finally { reopened.close(); }
    }

    @Test void groupsReleaseInOrderWithOneSecondGapsAndRetainTheirOwnStats() throws IOException {
        var game = new TowerDefense(load("""
                [{"countPerDoor":2,"enemyType":"andrey","element":"none","speed":200,"spawnIntervalSeconds":0.25,
                  "boss":true,"additionalEnemies":[
                    {"countPerDoor":2,"enemyType":"timur","element":"fire","speed":90,"spawnIntervalSeconds":0.5,
                     "hpMultiplier":2,"goldMultiplier":3},
                    {"countPerDoor":1,"enemyType":"arthur","element":"water","speed":80,"spawnIntervalSeconds":2}]}]
                """));
        game.join(1, "Host");
        game.reset(1, true);
        var lane = game.lanes[0];
        assertEquals(16, lane.waveSize);
        advance(game, OPENING_TICKS + 15);
        assertEquals(4, lane.spawned);
        for (int i = 0; i < 4; i++) game.hit(0, lane, i, 1000, Element.PHYSICAL, 1);
        advance(game, 59);
        assertEquals(0, game.spawnAt);
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        assertEquals(12, lane.bossKillsLeft.get(1));
        assertTrue(game.frame(true).enemies().isEmpty());
        game.step();
        assertEquals(6, lane.spawned);
        assertEquals(300, lane.enemies[4].hp);
        assertEquals(90, lane.enemies[4].type.speed());
        assertEquals(6, lane.enemies[4].bounty);
        advance(game, 29);
        assertEquals(6, lane.spawned);
        game.step();
        assertEquals(8, lane.spawned);
        advance(game, 59);
        assertEquals(8, lane.spawned);
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        game.step();
        assertEquals(10, lane.spawned);
        assertEquals(game.tick + AFTER_LAST_SPAWN_TICKS, game.snapshot("ABCDEF").waveEndsAt());
        game.hit(0, lane, 8, 1000, Element.PHYSICAL, 1);
        advance(game, AFTER_LAST_SPAWN_TICKS);
        var preview = game.snapshot("ABCDEF");
        assertTrue(preview.spawnAt() > 0);
        assertEquals("TIMUR", preview.enemyTypes().get("1:1").model());
        assertEquals("ARTHUR", preview.enemyTypes().get("1:2").model());
        assertEquals(3, preview.frame().enemies().stream().filter(c -> c.small() && c.group() == 2).count());
    }

    @Test void doubledBossWaveRewardsOnlyAfterBothGroupsAndEveryExtra() throws IOException {
        var game = new TowerDefense(load("""
                [{"countPerDoor":1,"enemyType":"andrey","element":"none","speed":200,"spawnIntervalSeconds":2,
                  "boss":true,"additionalEnemies":[
                    {"countPerDoor":1,"enemyType":"andrey","element":"fire","speed":90,"spawnIntervalSeconds":0.5,
                     "hpMultiplier":2,"goldMultiplier":3}]}]
                """));
        game.join(1, "Host");
        game.reset(1, true);
        var lane = game.lanes[0];
        lane.doubleNext = true;
        advance(game, OPENING_TICKS);
        var player = game.members.get(1);
        int charges = player.charges;
        assertEquals(8, lane.waveSize);
        for (int i = 0; i < 4; i++) game.hit(0, lane, i, 1000, Element.PHYSICAL, 1);
        advance(game, 60);
        assertEquals(charges, player.charges);
        assertEquals(150, lane.enemies[4].hp);
        assertEquals(Element.FIRE, lane.enemies[4].type.element());
        assertEquals(6, lane.enemies[4].bounty);
        assertEquals(0, lane.enemies[6].bounty);
        for (int i = 4; i < 7; i++) game.hit(0, lane, i, 1000, Element.PHYSICAL, 1);
        assertTrue(player.items.offer.isEmpty());
        game.hit(0, lane, 7, 1000, Element.PHYSICAL, 1);
        assertEquals(3, player.items.offer.size());
        game.step();
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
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

    @Test void loadedRotationIsIndependentOfLaterFileChanges() throws IOException {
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
        advance(game, OPENING_TICKS + 14);
        assertEquals(2, game.frame(true).enemies().size());
        game.step();
        var targets = game.frame(true).enemies();
        assertEquals(4, targets.size());
        assertEquals(91.5 * .25, targets.getFirst().y() - targets.get(2).y(), .00001);
        game.surrender(1);
        game.reset(1, true);
        assertEquals(preview, game.snapshot("ABCDEF").enemy());
    }

    @Test void changingSizesAndRepeatedModelsUseMatchWaveForHpAndBounties() throws IOException {
        var content = load("[" + FIRST + "," + SECOND + "]");
        var tower = new Tower("TEST", "Test", Element.FIRE, 100, 10000, 1000, 1);
        var game = new TowerDefense(new DefenseContent(List.of(tower), content.wave()));
        game.join(1, "Host");
        game.join(2, "Guest");
        game.chooseClass(1, "PYROMANCER");
        game.chooseClass(2, "PYROMANCER");
        game.reset(1, true);
        game.build(1, game.epoch, 0, 0, tower.id());
        game.build(2, game.epoch, 0, 1, tower.id());
        advance(game, OPENING_TICKS + 1);
        assertEquals(152, game.members.get(1).gold);
        assertEquals(14, game.snapshot("ABCDEF").waveSize());
        assertEquals(0, game.spawnAt);
        advance(game, 6 * 15);
        assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
        for (var member : game.members.values()) assertEquals(164, member.gold);
        assertEquals("KIRILL", game.snapshot("ABCDEF").enemy().model());
        advance(game, BREAK_TICKS + 1);
        assertEquals(2, game.snapshot("ABCDEF").waveSize());
        assertEquals(0, game.lanes[0].kills);
        advance(game, 3 * 60 + 1);
        for (var member : game.members.values()) assertEquals(166, member.gold);
        var third = game.snapshot("ABCDEF").enemy();
        assertEquals("TIMUR", third.model());
        assertEquals(150 * Math.pow(1.214, 2), third.hp());
        advance(game, BREAK_TICKS + 6 * 15 + 1);
        for (var member : game.members.values()) assertEquals(186, member.gold); // 166.2 × 1.02 + 7 × 2.42
        assertEquals(4, game.wave + 1);
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void waveMultipliersScaleBothDoorsAndTheAlchemistShareOfTheFinalBounty() throws IOException {
        var waves = load("""
                [{"countPerDoor":3,"enemyType":"andrey","element":"none","speed":120,"spawnIntervalSeconds":1,
                  "hpMultiplier":2,"goldMultiplier":2}]
                """);
        ObjectNode balance = DefenseSettings.JSON.valueToTree(DefenseBalance.DEFAULT);
        balance.put("enemyGold", 10);
        var content = waves.withBalance(DefenseSettings.JSON.treeToValue(balance, DefenseBalance.class));
        var game = new TowerDefense(content);
        game.join(1, "Killer");
        game.join(2, "Alchemist");
        game.chooseClass(2, "ALCHEMIST");
        game.reset(1, true);
        assertEquals(150, game.snapshot("ABCDEF").enemy().hp());
        advance(game, OPENING_TICKS + 1);
        var lane = game.lanes[0];
        for (int i = 0; i < 2; i++) {
            var creep = lane.enemies[i];
            assertEquals(150, creep.hp);
            DefenseAlchemy.mark(creep, game.tick, 2, 1);
            assertEquals(10, game.hit(0, lane, i, 150, Element.PHYSICAL, 1));
            assertEquals(START_GOLD + (i + 1) * 10, game.members.get(1).gold);
            assertEquals(START_GOLD + (i + 1) * 20, game.members.get(2).gold);
        }
        var repeated = content.wave().apply(2);
        assertEquals(150 * 1.214, repeated.enemy().hp());
        advance(game, 2 * 60 + AFTER_LAST_SPAWN_TICKS + BREAK_TICKS);
        assertEquals(22, game.lanes[0].enemies[4].bounty, 1e-10);
    }

    @Test void timeoutKeepsOldEnemiesFightingWithTheirOwnIdentityEffectsAndBounty() throws IOException {
        var content = load("[" + FIRST.replace("}", ",\"goldMultiplier\":1.25}") + "," + SECOND + "]");
        var game = new TowerDefense(content);
        game.join(1, "Host");
        game.reset(1, true);
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        assertEquals(5 * 60, game.spawnAt);
        advance(game, OPENING_TICKS + 6 * 15 - 1);
        assertEquals(12, game.frame(true).enemies().size());
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        game.dirty = false;
        game.step();
        assertTrue(game.dirty);
        assertEquals(14, game.frame(true).enemies().size());
        int deadline = game.tick + 15 * 60;
        assertEquals(deadline, game.snapshot("ABCDEF").waveEndsAt());
        advance(game, 15 * 60 - 1);
        assertEquals(0, game.spawnAt);
        var lane = game.lanes[0];
        var survivor = lane.enemies[1];
        survivor.attackAt = deadline + 1;
        survivor.hp = 5;
        survivor.nextBurn = survivor.burnUntil = deadline + BREAK_TICKS + 1;
        survivor.burnDamage = 5;
        survivor.burnOwner = 1;
        int before = game.members.get(1).gold;
        game.step();
        assertEquals(deadline + 3 * 60, game.spawnAt);
        assertEquals(before, game.members.get(1).gold);
        var preview = game.snapshot("ABCDEF");
        assertEquals(0, preview.waveEndsAt());
        assertEquals("KIRILL", preview.enemy().model());
        assertEquals("TIMUR", preview.enemyTypes().get("1").model());
        game.step();
        assertEquals(GOAL_HP - 1, lane.hp);
        advance(game, BREAK_TICKS - 1);
        var next = game.snapshot("ABCDEF");
        assertEquals(2, next.wave());
        assertEquals(game.tick + AFTER_LAST_SPAWN_TICKS, next.waveEndsAt());
        assertEquals(2, next.waveSize());
        assertEquals(16, next.frame().enemies().size());
        assertSame(survivor, lane.enemies[1]);
        assertTrue(next.frame().enemies().get(1).burning());
        assertEquals(2, next.frame().enemies().getLast().wave());
        assertEquals(next.enemy(), next.enemyTypes().get("2"));
        assertEquals(16, next.frame().enemies().stream().map(TowerDefense.Target::id).distinct().count());
        game.step();
        assertNull(lane.enemies[1]);
        assertEquals(0, lane.kills);
        assertEquals(1, game.shots.getLast().target());
        assertEquals(2.5, game.shots.getLast().bounty());
        game.surrender(1);
        game.reset(1, true);
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void longReleasesFinishBeforeTheCountdownAndRepeatedTimeoutsKeepAllSurvivors() {
        int interval = 70 * 60;
        var game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(EnemyType.TIMUR.enemy(Element.NONE, n, 1), 2, interval)));
        game.join(1, "Host");
        game.reset(1, true);
        for (int wave = 1; wave <= 3; wave++) {
            advance(game, (wave == 1 ? OPENING_TICKS : BREAK_TICKS) + interval - 1);
            assertEquals(wave, game.wave);
            assertEquals(0, game.spawnAt);
            assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
            game.step();
            assertEquals(game.tick + 900, game.snapshot("ABCDEF").waveEndsAt());
            advance(game, AFTER_LAST_SPAWN_TICKS);
            assertEquals(game.tick + BREAK_TICKS, game.spawnAt);
            assertEquals(4 * wave, game.frame(true).enemies().size());
        }
    }

    @Test void fullAreaWaitsForPairSpaceThenReusesSlotsWithoutChangingTargetIds() {
        var game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(EnemyType.TIMUR.enemy(Element.NONE, n, 1), DefenseWaves.MAX_PER_DOOR, 1)));
        game.join(1, "Host");
        game.reset(1, true);
        int releaseTicks = DefenseWaves.MAX_PER_DOOR - 1;
        advance(game, OPENING_TICKS + 2 * (releaseTicks + AFTER_LAST_SPAWN_TICKS + BREAK_TICKS));
        advance(game, releaseTicks + AFTER_LAST_SPAWN_TICKS);
        assertEquals(0, game.snapshot("ABCDEF").waveEndsAt());
        assertEquals(0, game.spawnAt);
        var lane = game.lanes[0];
        int capacity = TowerDefense.Lane.CAPACITY;
        assertEquals(capacity, game.frame(true).enemies().size());
        var survivor = lane.enemies[2];
        for (int id = 0; id < 2; id++) {
            var creep = lane.enemies[id];
            creep.nextBurn = game.tick + 1;
            creep.burnDamage = creep.hp;
        }
        game.step();
        assertEquals(capacity - 2, game.frame(true).enemies().size());
        game.step();
        var targets = game.frame(true).enemies();
        assertEquals(capacity, targets.size());
        assertSame(survivor, lane.enemies[0]);
        assertEquals(2, targets.getFirst().id());
        assertEquals(capacity + 1, targets.getLast().id());
        assertEquals(3, targets.getLast().wave());
        assertEquals(0, lane.kills);
    }

    @Test void savedMultiplierCompoundsAcrossRotationWithoutRoundingOrChangingOtherMatches() throws IOException {
        var content = load("[" + FIRST + "," + SECOND + "]");
        var scaled = content.withBalance(DefenseBalance.defaults(1.275)).wave();
        assertEquals(150, scaled.apply(1).enemy().hp());
        assertEquals(95.625, scaled.apply(2).enemy().hp(), 1e-10);
        assertEquals(150 * Math.pow(1.275, 2), scaled.apply(3).enemy().hp());
        assertEquals(75, content.withBalance(DefenseBalance.defaults(1)).wave().apply(8).enemy().hp());
        assertEquals(75 * 1.214, content.wave().apply(2).enemy().hp());
    }

    @Test void bothDefendersEarnEqualSharesEvenWhenTheFinisherIsOffline() throws IOException {
        var content = load("[" + SECOND.replace("kirill", "andrey") + "]");
        var tower = new Tower("TEST", "Test", Element.ELECTRIC, 100, 10000, 40, 1);
        var game = new TowerDefense(new DefenseContent(List.of(tower), content.wave()));
        game.join(1, "Host");
        game.join(2, "Guest");
        game.reset(1, true);
        game.build(1, game.epoch, 0, 0, tower.id());
        game.build(2, game.epoch, 0, 1, tower.id());
        advance(game, OPENING_TICKS + 1);
        assertEquals(151, game.members.get(1).gold);
        assertEquals(151, game.members.get(2).gold);
        assertTrue(game.snapshot("ABCDEF").frame().shots().isEmpty());
        assertEquals(0, game.frame(false).shots().getFirst().bounty());
        assertEquals(1, game.frame(false).shots().getLast().bounty());
        assertEquals(1, game.snapshot("ABCDEF").areas().getFirst().kills());
        game.leave(2);
        game.step();
        assertTrue(game.frame(true).enemies().isEmpty());
        assertEquals(152, game.members.get(1).gold);
        assertEquals(152, game.members.get(2).gold);
        assertEquals(1, game.frame(false).shots().getLast().bounty());
        assertEquals(2, game.snapshot("ABCDEF").areas().getFirst().kills());
    }

    @Test void invalidConfigurationFailsWithoutFallingBackToBundledWaves() {
        for (String invalid : List.of("[]", "null", "[null]", "[{}]", "[] []", "[", "[" + FIRST + "] []",
                FIRST.replace("7,", "0,"), FIRST.replace("7,", "1.5,"), FIRST.replace("7,", "99999999,"),
                FIRST.replace("timur", "missing"), FIRST.replace("frost", "ice"), FIRST.replace("91.5", "0"),
                FIRST.replace("0.25", "0.001"), FIRST.replace("91.5", "\"91.5\""),
                FIRST.replace("}", ",\"hp\":10}"), FIRST.replace("}", ",\"gold\":100}"),
                FIRST.replace("}", ",\"hpMultiplier\":0}"), FIRST.replace("}", ",\"goldMultiplier\":-1}"),
                FIRST.replace("}", ",\"hpMultiplier\":null}"), FIRST.replace("}", ",\"goldMultiplier\":\"2\"}"),
                FIRST.replace("}", ",\"speed\":100}"),
                FIRST.replace("}", ",\"additionalEnemies\":[null]}"),
                FIRST.replace("}", ",\"additionalEnemies\":[" + SECOND.replace("30,", "0,") + "]}"),
                FIRST.replace("}", ",\"additionalEnemies\":[" + SECOND.replace("1,", "250,") + "]}"))) {
            String json = invalid.startsWith("{") ? "[" + FIRST + "," + invalid + "]" : invalid;
            var failure = assertThrows(IllegalStateException.class, () -> load(json), json);
            assertTrue(failure.getMessage().contains("waves.json"));
        }
    }
}
