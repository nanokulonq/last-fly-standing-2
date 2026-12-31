package game;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseDualTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private static final double HP = 1_000_000;
    private final DefenseContent content = new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("DIMA", "Test", Element.NONE, HP, 1, 1, 60), 4, 1));
    private final TowerDefense game = new TowerDefense(content);

    private void steps(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Creep[] start(Dual type) {
        game.join(1, "Host");
        game.start(1, content, true);
        game.members.get(1).unlocked.addAll(EnumSet.of(type.damage, type.other));
        game.build(1, 1, 0, CELL, type.name());
        game.target(1, 1, 0, CELL, "FIRST");
        steps(OPENING_TICKS + 1);
        return game.lanes[0].enemies;
    }

    @ParameterizedTest @EnumSource(Dual.class)
    void requiresBothPersonalUnlocksAndUsesAllFourSavedTiers(Dual type) {
        game.join(1, "Host");
        game.start(1, content, true);
        var player = game.members.get(1);
        for (Element one : new Element[]{type.damage, type.other}) {
            player.unlocked.clear();
            player.unlocked.add(one);
            assertThrows(IllegalArgumentException.class, () -> game.build(1, 1, 0, CELL, type.name()));
            assertEquals(TRAINING_GOLD, player.gold);
        }
        player.unlocked.add(type.damage);
        game.build(1, 1, 0, CELL, type.name());
        for (int i = 0; i < 4; i++) {
            if (i > 0) game.upgrade(1, 1, 0, CELL, i);
            assertEquals(content.balance().tower(type, i), game.lanes[0].towers[CELL].type);
        }
        assertEquals(60000, player.gold);
        game.sell(1, 1, 0, CELL, 4);
        assertEquals(92000, player.gold);
    }

    @Test void spacingIsTeamWideAndCheckedBeforeChargingForAnUpgrade() throws Exception {
        ObjectNode draft = DefenseSettings.JSON.valueToTree(content.balance());
        ((ObjectNode) draft.at("/dual/THERMAL/1")).put("range", 1000);
        game.join(1, "Host");
        game.join(2, "Ally");
        game.start(1, content.withBalance(DefenseSettings.JSON.treeToValue(draft, DefenseBalance.class)), true);
        game.members.values().forEach(p -> p.unlocked.addAll(EnumSet.of(Element.FROST, Element.FIRE)));
        game.build(1, 1, 0, CELL, "THERMAL");
        assertThrows(IllegalArgumentException.class, () -> game.build(2, 1, 0, CELL + 1, "THERMAL"));
        int far = CELLS.indexOf(new Cell(1652, 395));
        game.build(2, 1, 0, far, "THERMAL");
        assertThrows(IllegalArgumentException.class, () -> game.upgrade(1, 1, 0, CELL, 1));
        assertEquals(99000, game.members.get(1).gold);
        game.sell(2, 1, 0, far, 1);
        game.upgrade(1, 1, 0, CELL, 1);
        assertEquals(1000, game.lanes[0].towers[CELL].type.range());
    }

    @Test void thermalUsesThreeDisjointPairsThenStartsAgain() {
        var c = start(Dual.THERMAL)[0];
        steps(120);
        assertEquals(HP - 5 * 150, c.hp);
        assertEquals(2, c.shifts);
        steps(30);
        assertEquals(HP - 6 * 150 - 20000, c.hp);
        assertEquals(0, c.shifts);
        assertEquals(3, game.shots.stream().filter(TowerDefense.Shot::hot).count());
        steps(150);
        assertEquals(HP - 11 * 150 - 20000, c.hp);
    }

    @ParameterizedTest
    @CsvSource({"ANDREY, false, 1", "ANDREY, true, 0.5", "BRUNO, false, 0.5", "BRUNO, true, 0.5"})
    void thermalHalvesOnlyTheMaxHpBonusOnceForBossWavesOrElementals(String model, boolean boss, double factor) {
        for (int level = 1; level <= 4; level++) {
            var frost = new DefenseContent(TOWERS, n -> new Wave(
                    new Enemy(model, "Test", Element.FROST, HP, 1, 1, 60), 1, 1, 1, boss));
            if (level == 1) game.join(1, "Host");
            else game.surrender(1);
            game.start(1, frost, true);
            game.members.get(1).unlocked.addAll(EnumSet.of(Element.FROST, Element.FIRE));
            game.build(1, game.epoch, 0, CELL, "THERMAL");
            for (int tier = 1; tier < level; tier++) game.upgrade(1, game.epoch, 0, CELL, tier);
            steps(OPENING_TICKS + 151);
            var expected = new int[]{150, 1050, 7350, 73500};
            var percent = new int[]{2, 4, 7, 15};
            assertEquals(HP - 9 * expected[level - 1] - HP * percent[level - 1] * factor / 100, game.lanes[0].enemies[0].hp);
        }
    }

    @Test void thermalAlsoHalvesTheBonusAgainstAnOrbSummonBeforeTheFirstWave() {
        game.join(1, "Host");
        game.start(1, content, true);
        game.members.get(1).unlocked.addAll(EnumSet.of(Element.FROST, Element.FIRE));
        game.build(1, 1, 0, CELL, "THERMAL");
        game.buyOrb(1, 1, "WATER");
        game.useOrb(1, 1, 0, "WATER");
        var target = game.lanes[0].bosses.getFirst();
        steps(151);
        assertEquals(target.maxHp() * 0.99 - 3 * (150 + 75), target.hp);
    }

    @Test void anyThermalHitRefreshesOnlyItsVictimAndEqualTemperaturesCannotPair() {
        var targets = start(Dual.THERMAL);
        var c = targets[0];
        int now = game.tick;
        assertFalse(c.thermalHit(now + 1, Element.FIRE));
        assertFalse(c.thermalHit(now + 300, Element.FIRE));
        assertFalse(c.thermalHit(now + 301, Element.FIRE));
        assertEquals(1, c.shifts);
        assertFalse(c.thermalHit(now + 600, Element.FROST));
        assertEquals(2, c.shifts);
        assertFalse(c.thermalHit(now + 900, Element.FIRE));
        assertEquals(0, c.shifts);
        assertNull(targets[1].temperature);
    }

    @Test void cryoSlowsEveryHitAndDischargesOnFourth() {
        var c = start(Dual.SUPERCONDUCTOR)[0];
        assertTrue(c.slowUntil > game.tick);
        steps(90);
        assertEquals(HP - 4 * 110 - 320, c.hp);
        assertEquals(90, c.stunUntil - game.tick);
        assertEquals(0, c.charge);
    }

    @Test void overloadStunsPrimaryAndBurnsOnlyNearbyEnemies() {
        var enemies = start(Dual.PLASMA);
        steps(160);
        assertEquals(HP - 625 - 450, enemies[0].hp);
        assertEquals(60, enemies[0].stunUntil - game.tick);
        assertEquals(0, enemies[0].nextBurn);
        assertEquals(HP - 450, enemies[2].hp);
        steps(60);
        assertEquals(HP - 495, enemies[2].hp);
        assertEquals(HP, enemies[1].hp);
    }

    @Test void independentPuddlesBuildExposureOnceThenExpireAfterSale() {
        var c = start(Dual.TIDE)[0];
        steps(100);
        assertEquals(100, c.iceTicks);
        assertEquals(0, c.stunUntil);
        assertEquals(3, game.frame(true).zones().size());
        assertEquals(3, game.frame(false).zones().size());
        assertTrue(game.frame(false).zones().isEmpty());
        game.sell(1, 1, 0, CELL, 1);
        game.step();
        assertTrue(c.stunUntil > game.tick);
        steps(79);
        assertEquals(2, game.frame(true).zones().size());
        steps(100);
        assertTrue(game.frame(true).zones().isEmpty());
        assertEquals(0, c.iceTicks);
    }

    @Test void stormJumpsBetweenThreeDistinctWetTargetsOnly() {
        var enemies = start(Dual.STORM);
        steps(30);
        var chain = game.shots.getLast();
        assertEquals(-1, chain.cell());
        assertEquals(3, chain.links().size());
        assertEquals(3, chain.links().stream().map(TowerDefense.Link::target).distinct().count());
        // The newest left-door spawn is still closest to the original impact.
        assertEquals(java.util.List.of(6, 4, 2), chain.links().stream().map(TowerDefense.Link::target).toList());
        assertEquals(HP - 105, enemies[0].hp);
        assertEquals(HP - 65, enemies[2].hp);
        assertTrue(enemies[4].stunUntil > game.tick);
        assertEquals(HP - 65, enemies[6].hp);
        assertEquals(HP, enemies[1].hp);
    }

    @Test void steamCoversTheCircleBoundaryAndBurnsAfterExit() {
        var enemies = start(Dual.STEAM);
        game.sell(1, 1, 0, CELL, 1);
        var zone = game.frame(true).zones().getFirst();
        assertEquals(150, zone.radius());
        steps(4);
        var c = enemies[2];
        c.attackAt = game.tick + 500;
        c.x = zone.x() + 90;
        c.y = zone.y() + 120;
        steps(26);
        assertEquals(HP - 75, c.hp);
        assertEquals(0, c.nextBurn);
        c.x++;
        game.step();
        assertEquals(game.tick + 60, c.nextBurn);
        steps(60);
        assertEquals(HP - 130, c.hp);
        assertEquals(HP - 90 - 3 * 75, enemies[0].hp);
    }
}
