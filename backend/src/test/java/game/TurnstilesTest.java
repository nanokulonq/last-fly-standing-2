package game;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurnstilesTest {
    private static Engine arena() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(100, 10, 2, 400, 500, 150, 0, 1, 3, .1, 480,
                8, .25, 50, 800, 600, 1, 150, 300, 200, 50, 10, 800, .2, 600, 2.4);
        e.join(1, "Test Fly"); e.start(1);
        e.phase = Engine.Phase.TURNSTILES; e.bruno.defeat(e); e.bruno.hp = 0;
        e.bossCooldown = e.tongueCooldown();
        e.turnstiles.nextSpawn = 1e9;
        return e;
    }

    private static void advance(Engine e, int ticks) { for (int i = 0; i < ticks; i++) e.step(); }

    @Test void openingIsSafeAndBothPostsAndTheCrossbarDamageOnlyOnce() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = 400; p.y = 400;
        e.turnstiles.spawn(e, p.x, p.y, 0, 0, 0);
        e.step(); assertEquals(100, p.hp);
        for (double x : new double[] { -65, 65, 0 }) {
            e.turnstiles.reset(); e.turnstiles.nextSpawn = 1e9;
            double y = x == 0 ? -54 : 0;
            e.turnstiles.spawn(e, p.x - x, p.y - y, 0, 0, 0);
            double before = p.hp;
            advance(e, 3); assertEquals(Engine.round(before - 2.4), p.hp);
        }
    }

    @Test void movingFlySweepsThroughBarsAndDashDoesNotConsumeContact() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = 510; p.y = p.beforeY = 400; p.beforeX = 290;
        Turnstiles.Gate gate = e.turnstiles.spawn(e, 400, 400, 0, 0, 0);
        p.invulnerableUntil = 1;
        e.turnstiles.step(e); assertEquals(100, p.hp); assertEquals(0, gate.hits);
        e.motionTick++;
        e.turnstiles.step(e); assertEquals(97.6, p.hp); assertEquals(1, gate.hits);
        advance(e, 60);
        assertEquals(Math.TAU * 62 / 240, gate.angle, 1e-9);
        advance(e, 178); assertEquals(Math.TAU, gate.angle, 1e-9);
    }

    @Test void turnstilesStartAtConfiguredSpeedAndIntervalAndUseSparseDeltas() {
        Engine e = arena(); e.turnstiles.nextSpawn = Engine.DT;
        e.step(); assertEquals(1, e.turnstiles.size());
        ByteBuffer snapshot = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        int gate = snapshot.limit() - Engine.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - Turnstiles.RECORD_BYTES - 4;
        assertEquals(600, Math.hypot(snapshot.getFloat(gate + 16), snapshot.getFloat(gate + 20)));
        assertEquals(snapshot.limit(), e.frame().length);
        assertEquals(snapshot.limit() - Turnstiles.RECORD_BYTES, e.frame().length);
        advance(e, 11); assertEquals(1, e.turnstiles.size());
        e.step(); assertEquals(2, e.turnstiles.size());
        assertTrue(e.rain.arrows.isEmpty());
    }

    @Test void gateSeenByASnapshotIsRemovedEvenBeforeItsFirstBroadcast() {
        Engine e = arena();
        Turnstiles.Gate gate = e.turnstiles.spawn(e, 2019, 500, 600, 0, 0);
        byte[] snapshot = e.snapshotFrame();
        assertEquals(gate.id, ByteBuffer.wrap(snapshot).order(ByteOrder.LITTLE_ENDIAN).getInt(snapshot.length - Engine.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - Turnstiles.RECORD_BYTES - 4));
        e.step(); assertEquals(0, e.turnstiles.size());
        byte[] delta = e.frame();
        ByteBuffer b = ByteBuffer.wrap(delta).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, b.getInt(delta.length - Engine.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - 8)); assertEquals(gate.id, b.getInt(delta.length - Engine.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - 4));
        assertEquals(delta.length - 4, e.frame().length);
    }

    @Test void fasterTongueAndAbsorptionStayOnTheirSeparateClocks() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        advance(e, 29); assertEquals(Engine.TonguePhase.IDLE, e.tonguePhase);
        e.step(); assertEquals(Engine.TonguePhase.WARNING, e.tonguePhase);
        while (e.tonguePhase != Engine.TonguePhase.IDLE) e.step();
        assertEquals(.5, e.bossCooldown);

        Turnstiles.Gate gate = e.turnstiles.spawn(e, p.x + 65, p.y, 0, 0, 0);
        double hp = p.hp, x = p.x, y = p.y, angle = gate.angle;
        e.damageBoss(Engine.HitBoss.TIMUR, 150, 99, e.bossX, e.bossY, 0, 0);
        assertEquals(Engine.Phase.ABSORPTION, e.phase); assertEquals(0, e.bossHp);
        int motion = e.motionTick;
        e.input(1, e.epoch, 1, 1, 0, 960, 540, true, true);
        e.skill(1, e.epoch, "Q", 960, 540);
        advance(e, 120);
        assertEquals(75, e.bossHp); assertEquals(motion, e.motionTick);
        assertEquals(hp, p.hp); assertEquals(x, p.x); assertEquals(y, p.y);
        assertEquals(0, p.sequence); assertEquals(0, p.kit.qReady); assertEquals(0, p.dashUntil); assertTrue(e.bullets.isEmpty());
        assertTrue(Math.hypot(gate.x-e.bossX, gate.y-e.bossY) < Math.hypot(x+65-e.bossX, y-e.bossY)); assertEquals(angle + Math.PI, gate.angle, 1e-9);
        advance(e, 119); assertEquals(Engine.Phase.ABSORPTION, e.phase);
        e.step(); assertEquals(Engine.Phase.REVIVAL, e.phase); assertEquals(150, e.bossHp);
        assertEquals(0, e.turnstiles.size()); assertEquals(150, e.bruno.hp); assertEquals(960, e.bruno.x);
        advance(e, 179); assertEquals(Engine.Phase.REVIVAL, e.phase);
        e.step(); assertEquals(Engine.Phase.FINAL, e.phase); assertEquals(motion, e.motionTick);
        assertEquals(e.settings.tongueCooldown(), e.bossCooldown);
        e.step(); assertEquals(motion + 1, e.motionTick); assertEquals(Bruno.Phase.WARNING, e.bruno.phase);
        assertEquals(800, e.rain.arrows.getFirst().speed);
        advance(e, 14); assertEquals(1, e.rain.nextId);
        e.step(); assertEquals(2, e.rain.nextId);
    }

    @Test void emptyArenaStillHealsAndRevivesBruno() {
        Engine e = arena();
        e.damageBoss(Engine.HitBoss.TIMUR, 150, 99, e.bossX, e.bossY, 0, 0);
        advance(e, 120); assertEquals(0, e.turnstiles.size()); assertEquals(75, e.bossHp);
        advance(e, 120); assertEquals(Engine.Phase.REVIVAL, e.phase); assertEquals(150, e.bossHp);
    }

    @Test void shotsHitFirstBossAndPassThroughTheDefeatedOneInEitherOrder() {
        for (boolean timurFirst : new boolean[] { true, false }) {
            Engine e = arena(); e.phase = Engine.Phase.FINAL; e.rain.nextSpawn = 1e9;
            e.bossX = 960; e.bossY = 400; e.bossHp = 10;
            e.bruno.x = 960; e.bruno.hp = 10; e.bruno.phase = Bruno.Phase.WARNING;
            double y = timurFirst ? 520 : 100, direction = timurFirst ? -Math.PI / 2 : Math.PI / 2;
            e.spawn(0, 960, y, direction, 30000, 10, 0); e.step();
            assertEquals(Engine.State.PLAYING, e.state);
            assertEquals(timurFirst ? 0 : 10, e.bossHp); assertEquals(timurFirst ? 10 : 0, e.bruno.hp);
            e.spawn(0, 960, y, direction, 30000, 10, 0); e.step();
            assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
            assertEquals(0, e.bossHp); assertEquals(0, e.bruno.hp);
        }
    }
}
