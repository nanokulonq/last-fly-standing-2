package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseNikonTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("NIKON", "Nikon", Element.NONE, 1000, 1, 1, 60), 4, 1)));
    private TowerDefense.Lane lane;

    private void advance(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    private TowerDefense.Turret start(DefenseClass fly) {
        game.join(1, "Host");
        game.chooseClass(1, fly.name());
        game.reset(1, true);
        advance(OPENING_TICKS + 4);
        lane = game.lanes[0];
        game.build(1, game.epoch, 0, CELL, fly.element.name() + "_BASIC");
        return lane.towers[CELL];
    }

    private void lethalBurn(int slot, double distance) {
        var enemy = lane.enemies[slot];
        enemy.x = CELLS.get(CELL).x() + distance;
        enemy.y = CELLS.get(CELL).y();
        enemy.stunUntil = enemy.nextBurn = enemy.burnUntil = game.tick + 1;
        enemy.burnDamage = enemy.hp;
        enemy.burnOwner = 1;
    }

    @Test void radiusIsInclusiveAndLastStackRefreshesTheWholeEffect() {
        var tower = start(DefenseClass.VOLT);
        tower.readyAt = game.tick + 1000;
        double due = tower.readyAt;
        lethalBurn(0, 500);
        lethalBurn(2, 500.01);
        game.step();
        assertEquals(.8, tower.power());
        advance(239);
        lethalBurn(4, 0);
        game.step();
        var saved = game.snapshot("ABCDEF").areas().getFirst().towers().getFirst().weakness();
        assertEquals(2, saved.stacks());
        assertEquals(.64, saved.factor(), 1e-12);
        assertEquals(game.tick + 300, saved.until());
        advance(299);
        assertEquals(saved, tower.weakness);
        game.dirty = false;
        game.step();
        assertTrue(game.dirty);
        assertNull(tower.weakness);
        assertEquals(1, tower.power());
        assertEquals(due + 240 * .2 + 300 * .36, tower.readyAt, 1e-7);
        game.step();
        assertEquals(due + 156, tower.readyAt, 1e-7);
    }

    @Test void pulseReachesDisabledNeighborsButNotDistantTowers() {
        var tower = start(DefenseClass.VOLT);
        game.members.get(1).gold = 1000;
        game.build(1, game.epoch, 0, CELL - 1, "ELECTRIC_BASIC");
        game.build(1, game.epoch, 0, CELLS.size() - 1, "ELECTRIC_BASIC");
        var neighbor = lane.towers[CELL - 1];
        neighbor.disabledUntil = game.tick + 180;
        lethalBurn(0, 0);
        game.step();
        assertEquals(.8, tower.power());
        assertEquals(tower.weakness, neighbor.weakness);
        assertEquals(1, lane.towers[CELLS.size() - 1].power());
        lane.eliminate();
        assertNull(tower.weakness);
        assertNull(neighbor.weakness);
    }

    @Test void secondaryKillsDoNotReduceTheirOwnShotAndEveryLaterHitUsesTheStacks() {
        var tower = start(DefenseClass.VOLT);
        lane.enemies[2].hp = lane.enemies[4].hp = 1;
        game.step();
        assertEquals(950, lane.enemies[0].hp);
        assertEquals(2, lane.kills);
        assertEquals(.64, tower.power(), 1e-12);
        advance(187);
        assertEquals(950, lane.enemies[0].hp);
        game.step();
        // The unstunned fourth arrival overtakes the original target.
        assertEquals(968, lane.enemies[6].hp, 1e-8);
        assertEquals(940.4, lane.enemies[0].hp, 1e-8);
    }

    @Test void floodKeepsLaunchDamageAndOnlyTheNextShotSlowsDown() {
        var tower = start(DefenseClass.AQUARIUS);
        lane.enemies[0].hp = 1;
        game.step();
        assertEquals(.8, tower.power());
        advance(30);
        assertEquals(982.5, lane.enemies[2].hp);
        advance(44);
        assertEquals(982.5, lane.enemies[2].hp);
        game.step();
        assertEquals(954.5, lane.enemies[2].hp);
        advance(30);
        assertEquals(940.5, lane.enemies[2].hp);
    }

    @Test void weaknessReducesBurnDamageSurvivesUpgradeAndClearsOnSale() {
        var tower = start(DefenseClass.PYROMANCER);
        lethalBurn(6, 10);
        game.step();
        assertEquals(992, lane.enemies[0].hp);
        advance(24);
        assertEquals(984, lane.enemies[0].hp);
        assertEquals(2.4, lane.enemies[0].burnDamage, 1e-8);
        game.members.get(1).gold = 2000;
        game.upgrade(1, game.epoch, 0, CELL, 1);
        assertEquals(.8, tower.power());
        game.sell(1, game.epoch, 0, CELL, 2);
        game.build(1, game.epoch, 0, CELL, "FIRE_BASIC");
        assertNull(lane.towers[CELL].weakness);
    }
}
