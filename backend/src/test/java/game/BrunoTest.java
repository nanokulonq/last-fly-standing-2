package game;

import org.junit.jupiter.api.Test;

import static game.Bruno.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class BrunoTest {
    private static Engine arena() {
        Engine e = new Engine();
        e.settings = new Settings(100, 10, 2, 400, 500, 150, 0, 1, 3, .1, 600);
        e.join(1, "First fly"); e.join(2, "Second fly"); e.start(1);
        e.rain.nextSpawn = 1e9;
        return e;
    }

    private static void advance(Engine e, int ticks) {
        for (int i = 0; i < ticks; i++) e.step();
    }

    private static void hit(Engine e, double x, double y, double damage) {
        e.spawn(0, x, y, 0, 0, damage, 0);
        e.step();
    }

    @Test void firstCrossingPausesCombatAndRestoresTimursRemainingHp() {
        Engine e = arena();
        hit(e, e.bossX, e.bossY, 74);
        assertEquals(DORMANT, e.bruno.phase);
        hit(e, e.bossX, e.bossY, 11);
        assertEquals(INTRO, e.bruno.phase);
        assertEquals(65, e.bossHp);
        assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);

        Engine.Player p = e.players.get(1);
        double startX = p.x;
        e.spawn(1, p.x, p.y, 0, 0, 4, 0);
        ArrowRain.Arrow arrow = e.rain.spawn(e, 400, 300, 0, 500);
        double arrowX = arrow.x[0];
        e.input(p.id, e.epoch, 1, 1, 0, 960, 540, true);
        int frozenTick = e.motionTick;
        advance(e, 179);
        assertEquals(INTRO, e.bruno.phase);
        assertEquals(frozenTick, e.motionTick);
        assertEquals(0, p.sequence);
        assertEquals(startX, p.x); assertEquals(100, p.hp);
        assertEquals(0, e.bullets.getFirst().age);
        assertEquals(arrowX, arrow.x[0]);
        e.step();
        assertEquals(APPROACH, e.bruno.phase);
        assertEquals(150, e.bruno.hp);

        hit(e, e.bossX, e.bossY, 500);
        assertEquals(65, e.bossHp);
        assertEquals(150, e.bruno.hp);
        assertTrue(e.bullets.isEmpty(), "Timur destroys a shot while writing");
        assertTrue(arrow.x[0] > arrowX);
        assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        hit(e, e.bruno.x, Bruno.Y, 150);
        assertEquals(OUTRO, e.bruno.phase);
        assertEquals(0, e.bruno.hp);
        assertEquals(Engine.State.PLAYING, e.state);
        advance(e, 179);
        assertEquals(OUTRO, e.bruno.phase);
        assertEquals(65, e.bossHp);
        e.step();
        assertEquals(COMPLETE, e.bruno.phase);
        hit(e, e.bossX, e.bossY, 20);
        assertEquals(COMPLETE, e.bruno.phase);
        assertEquals(45, e.bossHp);
        hit(e, e.bossX, e.bossY, 90);
        assertEquals(Engine.State.VICTORY, e.state);
        e.start(1);
        assertEquals(DORMANT, e.bruno.phase);
        assertEquals(150, e.bruno.hp);
        assertEquals(0, e.motionTick);
    }

    @Test void lethalOpeningHitCannotSkipBrunoAndTheBodyIsPassable() {
        Engine e = arena();
        hit(e, e.bossX, e.bossY, 1000);
        assertEquals(INTRO, e.bruno.phase);
        assertEquals(1, e.bossHp);
        advance(e, 180);
        Engine.Player p = e.players.get(1);
        p.x = e.bruno.x; p.y = Bruno.Y;
        e.input(p.id, e.epoch, 1, 1, 0, 960, 540, false);
        e.step();
        assertTrue(p.x > 160);
        assertEquals(100, p.hp);
    }

    @Test void laserCycleUsesExactDurationsAndIndependentFlyCooldowns() {
        Engine e = arena();
        Engine.Player first = e.players.get(1), second = e.players.get(2);
        first.x = second.x = 960; first.y = second.y = 900;
        hit(e, e.bossX, e.bossY, 75);
        advance(e, 180 + 159);
        assertEquals(APPROACH, e.bruno.phase);
        assertEquals(955, e.bruno.x);
        e.step();
        assertEquals(WARNING, e.bruno.phase);
        assertEquals(960, e.bruno.x);
        assertEquals(first.id, e.bruno.target);
        advance(e, 35);
        assertEquals(WARNING, e.bruno.phase);
        assertEquals(100, first.hp);
        e.step();
        assertEquals(FIRING, e.bruno.phase);
        assertEquals(Math.PI / 2, e.bruno.leftAngle);
        e.step();
        assertTrue(e.bruno.leftAngle < Math.PI / 2);
        assertTrue(e.bruno.rightAngle > Math.PI / 2);
        assertEquals(99, first.hp); assertEquals(99, second.hp);
        advance(e, 29);
        assertEquals(99, first.hp); assertEquals(99, second.hp);
        e.step();
        assertEquals(98, first.hp); assertEquals(98, second.hp);
        advance(e, 149);
        assertEquals(COOLDOWN, e.bruno.phase);
        assertEquals(94, first.hp); assertEquals(94, second.hp);
        advance(e, 159);
        assertEquals(1755, e.bruno.x);
        e.step();
        assertEquals(1760, e.bruno.x);
        e.step();
        assertEquals(1755, e.bruno.x);
        advance(e, 138);
        assertEquals(COOLDOWN, e.bruno.phase);
        e.step();
        assertEquals(APPROACH, e.bruno.phase);
        assertEquals(1060, e.bruno.x);
        advance(e, 20);
        assertEquals(WARNING, e.bruno.phase);
        assertEquals(960, e.bruno.x);

        advance(e, 36 + 180 + 159);
        assertEquals(COOLDOWN, e.bruno.phase);
        assertEquals(165, e.bruno.x);
        e.step();
        assertEquals(160, e.bruno.x);
        e.step();
        assertEquals(165, e.bruno.x);
    }

    @Test void beamSweepsFastCrossingsAndStopsAtEdge() {
        Engine.Player p = new Engine.Player(1, "Fast fly");
        p.beforeX = 700; p.x = 1200; p.beforeY = p.y = 500;
        assertTrue(Bruno.sweptBeam(960, Math.PI / 2, Math.PI / 2, p));
        p.beforeX = p.x = 1050;
        assertTrue(Bruno.sweptBeam(960, .8, 1.9, p));
        p.beforeY = p.y = 20;
        assertFalse(Bruno.sweptBeam(960, Math.PI / 2, Math.PI / 2, p));
        p.beforeX = p.x = 1990; p.beforeY = p.y = Bruno.EYE_Y;
        assertFalse(Bruno.sweptBeam(960, 0, 0, p));
    }
}
