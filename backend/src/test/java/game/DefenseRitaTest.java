package game;

import java.util.EnumSet;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseRitaTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(new Enemy("RITA", "Rita", Element.NONE, 1000, 1, 1, 60), 1, 60)));
    private final TowerDefense.Lane lane;

    DefenseRitaTest() {
        game.join(1, "Host");
        game.reset(1, true);
        game.members.get(1).gold = 10000;
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        advance(OPENING_TICKS);
        lane = game.lanes[0];
    }

    private void advance(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    @Test void throwUsesNearestTowerAfterTenSecondsAndRepeatsThroughWaveChanges() {
        game.build(1, game.epoch, 0, CELL, "FROST_BASIC");
        game.build(1, game.epoch, 0, CELL - 1, "FROST_BASIC");
        lane.towers[CELL].disabledUntil = lane.towers[CELL - 1].disabledUntil = 10000;
        advance(599);
        assertTrue(lane.beer.snapshot().isEmpty());
        game.step();
        var flights = game.snapshot("ABCDEF").areas().getFirst().beer();
        assertEquals(2, flights.size());
        var bottle = flights.getFirst();
        assertEquals(CELL, bottle.cell());
        assertEquals(lane.enemies[0].x, bottle.fromX());
        assertEquals(300, bottle.radius());
        assertEquals(game.tick, bottle.start());
        assertEquals(game.tick + 30, bottle.impact());
        assertEquals(bottle.impact() + 300, bottle.until());
        game.sell(1, game.epoch, 0, CELL, 1);
        advance(29);
        assertFalse(lane.beer.covers(CELL, game.tick));
        game.step();
        assertEquals(1, lane.beer.snapshot().size());
        assertTrue(lane.beer.covers(CELL, game.tick));
        assertTrue(lane.beer.covers(CELL - 1, game.tick));
        assertFalse(lane.beer.covers(CELL - 3, game.tick));
        advance(299);
        assertTrue(lane.beer.covers(CELL, game.tick));
        game.step();
        assertFalse(lane.beer.covers(CELL, game.tick));
        assertTrue(lane.beer.snapshot().isEmpty());
        advance(270);
        assertEquals(2, lane.beer.snapshot().size());
        assertEquals(CELL - 1, lane.beer.snapshot().getFirst().cell());
        lane.eliminate();
        assertTrue(lane.beer.snapshot().isEmpty());
    }

    private TowerDefense.Turret inBeer(String id, boolean miss) {
        var a = lane.enemies[0];
        var b = lane.enemies[1];
        a.x = b.x = CELLS.get(CELL).x();
        a.y = b.y = CELLS.get(CELL).y();
        a.y -= 50;
        b.x += 220;
        a.stunUntil = b.stunUntil = game.tick + 500;
        lane.beer.launch(a, CELL, game.tick);
        advance(30);
        game.build(1, game.epoch, 0, CELL, id);
        game.random = new Random() {
            @Override public int nextInt(int bound) { return 0; }
            @Override public boolean nextBoolean() { return miss; }
        };
        return lane.towers[CELL];
    }

    @Test void randomAimOverridesFirstWithoutReplacingItsLock() {
        var tower = inBeer("FIRE_BASIC", false);
        tower.targeting = TowerDefense.Targeting.FIRST;
        tower.locked = lane.enemies[0];
        game.step();
        assertEquals(lane.enemies[1].id, game.shots.getLast().target());
        assertEquals(1000, lane.enemies[0].hp);
        assertSame(lane.enemies[0], tower.locked);
        advance(320);
        assertEquals(lane.enemies[0].id, game.shots.getLast().target());
    }

    @Test void missConsumesReloadAndSkipsDamageAndSkills() {
        var tower = inBeer("WATER_BASIC", true);
        tower.logicUntil = game.tick + 60;
        game.step();
        assertEquals(-2, game.shots.getLast().target());
        assertEquals(DefenseBalance.DEFAULT.items().logicMultiplier(), game.shots.getLast().logic());
        assertEquals(game.tick + tower.type.reloadTicks(), tower.readyAt);
        assertEquals(1000, lane.enemies[1].hp);
        assertTrue(lane.floods.isEmpty());
        assertEquals(0, game.members.get(1).damageDealt);
    }

    @Test void manualJetRedirectsWithoutChangingSavedAim() {
        var tower = inBeer("HYDROCANNON", false);
        game.step();
        assertEquals(0, game.frame(true).jets().getFirst().direction());
        assertEquals(-Math.PI / 2, tower.direction);
        assertEquals(1000, lane.enemies[0].hp);
        assertTrue(lane.enemies[1].hp < 1000);
        advance(299);
        assertEquals(tower.direction, game.frame(true).jets().getFirst().direction());
    }

    @Test void screamSpeedCombinesWithSmokeAndFear() {
        var rita = lane.enemies[0];
        advance(60);
        double before = rita.distance();
        rita.applyDamage(600, game.tick);
        rita.scare(game.tick, 30);
        lane.smokeUntil = game.tick + 30;
        advance(30);
        double factor = 1 - DefenseBalance.DEFAULT.items().cigarSlow() / 100.0;
        assertEquals(before - .75 * factor, rita.distance(), 1e-8);
        advance(30);
        assertEquals(before - .75 * factor + .75, rita.distance(), 1e-8);
    }

    @Test void screamStartsAtExactlyHalfAndProtectsAgainstLaterHitsOnly() {
        var rita = lane.enemies[0];
        var owner = game.members.get(1);
        rita.applyDamage(499, game.tick, owner);
        assertEquals(0, game.frame(false).enemies().getFirst().screamUntil());
        rita.applyDamage(1, game.tick, owner);
        rita.applyDamage(100, game.tick, owner);
        assertEquals(450, rita.hp);
        assertEquals(550, owner.damageDealt);
        assertEquals(game.tick + 900, game.frame(true).enemies().getFirst().screamUntil());
        rita.slow(game.tick, 1, 30);
        game.step();
        assertEquals(10.5, rita.travelTenths);
        advance(898);
        rita.applyDamage(40, game.tick);
        assertEquals(430, rita.hp);
        game.step();
        assertEquals(10.5 + 899 * 15, rita.travelTenths);
        rita.hp = 510;
        rita.applyDamage(40, game.tick);
        assertEquals(470, rita.hp);
        game.step();
        assertEquals(10.5 + 899 * 15 + 10, rita.travelTenths);
        assertEquals(0, game.frame(true).enemies().getFirst().screamUntil());
    }
}
