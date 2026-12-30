package game;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseFireTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final String FIRE = "FIRE_BASIC";

    private TowerDefense start(double hp) {
        var enemy = new Enemy("TIMUR", "Timur", Element.NONE, hp, 60, 1, 60);
        var game = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(enemy, 2, 10)));
        game.join(1, "Host");
        game.chooseClass(1, "PYROMANCER");
        game.reset(1, true);
        game.build(1, 1, 0, CELL, FIRE);
        for (int i = 0; i <= OPENING_TICKS; i++) game.step();
        return game;
    }

    private void steps(TowerDefense game, int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    @Test void fractionalFireRateProducesSixteenShotsInFiveSeconds() {
        var game = start(10000);
        steps(game, 299);
        assertEquals(16, game.shots.size());
        for (int i = 0; i < game.shots.size(); i++)
            assertEquals(OPENING_TICKS + 1 + Math.ceil(i * 18.75), game.shots.get(i).tick());
        game.step();
        assertEquals(17, game.shots.size());
    }

    @Test void repeatsIgniteNeighborsAndRefreshWithoutDelayingTicks() {
        var game = start(100);
        var enemies = game.lanes[0].enemies;
        assertEquals(90, enemies[0].hp);
        assertEquals(0, enemies[0].nextBurn);
        steps(game, 18);
        assertEquals(1, game.shots.size());
        steps(game, 1);
        assertEquals(80, enemies[0].hp);
        assertEquals(game.tick + 60, enemies[0].nextBurn);
        assertEquals(enemies[0].nextBurn, enemies[2].nextBurn);
        assertEquals(0, enemies[1].nextBurn);
        assertEquals(2, game.frame(true).enemies().stream().filter(TowerDefense.Target::burning).count());
        steps(game, 60);
        assertEquals(47, enemies[0].hp);
        assertEquals(97, enemies[2].hp);
        game.sell(1, 1, 0, CELL, 1);
        steps(game, 180);
        assertEquals(41, enemies[0].hp);
        assertEquals(91, enemies[2].hp);
        assertEquals(0, enemies[0].nextBurn);
        steps(game, 60);
        assertEquals(41, enemies[0].hp);
    }

    @Test void refreshBetweenDamageTicksKeepsFlamesUntilTheFullDeadline() {
        var game = start(100);
        steps(game, 38);
        game.sell(1, 1, 0, CELL, 1);
        steps(game, 179);
        assertTrue(game.frame(true).enemies().getFirst().burning());
        game.step();
        assertFalse(game.frame(true).enemies().getFirst().burning());
        assertEquals(61, game.lanes[0].enemies[0].hp);
    }

    @Test void differentTowersAndRebuildsNeedTheirOwnFirstHit() {
        var game = start(100);
        game.build(1, 1, 0, CELL - 1, FIRE);
        game.step();
        var first = game.lanes[0].enemies[0];
        assertEquals(80, first.hp);
        assertEquals(0, first.nextBurn);
        game.sell(1, 1, 0, CELL, 1);
        game.build(1, 1, 0, CELL, FIRE);
        game.step();
        assertEquals(70, first.hp);
        assertEquals(0, first.nextBurn);
    }

    @Test void lethalRepeatStillBurnsNeighborsAndPaysOnceWithoutAnExtraProjectile() {
        var game = start(20);
        steps(game, 19);
        assertNull(game.lanes[0].enemies[0]);
        var neighbor = game.lanes[0].enemies[2];
        assertTrue(neighbor.nextBurn > 0);
        neighbor.hp = 3;
        game.sell(1, 1, 0, CELL, 1);
        int before = game.members.get(1).gold;
        steps(game, 61);
        assertEquals(2, game.lanes[0].kills);
        assertEquals(before + 2, game.members.get(1).gold);
        assertEquals(-1, game.shots.getLast().cell());
        assertEquals(2, game.shots.getLast().bounty());
    }

    @Test void upgradesPreserveCooldownAndChargeEachTierOnceAndSaleIncludesAllInvestments() {
        var game = start(100000);
        var player = game.members.get(1);
        assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, 1));
        player.gold = 11200;
        var tower = game.lanes[0].towers[CELL];
        for (int i = 1; i < 4; i++) {
            int level = i;
            game.upgrade(1, 1, 0, CELL, level);
            assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, level));
            assertEquals(18.75, tower.type.reloadTicks());
            assertEquals(i + 1, game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().level());
        }
        assertEquals(0, player.gold);
        player.gold = 20000;
        assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, 4));
        steps(game, 18);
        assertEquals(1, game.shots.size());
        game.step();
        assertEquals(95090, game.lanes[0].enemies[0].hp);
        assertEquals(1500, game.lanes[0].enemies[0].burnDamage);
        assertThrows(IllegalArgumentException.class, () -> game.sell(1, 0, 0, CELL, 4));
        assertThrows(IllegalArgumentException.class, () -> game.sell(1, 1, 0, CELL, 3));
        game.sell(1, 1, 0, CELL, 4);
        assertEquals(29100, player.gold);
        assertThrows(IllegalArgumentException.class, () -> game.sell(1, 1, 0, CELL, 4));
        game.build(1, 1, 0, CELL, FIRE);
        game.sell(1, 1, 0, CELL, 1);
        assertEquals(29065, player.gold);
    }

    @Test void databasePersistsOnlyAdminSavesAndMatchKeepsItsSnapshot(@TempDir Path temp) {
        var file = temp.resolve("game.sqlite");
        var db = new AuthDatabase(file);
        var admin = new AuthSession("a", "b", 1, "Admin", "admin", Long.MAX_VALUE);
        var defaults = DefenseBalance.DEFAULT;
        var timurWave = new DefenseWaves.Definition(new DefenseWaves.Group(1, EnemyType.TIMUR, Element.NONE, 120, 1, 1.5, 2), true, List.of());
        var game = new TowerDefense(db.initialDefenseSettings.content());
        game.join(1, "Player");
        game.chooseClass(1, "PYROMANCER");
        var fire = new java.util.ArrayList<>(defaults.fire());
        fire.set(0, new DefenseBalance.Level(10, 3, 360, 180, 175, 2.4));
        var bosses = new java.util.EnumMap<>(defaults.elementals());
        bosses.put(Element.FIRE, new DefenseBalance.Elemental(110, 8, 2.5));
        var balance = new DefenseBalance(132, 1.275, 10, 4, 5, fire, defaults.water(),
                defaults.electric(), defaults.frost(), defaults.floodPercent(), defaults.bouncePercent(), List.of(75, 0, 330, 400, 500), bosses,
                defaults.dual(), defaults.triple(), defaults.tripleSkills(), defaults.synthesizer(), defaults.physical(),
                2.5, defaults.neutral(), defaults.mentorSkills(), defaults.mintPool(), defaults.alchemyGold(), defaults.items(),
                defaults.engineerSkills(), defaults.mercenaries(), defaults.talents(), defaults.slowPercent());
        var settings = new DefenseSettings(balance, List.of(timurWave));
        try {
            var local = db.loginLocal(null).block().session();
            assertTrue(local.canEditSettings());
            assertThrows(AuthFailure.class, () -> db.saveDefenseSettings(local, settings).block());
            assertEquals(DefenseBalance.DEFAULT, db.defenseSettings().block().balance());
            var initial = new DefenseSettings(defaults, List.of(
                    new DefenseWaves.Definition(new DefenseWaves.Group(2, EnemyType.MENTOR, Element.WATER, 100, 1, 1, 1), false, List.of()), timurWave));
            db.saveDefenseSettings(admin, initial).block();
            game.start(1, db.defenseSettings().block().content());
            db.saveDefenseSettings(admin, settings).block();
            assertEquals("MENTOR", game.snapshot("ABCDEF").enemy().model());
            assertEquals(4, game.snapshot("ABCDEF").waveSize());
            assertEquals(75, game.snapshot("ABCDEF").enemy().hp());
            assertEquals(1.214, game.snapshot("ABCDEF").rules().balance().enemyHpMultiplier());
            assertEquals(900, game.snapshot("ABCDEF").rules().interestTicks());
        } finally { db.close(); }
        var reopened = new AuthDatabase(file);
        try {
            assertEquals(settings, reopened.defenseSettings().block());
            game.surrender(1);
            game.start(1, reopened.defenseSettings().block().content());
            assertEquals("TIMUR", game.snapshot("ABCDEF").enemy().model());
            assertEquals(2, game.snapshot("ABCDEF").waveSize());
            assertEquals(396, game.snapshot("ABCDEF").enemy().hp());
            assertEquals(1.275, game.snapshot("ABCDEF").rules().balance().enemyHpMultiplier());
            assertEquals(240, game.snapshot("ABCDEF").rules().interestTicks());
            steps(game, 239);
            assertEquals(500, game.members.get(1).gold);
            game.step();
            assertEquals(510, game.members.get(1).gold);
            game.build(1, game.epoch, 0, CELL, FIRE);
            assertEquals(25, game.lanes[0].towers[CELL].type.reloadTicks());
        } finally { reopened.close(); }
    }
}
