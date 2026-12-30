package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.VadimUnit.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseVadimTest {
    private final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(EnemyType.VADIM_UA.enemy(Element.NONE, n, 120, DefenseBalance.DEFAULT, 1.5), 1, 60)));
    private final TowerDefense.Lane lane;

    DefenseVadimTest() {
        game.join(1, "Host");
        game.reset(1, true);
        advance(OPENING_TICKS);
        lane = game.lanes[0];
    }

    private void advance(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    private long count(TowerDefense.VadimUnit unit) {
        return game.frame(true).enemies().stream().filter(e -> e.unit() == unit).count();
    }

    @Test void dronesFlyDirectlyToBothExitsAndExplodeOnce() {
        var parent = lane.enemies[0];
        parent.hp = 1;
        advance(179);
        assertEquals(2, game.frame(false).enemies().size());
        game.step();
        assertEquals(2, count(DRONE));
        var drone = lane.enemies[2];
        assertEquals(parent.maxHp() * .01, drone.hp);
        assertEquals(parent.x, drone.x);
        assertEquals(parent.y, drone.y);
        var goal = parent.route.getLast();
        double dx = goal.x() - drone.x, dy = goal.y() - drone.y;
        double distance = Math.hypot(dx, dy);
        double x = drone.x, y = drone.y;
        advance(60);
        assertEquals(x + dx * 240 / distance, drone.x, 1e-8);
        assertEquals(y + dy * 240 / distance, drone.y, 1e-8);
        advance(119);
        assertEquals(2, count(DRONE));
        game.step();
        assertEquals(4, count(DRONE));
        advance((int) Math.ceil(distance / 4) - 181);
        assertEquals(GOAL_HP, lane.hp);
        game.step();
        assertEquals(GOAL_HP - 2, lane.hp);
        assertEquals(2, game.frame(false).shots().stream().filter(s -> s.burst() > 0).count());
        assertTrue(game.frame(true).shots().isEmpty());
        advance(30);
        assertEquals(GOAL_HP - 2, lane.hp);
        assertEquals(0, lane.kills);
    }

    @Test void lightningInterceptsBothDronesWithoutPayingOrAdvancingTheWave() {
        advance(270);
        var drone = lane.enemies[2];
        var other = lane.enemies[3];
        int cell = 0;
        for (int i = 1; i < CELLS.size(); i++) {
            var a = CELLS.get(i);
            var b = CELLS.get(cell);
            if (Math.hypot(a.x() - drone.x, a.y() - drone.y) < Math.hypot(b.x() - drone.x, b.y() - drone.y))
                cell = i;
        }
        game.build(1, game.epoch, 0, cell, "ELECTRIC_BASIC");
        int gold = game.members.get(1).gold;
        game.step();
        assertEquals(drone.id, game.shots.getFirst().target());
        assertTrue(game.shots.getFirst().links().stream().anyMatch(link -> link.target() == other.id));
        assertEquals(0, count(DRONE));
        assertEquals(2, lane.occupiedSlots);
        assertEquals(0, lane.kills);
        assertEquals(gold, game.members.get(1).gold);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void lightningBouncingFromADronePaysForVadimOncePerDefender(int defenders) {
        game.surrender(1);
        if (defenders == 2) game.join(2, "Ally");
        game.start(1, new DefenseContent(TOWERS, n -> new Wave(
                EnemyType.VADIM_UA.enemy(Element.NONE, n, 120), 1, 60, 5, true)));
        advance(OPENING_TICKS + 210);
        var area = game.lanes[0];
        var boss = area.enemies[0];
        var drone = area.enemies[2];
        boss.hp = 1;
        int cell = CELLS.indexOf(new Cell(1173, 596));
        game.build(1, game.epoch, 0, cell, "ELECTRIC_BASIC");
        int before = game.members.get(1).gold;
        game.step();

        var shots = game.frame(false).shots();
        var strike = shots.stream().filter(s -> s.cell() == cell).findFirst().orElseThrow();
        assertEquals(drone.id, strike.target());
        assertTrue(strike.links().stream().anyMatch(link -> link.target() == boss.id));
        assertEquals(1, area.kills);
        double share = DefenseBalance.DEFAULT.enemyGold() * 5 / defenders;
        var payouts = shots.stream().filter(s -> s.bounty() > 0).toList();
        assertEquals(1, payouts.size());
        assertEquals(boss.id, payouts.getFirst().target());
        assertEquals(share, payouts.getFirst().bounty());
        for (var player : game.snapshot("ABCDEF").players()) {
            assertEquals((player.id() == 1 ? before : START_GOLD) + share, player.gold());
            assertEquals(share, game.members.get(player.id()).goldEarned);
        }
    }

    @Test void dronesLaunchedAtTheExitHitImmediatelyEvenDuringStun() {
        for (var c : lane.enemies) {
            c.travelTenths = 1_000_000;
            c.advance(game.tick);
            c.stunUntil = game.tick + 300;
        }
        advance(179);
        assertEquals(GOAL_HP, lane.hp);
        game.step();
        assertEquals(GOAL_HP - 2, lane.hp);
        assertEquals(0, count(DRONE));
        assertEquals(2, lane.occupiedSlots);
    }

    @Test void denseWavesStayBoundedWhenBothAbilitiesAreDue() {
        game.surrender(1);
        game.start(1, new DefenseContent(TOWERS, n -> new Wave(
                EnemyType.VADIM_UA.enemy(Element.NONE, n, 1), DefenseWaves.MAX_PER_DOOR, 1)));
        advance(OPENING_TICKS + 900);
        var full = game.lanes[0];
        assertEquals(TowerDefense.Lane.CAPACITY, full.occupiedSlots);
        assertEquals(full.occupiedSlots, game.frame(true).enemies().size());
        assertEquals(full.occupiedSlots, full.enemies.length);
        assertEquals(DefenseWaves.MAX_PER_DOOR * 2, full.spawned);
    }

    @Test void eggsRemainOnTheRoadAndHatchAfterParentsDieAcrossPreparation() {
        advance(299);
        assertEquals(0, count(EGG));
        game.step();
        assertEquals(2, count(EGG));
        var egg = lane.enemies[4];
        var parent = lane.enemies[0];
        double x = parent.x, y = parent.y;
        assertEquals(x, egg.x);
        assertEquals(y, egg.y);
        for (int i = 0; i < 2; i++) game.hit(0, lane, i, 1000, Element.FIRE, 1);
        advance(179);
        assertEquals(2, lane.kills);
        assertEquals(2, count(EGG));
        assertFalse(egg.targetable(game.tick));
        game.step();
        assertEquals(2, count(MINI));
        assertEquals(parent.maxHp() * .1, egg.hp);
        assertEquals(x, egg.x, 1e-8);
        assertEquals(y, egg.y, 1e-8);
        assertTrue(egg.targetable(game.tick));
        game.step();
        assertEquals(2, game.snapshot("ABCDEF").wave());
        assertEquals(parent.travelTenths + 20, egg.travelTenths);
        assertEquals(1, egg.wave);
        advance(300);
        assertEquals(2, count(MINI));
        assertEquals(2, count(EGG));
        assertEquals(2, count(DRONE));
    }
}
