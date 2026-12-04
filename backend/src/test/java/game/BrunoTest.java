package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;

import static game.Bruno.Phase.*;
import static org.junit.jupiter.api.Assertions.*;

class BrunoTest {
    private static Engine arena() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(100, 10, 2, 400, 500, 150, 0, 1, 3, .1, 600);
        e.join(1, "First fly"); e.join(2, "Second fly"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = e.pickups.nextHeart = e.pickups.nextUpgrade = 1e9;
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
        double remainingHp = e.bossMaxHp() / 2 - 10;
        hit(e, e.body().x, e.body().y, e.bossMaxHp() / 2 - 1);
        assertEquals(DORMANT, timur(e).bruno.phase);
        hit(e, e.body().x, e.body().y, 11);
        assertEquals(INTRO, timur(e).bruno.phase);
        assertEquals(remainingHp, e.body().hp);
        assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);

        Engine.Player p = e.players.get(1);
        double startX = p.x;
        e.spawn(1, p.x, p.y, 0, 0, 4, 0);
        ArrowRain.Arrow arrow = timur(e).rain.spawn(e, 400, 300, 0, 500);
        double arrowX = arrow.x[0];
        e.input(p.id, e.epoch, 1, 1, 0, 960, 540, true);
        int frozenTick = e.motionTick;
        advance(e, 179);
        assertEquals(INTRO, timur(e).bruno.phase);
        assertEquals(frozenTick, e.motionTick);
        assertEquals(0, p.sequence);
        assertEquals(startX, p.x); assertEquals(100, p.hp);
        assertEquals(0, e.bullets.getFirst().age);
        assertEquals(arrowX, arrow.x[0]);
        e.step();
        assertEquals(APPROACH, timur(e).bruno.phase);
        assertEquals(e.combat().brunoHp(), timur(e).bruno.hp);

        hit(e, e.body().x, e.body().y, 500);
        assertEquals(remainingHp, e.body().hp);
        assertEquals(e.combat().brunoHp(), timur(e).bruno.hp);
        assertTrue(e.bullets.isEmpty(), "Timur destroys a shot while writing");
        assertTrue(arrow.x[0] > arrowX);
        assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        hit(e, timur(e).bruno.x, timur(e).bruno.y, e.combat().brunoHp());
        assertEquals(OUTRO, timur(e).bruno.phase);
        assertEquals(0, timur(e).bruno.hp);
        assertEquals(Engine.State.PLAYING, e.state);
        assertTrue(timur(e).rain.arrows.isEmpty()); assertTrue(e.bullets.isEmpty());
        advance(e, 239);
        assertEquals(OUTRO, timur(e).bruno.phase);
        assertEquals(remainingHp, e.body().hp);
        e.step();
        assertEquals(COMPLETE, timur(e).bruno.phase);
        hit(e, e.body().x, e.body().y, 20);
        assertEquals(COMPLETE, timur(e).bruno.phase);
        assertEquals(remainingHp - 20, e.body().hp);
        hit(e, e.body().x, e.body().y, e.bossMaxHp());
        assertEquals(TimurEncounter.Phase.ABSORPTION, timur(e).phase);
        assertEquals(Engine.State.PLAYING, e.state);
        advance(e, 240 + 180);
        hit(e, timur(e).bruno.x, timur(e).bruno.y, e.combat().brunoHp());
        hit(e, e.body().x, e.body().y, e.bossMaxHp());
        assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
        chooseUpgrades(e); e.step(); finishCountdown(e);
        assertEquals(DORMANT, timur(e).bruno.phase);
        assertEquals(e.combat().brunoHp(), timur(e).bruno.hp);
        assertEquals(0, e.motionTick);
    }

    @Test void lethalOpeningHitCannotSkipBrunoAndTheBodyIsPassable() {
        Engine e = arena();
        hit(e, e.body().x, e.body().y, 1000);
        assertEquals(INTRO, timur(e).bruno.phase);
        assertEquals(1, e.body().hp);
        advance(e, 180);
        Engine.Player p = e.players.get(1);
        p.x = timur(e).bruno.x; p.y = timur(e).bruno.y;
        e.input(p.id, e.epoch, 1, 1, 0, 960, 540, false);
        e.step();
        assertTrue(p.x > 160);
        assertEquals(100, p.hp);
    }

    @Test void laserCycleUsesExactDurationsAndIndependentFlyCooldowns() {
        Engine e = arena();
        timur(e).bruno.spinIn = Integer.MAX_VALUE; // Isolate the ordinary salvo's own timing.
        Engine.Player first = e.players.get(1), second = e.players.get(2);
        first.x = second.x = ArenaBounds.CENTER_X; first.y = second.y = 900;
        hit(e, e.body().x, e.body().y, e.bossMaxHp() / 2);
        advance(e, 180);
        assertEquals(APPROACH, timur(e).bruno.phase);
        timur(e).bruno.x = ArenaBounds.CENTER_X;
        e.step();
        assertEquals(WARNING, timur(e).bruno.phase);
        assertEquals(first.id, timur(e).bruno.target);
        advance(e, 35);
        assertEquals(WARNING, timur(e).bruno.phase);
        assertEquals(100, first.hp);
        e.step();
        assertEquals(FIRING, timur(e).bruno.phase);
        assertEquals(Math.atan2(900 - timur(e).bruno.eyeY(), Bruno.EYE_X), timur(e).bruno.leftAngle);
        assertEquals(99, first.hp); assertEquals(99, second.hp);
        e.step();
        assertTrue(timur(e).bruno.leftAngle < Math.PI / 2);
        assertTrue(timur(e).bruno.rightAngle > Math.PI / 2);
        assertEquals(99, first.hp); assertEquals(99, second.hp);
        advance(e, 28);
        assertEquals(99, first.hp); assertEquals(99, second.hp);
        e.step();
        assertEquals(98, first.hp); assertEquals(98, second.hp);
        advance(e, 150);
        assertEquals(COOLDOWN, timur(e).bruno.phase);
        assertEquals(94, first.hp); assertEquals(94, second.hp);
        double fromY = timur(e).bruno.y;
        first.y = second.y = 1300;
        advance(e, 119);
        assertEquals(COOLDOWN, timur(e).bruno.phase);
        assertTrue(timur(e).bruno.y <= 1300);
        assertTrue(timur(e).bruno.y > fromY);
        e.step();
        assertEquals(WARNING, timur(e).bruno.phase);
        assertEquals(first.id, timur(e).bruno.target);
    }

    @Test void bothLivesPursueTheNearestLivingFlyAcrossTheArenaAndStayInsideWalls() {
        for (boolean finale : new boolean[] { false, true }) {
            Engine e = arena(); Bruno b = timur(e).bruno;
            if (finale) { timur(e).phase = TimurEncounter.Phase.FINAL; e.body().hp = 0; }
            b.phase = COOLDOWN; b.started = e.tick; b.x = 2800; b.y = 1500;
            Engine.Player first = e.players.get(1), second = e.players.get(2);
            first.x = 3100; first.y = 1900; second.x = 500; second.y = 500;
            e.step();
            assertEquals(2803, b.x, 1e-8); assertEquals(1504, b.y, 1e-8);
            second.x = b.x - 3; second.y = b.y - 4;
            e.step();
            assertEquals(second.x, b.x, 1e-8); assertEquals(second.y, b.y, 1e-8);
            second.hp = 0;
            e.step(); assertTrue(b.x > second.x && b.y > second.y);
            first.x = first.y = 20; b.x = b.y = 71;
            for (int i = 0; i < 30; i++) e.step();
            assertTrue(b.x >= 199 * 180.0 / 512); assertTrue(b.y >= 148 * 180.0 / 512);
            first.x = ArenaBounds.WIDTH - 20; first.y = ArenaBounds.HEIGHT - 20;
            b.x = ArenaBounds.WIDTH - 71; b.y = ArenaBounds.HEIGHT - 53;
            for (int i = 0; i < 30; i++) e.step();
            assertTrue(b.x <= ArenaBounds.WIDTH - 199 * 180.0 / 512);
            assertTrue(b.y <= ArenaBounds.HEIGHT - 148 * 180.0 / 512);
        }
    }

    @Test void movingHexagonAndCombatTargetUseTheCurrentVerticalPosition() {
        Engine e = arena(); Bruno b = timur(e).bruno;
        b.phase = COOLDOWN; b.x = 3000; b.y = 1600;
        assertEquals(1600, e.targets.get(Engine.HitBoss.BRUNO).y());
        assertTrue(Double.isFinite(b.entry(3000, 1700, 3000, 1700, 3000, 1800)));
        assertEquals(Double.POSITIVE_INFINITY, b.entry(3000, Bruno.Y, 3000, Bruno.Y, 3000, 1600));
        hit(e, b.x, b.y, 10); assertEquals(e.combat().brunoHp() - 10, b.hp);
    }

    @Test void introAndRevivalSpawnAboveTimursCurrentPositionWithArenaClearance() {
        Engine e = arena(); Bruno b = timur(e).bruno;
        e.body().x = 2900; e.body().y = 1700;
        b.intro(e); assertEquals(2900, b.x); assertEquals(1520, b.y);
        e.body().x = 800; e.body().y = 1300;
        b.revive(e); assertEquals(800, b.x); assertEquals(1120, b.y);
        assertEquals(REVIVING, b.phase); assertEquals(e.combat().brunoHp(), b.hp);
        e.body().x = 60; e.body().y = 110;
        b.intro(e); assertEquals(199 * 180.0 / 512, b.x); assertEquals(148 * 180.0 / 512, b.y);
        e.body().x = ArenaBounds.WIDTH - 60;
        b.revive(e); assertEquals(ArenaBounds.WIDTH - 199 * 180.0 / 512, b.x);
    }

    @Test void beamSweepsFastCrossingsAndStopsAtEdge() {
        Engine.Player p = new Engine.Player(1, "Fast fly");
        p.beforeX = 700; p.x = 1200; p.beforeY = p.y = 500;
        assertTrue(Bruno.sweptBeam(960, Bruno.EYE_Y, Math.PI / 2, Math.PI / 2, p));
        p.beforeX = p.x = 1050;
        assertTrue(Bruno.sweptBeam(960, Bruno.EYE_Y, .8, 1.9, p));
        p.beforeY = p.y = 20;
        assertFalse(Bruno.sweptBeam(960, Bruno.EYE_Y, Math.PI / 2, Math.PI / 2, p));
        p.beforeX = p.x = ArenaBounds.WIDTH + 70; p.beforeY = p.y = Bruno.EYE_Y;
        assertFalse(Bruno.sweptBeam(960, Bruno.EYE_Y, 0, 0, p));
    }

    @Test void warningTracksThenLocksTheExactPointAndBothEyesStartThere() {
        Engine e = arena(); Engine.Player p = e.players.get(1), other = e.players.get(2);
        timur(e).bruno.phase = APPROACH; timur(e).bruno.x = ArenaBounds.CENTER_X; timur(e).bruno.y = 1400;
        p.x = ArenaBounds.CENTER_X + 390; p.y = 600; other.x = 100; other.y = 1000;
        e.step(); int started = e.tick;
        assertEquals(WARNING, timur(e).bruno.phase); assertEquals(1, timur(e).bruno.target);
        e.input(1, e.epoch, 1, 1, 0, 100, 600, false);
        advance(e, 25);
        assertFalse(timur(e).bruno.strikeLocked); assertEquals(p.x, timur(e).bruno.strikeX, 1e-8);
        e.step();
        assertTrue(timur(e).bruno.strikeLocked);
        assertEquals(ArenaBounds.CENTER_X + 390 + 400 * .42, timur(e).bruno.strikeX, 1e-8);
        double locked = timur(e).bruno.strikeX;
        advance(e, 9); assertEquals(WARNING, timur(e).bruno.phase); assertEquals(locked, timur(e).bruno.strikeX);
        e.step(); assertEquals(started + 36, e.tick); assertEquals(FIRING, timur(e).bruno.phase);
        assertTrue(p.x > locked + 60);
        double left = Math.atan2(600 - timur(e).bruno.eyeY(), locked - (timur(e).bruno.x - Bruno.EYE_X));
        double right = Math.atan2(600 - timur(e).bruno.eyeY(), locked - (timur(e).bruno.x + Bruno.EYE_X));
        assertEquals(left, timur(e).bruno.leftAngle); assertEquals(right, timur(e).bruno.rightAngle);
        e.step(); assertTrue(timur(e).bruno.leftAngle > left); assertTrue(timur(e).bruno.rightAngle > right);
        double distance = Math.hypot(p.x - (timur(e).bruno.x - Bruno.EYE_X), p.y - timur(e).bruno.eyeY());
        assertEquals(300 * Engine.DT / distance, timur(e).bruno.leftAngle - left, 1e-8);
    }

    @Test void openingBeamsDoNotSweepFromDownwardAndCanDamageImmediately() {
        Engine e = arena(); Engine.Player target = e.players.get(1), below = e.players.get(2);
        target.x = ArenaBounds.CENTER_X + 540; target.y = 190; below.x = ArenaBounds.CENTER_X; below.y = 1000;
        timur(e).bruno.phase = APPROACH; timur(e).bruno.x = ArenaBounds.CENTER_X; e.step();
        advance(e, 36);
        assertEquals(FIRING, timur(e).bruno.phase);
        assertEquals(99, target.hp); assertEquals(100, below.hp);
        assertTrue(timur(e).bruno.leftAngle < .1); assertTrue(timur(e).bruno.rightAngle < .1);
    }

    @Test void lostTargetKeepsItsLastPointAndDoesNotRetargetOrTurn() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = ArenaBounds.CENTER_X + 540; p.y = 190; e.players.get(2).y = 1000;
        timur(e).bruno.phase = APPROACH; timur(e).bruno.x = ArenaBounds.CENTER_X; e.step(); advance(e, 10);
        double locked = timur(e).bruno.strikeX;
        e.leave(1); e.step(); assertTrue(timur(e).bruno.strikeLocked);
        advance(e, 25); assertEquals(FIRING, timur(e).bruno.phase);
        assertEquals(1, timur(e).bruno.target); assertEquals(locked, timur(e).bruno.strikeX);
        double left = timur(e).bruno.leftAngle; e.step(); assertEquals(left, timur(e).bruno.leftAngle);
        e.state = Engine.State.VICTORY; EncounterTestSupport.startPlaying(e, 2);
        assertFalse(timur(e).bruno.strikeLocked); assertEquals(0, timur(e).bruno.target);
    }
}
