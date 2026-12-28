package game;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseZhabychTest {
    private static final int CELL = CELLS.indexOf(new Cell(809, 395));
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n -> new Wave(
            (n == 1 ? EnemyType.NSVI_ZHABYCH : EnemyType.ANDREY).enemy(Element.NONE, n, 1, DefenseBalance.DEFAULT, 1000), 1, 60)));
    private final TowerDefense.Lane lane;

    DefenseZhabychTest() {
        game.join(1, "Host");
        game.reset(1, true);
        game.members.get(1).gold = TRAINING_GOLD;
        game.members.get(1).unlocked.addAll(EnumSet.allOf(Element.class));
        advance(OPENING_TICKS);
        lane = game.lanes[0];
    }

    private void advance(int count) {
        for (int i = 0; i < count; i++) game.step();
    }

    private TowerDefense.Turret build(int cell, String type) {
        game.build(1, game.epoch, 0, cell, type);
        return lane.towers[cell];
    }

    @Test void simultaneousCastsSkipBusyTargetsAndBeamSurvivesDeathButNotSale() {
        var cheap = build(0, "FIRE_BASIC");
        var first = build(CELL, "FIRE_BASIC");
        var second = build(1, "FIRE_BASIC");
        game.upgrade(1, game.epoch, 0, CELL, 1);
        game.upgrade(1, game.epoch, 0, 1, 1);
        advance(1199);
        assertEquals(0, first.beamAt);
        game.step();
        int impact = game.tick + 300;
        assertEquals(impact, first.beamAt);
        assertEquals(impact, second.beamAt);
        assertEquals(0, cheap.beamAt);
        assertEquals(2, game.snapshot("ABCDEF").areas().getFirst().towers().stream()
                .filter(t -> t.beamAt() == impact).count());
        game.upgrade(1, game.epoch, 0, CELL, 2);
        game.sell(1, game.epoch, 0, 1, 2);
        var replacement = build(1, "FIRE_BASIC");
        game.hit(0, lane, 0, Double.MAX_VALUE, Element.FIRE, 1);
        advance(299);
        assertEquals(0, first.disabledUntil);
        first.readyAt = 0;
        game.step();
        assertEquals(impact + 360, first.disabledUntil);
        assertEquals(0, replacement.disabledUntil);
        advance(359);
        assertEquals(0, first.readyAt);
        game.step();
        assertTrue(first.readyAt > game.tick);
        assertEquals(0, first.beamAt);
    }

    @Test void nextCastStartsTwentySecondsAfterMarkAndExcludesPreviousTargets() {
        game.hit(0, lane, 1, Double.MAX_VALUE, Element.FIRE, 1);
        var first = build(0, "FROST_BASIC");
        var second = build(1, "FROST_BASIC");
        var third = build(2, "FROST_BASIC");
        advance(1200);
        assertEquals(game.tick + 300, first.beamAt);
        assertEquals(first.beamAt, second.beamAt);
        advance(1199);
        assertEquals(0, third.beamAt);
        game.step();
        assertEquals(0, first.beamAt);
        assertEquals(0, second.beamAt);
        assertEquals(game.tick + 300, third.beamAt);
    }

    @Test void ghostsInterceptLockedAndNearestShotsFromLaunchUntilTheyLeaveRange() {
        advance(599);
        assertTrue(lane.ghostSlots.isEmpty());
        var tower = build(CELL, "PHYSICAL_BASIC");
        tower.targeting = TowerDefense.Targeting.FIRST;
        tower.locked = lane.enemies[0];
        game.step();
        var ghost = lane.enemies[2];
        assertEquals(ghost.id, game.shots.getLast().target());
        assertSame(lane.enemies[0], tower.locked);
        assertEquals(0, game.members.get(1).damageDealt);
        assertEquals(2, game.frame(true).enemies().stream()
                .filter(e -> e.invulnerable() && e.ghostUntil() == game.tick + 180).count());
        game.target(1, game.epoch, 0, CELL, "NEAREST");
        tower.readyAt = 0;
        game.step();
        assertEquals(ghost.id, game.shots.getLast().target());
        advance(160);
        tower.readyAt = 0;
        game.step();
        assertEquals(lane.enemies[0].id, game.shots.getLast().target());
    }

    @Test void ghostsFlyStraightDespiteControlThenExpireWithoutKillsRewardsOrGoalDamage() {
        advance(600);
        var ghost = lane.enemies[2];
        var goal = ghost.route.getLast();
        double x = ghost.x, y = ghost.y;
        assertEquals(lane.enemies[0].x, x);
        assertEquals(lane.enemies[0].y, y);
        ghost.stun(game.tick);
        ghost.scare(game.tick, 200);
        lane.smokeUntil = game.tick + 200;
        game.hit(0, lane, 2, Double.MAX_VALUE, Element.FIRE, 1);
        game.hit(0, lane, 0, Double.MAX_VALUE, Element.FIRE, 1);
        int gold = game.members.get(1).gold;
        advance(90);
        assertEquals((x + goal.x()) / 2, ghost.x, 1e-8);
        assertEquals((y + goal.y()) / 2, ghost.y, 1e-8);
        advance(89);
        assertEquals(2, lane.ghostSlots.cardinality());
        game.step();
        assertTrue(lane.ghostSlots.isEmpty());
        assertEquals(1, lane.occupiedSlots);
        assertEquals(1, lane.kills);
        assertEquals(gold, game.members.get(1).gold);
        assertEquals(GOAL_HP, lane.hp);
        advance(420);
        assertEquals(1, lane.ghostSlots.cardinality());
    }

    @Test void ghostsAtExitRemainTargetableForThreeSecondsAfterWaveClear() {
        advance(599);
        for (var c : lane.enemies) c.travelTenths = 10_000_000;
        game.step();
        for (int slot = 0; slot < 2; slot++) game.hit(0, lane, slot, Double.MAX_VALUE, Element.FIRE, 1);
        var goal = ROUTES.getFirst().getLast();
        int cell = CELLS.indexOf(new Cell(1772, 395));
        build(cell, "PHYSICAL_BASIC");
        game.step();
        assertTrue(game.spawnAt > game.tick);
        assertEquals(lane.enemies[2].id, game.shots.getLast().target());
        assertEquals(goal.x(), lane.enemies[2].x);
        assertEquals(goal.y(), lane.enemies[2].y);
        advance(179);
        assertEquals(GOAL_HP, lane.hp);
        assertEquals(0, lane.occupiedSlots);
        assertTrue(game.frame(true).enemies().isEmpty());
    }

    @Test void manualWeaponsFollowGhostAndResumeSavedBearing() {
        for (String id : new String[] {"RAILGUN", "HYDROCANNON"}) {
            if (lane.towers[CELL] != null) game.sell(1, game.epoch, 0, CELL, 1);
            advance(599 - (game.tick - OPENING_TICKS) % 600);
            var tower = build(CELL, id);
            game.step();
            Cell cell = CELLS.get(CELL);
            var parent = lane.enemies[0];
            assertEquals(Math.atan2(parent.y - cell.y(), parent.x - cell.x()), tower.streamDirection);
            assertEquals(-Math.PI / 2, tower.direction);
            advance(179);
            tower.readyAt = 0;
            game.step();
            assertEquals(tower.direction, tower.streamDirection);
        }
    }
}
