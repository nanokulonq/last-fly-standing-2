package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static game.DefenseContent.EnemyType.*;
import static org.junit.jupiter.api.Assertions.*;

class DefenseAbilitiesTest {
    private TowerDefense game;
    private TowerDefense.Lane lane;

    private TowerDefense.Creep spawn(EnemyType model, double speed) {
        game = new TowerDefense(new DefenseContent(TOWERS, n ->
                new Wave(model.enemy(Element.NONE, n, speed), 3, 60)));
        game.join(1, "Host");
        game.reset(1, true);
        advance(OPENING_TICKS);
        lane = game.lanes[0];
        return lane.enemies[0];
    }

    private void advance(int ticks) {
        for (int i = 0; i < ticks; i++) game.step();
    }

    private void burn(TowerDefense.Creep target, double damage) {
        target.nextBurn = target.burnUntil = game.tick + 1;
        target.burnDamage = damage;
        target.burnOwner = 1;
        game.step();
    }

    @Test void gravePausesTravelAndCannotBeHitOrPaidTwice() {
        var k = spawn(KIRILL, 60);
        k.slowUntil = game.tick + 100;
        burn(k, k.hp);
        var grave = game.frame(true).enemies().getFirst();
        assertEquals(0, grave.hp());
        assertFalse(grave.slowed() || grave.burning());
        assertEquals(game.tick + 180, grave.reviveAt());
        assertEquals(0, lane.kills);
        assertTrue(game.shots.isEmpty());
        game.build(1, game.epoch, 0, 0, "WATER_BASIC");
        lane.towers[0].type = new Tower("TEST", "Test", Element.WATER, 1, 10000, 1, 10);
        advance(179);
        assertEquals(grave, game.frame(true).enemies().getFirst());
        assertTrue(game.shots.stream().noneMatch(s -> s.target() == k.id));
        game.step();
        assertEquals(k.type.hp(), k.hp);
        assertEquals(grave.y(), k.y);
        burn(k, k.hp);
        assertEquals(grave.y() + 1, k.y, 1e-8);
        assertNull(lane.enemies[0]);
        assertEquals(1, lane.kills);
        assertEquals(20, game.shots.stream().mapToDouble(TowerDefense.Shot::bounty).sum());
    }

    @Test void graveAtExitDoesNotAttackAndRevivalStartsANewAttackInterval() {
        var k = spawn(KIRILL, 1_000_000);
        game.step();
        lane.nextPairAt = game.tick + 300;
        lane.enemies[1].stunUntil = game.tick + 300;
        burn(k, k.hp);
        advance(180);
        assertEquals(game.tick + 60, k.attackAt);
        assertEquals(GOAL_HP, lane.hp);
    }

    @Test void vladBlocksHitsForThreeSecondsThenWaitsTenMoreEvenAcrossWaves() {
        var v = spawn(VLAD, 10);
        advance(598);
        burn(v, 1);
        assertEquals(74, v.hp);
        burn(v, 100);
        assertTrue(game.frame(true).enemies().getFirst().invulnerable());
        assertFalse(game.frame(true).enemies().get(2).invulnerable());
        advance(178);
        burn(v, 100);
        assertEquals(74, v.hp);
        burn(v, 1);
        assertEquals(73, v.hp);
        advance(598);
        burn(v, 1);
        assertEquals(72, v.hp);
        burn(v, 100);
        assertEquals(2, game.wave);
        assertEquals(72, v.hp);
    }

    @Test void gothRegeneratesFractionallyWhileStunnedAndStopsAtMaximum() {
        var g = spawn(GOTH, 80);
        burn(g, 10);
        g.stunUntil = game.tick + 200;
        advance(60);
        assertEquals(65 + 75 * .07, g.hp, 1e-9);
        advance(60);
        assertEquals(75, g.hp);
    }

    @Test void rewindUsesExactPostCombatSampleAndPreservesRouteProgressAcrossTurns() {
        var a = spawn(ALEXANDER, 120);
        advance(899);
        burn(a, 15);
        double x = a.x, y = a.y;
        game.step();
        double nextX = a.x, nextY = a.y;
        a.stunUntil = game.tick + 45;
        advance(297);
        burn(a, 52);
        assertEquals(8, a.hp);
        double before = a.y;
        burn(a, .5);
        var rewind = game.frame(true).enemies().getFirst().rewind();
        assertEquals(game.tick, rewind.tick());
        assertNotEquals(y, before);
        assertEquals(60, a.hp);
        assertEquals(x, a.x);
        assertEquals(y, a.y);
        game.step();
        assertEquals(nextX, a.x);
        assertEquals(nextY, a.y);
        advance(1197);
        burn(a, 53);
        assertEquals(7, a.hp);
        burn(a, 100);
        assertEquals(60, a.hp);
        assertEquals(0, lane.kills);
    }

    @Test void rewindStaysReadyUntilTheHistoricalHealthIsStrictlyHigher() {
        var a = spawn(ALEXANDER, 20);
        advance(899);
        burn(a, 70);
        advance(2);
        double returnY = a.y;
        advance(297);
        double before = a.y;
        game.step(); // Cooldown ends with 5 HP both now and five seconds ago.
        assertNull(game.frame(true).enemies().getFirst().rewind());
        assertTrue(a.y > before);
        a.hp = 7; // A heal makes the previous sample worse.
        burn(a, 1);
        assertEquals(6, a.hp);
        assertNull(game.frame(true).enemies().getFirst().rewind());
        burn(a, 2);
        assertEquals(5, a.hp);
        assertEquals(returnY, a.y);
        assertEquals(game.tick, game.frame(true).enemies().getFirst().rewind().tick());
    }

    @Test void lethalHitDuringInitialCooldownKillsAlexander() {
        var a = spawn(ALEXANDER, 60);
        advance(1198);
        burn(a, 100);
        assertNull(lane.enemies[0]);
        assertEquals(0, lane.kills); // The shared wave has already timed out.
        assertEquals(20, game.shots.getLast().bounty());
    }

    @Test void lowHealthAtCooldownExpiryRewindsAlexanderAwayFromGoalBeforeAnAttack() {
        double distance = DefenseMap.ROUTES.getFirst().getLast().distance();
        var a = spawn(ALEXANDER, distance / 19);
        advance(900);
        double y = a.y;
        advance(298);
        burn(a, 70);
        assertTrue(a.attackAt > 0);
        assertEquals(5, a.hp);
        game.step();
        assertEquals(0, a.attackAt);
        assertEquals(y, a.y);
        assertEquals(75, a.hp);
    }

    @Test void mentorHealsWithinOneTileUsingEachRecipientsOwnMaximum() {
        var m = spawn(MENTOR, 120);
        advance(120);
        var near = lane.enemies[2];
        var edge = lane.enemies[4];
        var far = lane.enemies[1];
        var timur = new TowerDefense.Creep(TIMUR.enemy(Element.NONE, 1, 120), game.tick - 1,
                near.route, 6, 1, 20);
        timur.travelTenths = near.travelTenths;
        lane.enemies[3] = timur;
        timur.hp = near.hp = 70;
        edge.hp = far.hp = 10;
        burn(m, m.hp);
        assertEquals(75, near.hp);
        assertEquals(100, timur.hp);
        assertEquals(25, edge.hp);
        assertEquals(10, far.hp);
        assertEquals(DefenseMap.TILE, game.frame(false).shots().getFirst().healRadius());
        assertTrue(game.frame(true).shots().isEmpty());
    }
}
