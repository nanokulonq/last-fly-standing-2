package game;

import static game.EncounterTestSupport.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TurnstilesTest {
    private static Engine arena() {
        Engine e = new Engine(java.util.List.of(Encounters.TIMUR));
        e.settings = new Settings(100, 10, 2, 400, 500, 150, 0, 1, 3, .1, 480,
                8, .25, 50, 800, 600, 1, 150, 300, 200, 50, 10, 800, .2, 600, 2.4);
        e.join(1, "Test Fly"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).phase = TimurEncounter.Phase.TURNSTILES; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        timur(e).bossCooldown = timur(e).tongueCooldown(e);
        timur(e).turnstiles.nextSpawn = 1e9;
        return e;
    }

    private static void advance(Engine e, int ticks) { for (int i = 0; i < ticks; i++) e.step(); }

    @Test void openingIsSafeAndBothPostsAndTheCrossbarDamageOnlyOnce() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = 400; p.y = 400;
        timur(e).turnstiles.spawn(e, p.x, p.y, 0, 0, 0);
        e.step(); assertEquals(100, p.hp);
        for (double x : new double[] { -65, 65, 0 }) {
            timur(e).turnstiles.reset(); timur(e).turnstiles.nextSpawn = 1e9;
            double y = x == 0 ? -54 : 0;
            timur(e).turnstiles.spawn(e, p.x - x, p.y - y, 0, 0, 0);
            double before = p.hp;
            advance(e, 3); assertEquals(Engine.round(before - 1), p.hp);
        }
    }

    @Test void movingFlySweepsThroughBarsAndDashDoesNotConsumeContact() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        p.x = 510; p.y = p.beforeY = 400; p.beforeX = 290;
        Turnstiles.Gate gate = timur(e).turnstiles.spawn(e, 400, 400, 0, 0, 0);
        p.invulnerableUntil = 1;
        timur(e).turnstiles.step(e); assertEquals(100, p.hp); assertEquals(0, gate.hits);
        e.motionTick++;
        timur(e).turnstiles.step(e); assertEquals(99, p.hp); assertEquals(1, gate.hits);
        advance(e, 60);
        assertEquals(Math.TAU * 62 / 240, gate.angle, 1e-9);
        advance(e, 178); assertEquals(Math.TAU, gate.angle, 1e-9);
    }
    @Test void oneGateRemembersEveryHitInAFullRoom() {
        Engine e = arena();
        for (int id = 2; id <= Engine.MAX_PLAYERS; id++) {
            var p = e.join(id, "Fly " + id); p.inRound = true; p.hp = 100;
        }
        for (var p : e.players.values()) { p.x = p.beforeX = 400; p.y = p.beforeY = 400; }
        var gate = timur(e).turnstiles.spawn(e, 400, 454, 0, 0, 0);
        advance(e, 3);
        assertEquals(Engine.MAX_PLAYERS, gate.hits);
        for (var p : e.players.values()) assertEquals(99, p.hp);
    }

    @Test void turnstilesStartAtFixedSpeedAndIntervalAndUseSparseDeltas() {
        Engine e = arena(); timur(e).turnstiles.nextSpawn = Engine.DT;
        e.step(); assertEquals(1, timur(e).turnstiles.size());
        ByteBuffer snapshot = ByteBuffer.wrap(e.snapshotFrame()).order(ByteOrder.LITTLE_ENDIAN);
        int gate = snapshot.limit() - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - Turnstiles.RECORD_BYTES - 4;
        assertEquals(450, Math.hypot(snapshot.getFloat(gate + 16), snapshot.getFloat(gate + 20)));
        assertEquals(snapshot.limit(), e.frame().length);
        assertEquals(snapshot.limit() - Turnstiles.RECORD_BYTES, e.frame().length);
        advance(e, 38); assertEquals(1, timur(e).turnstiles.size());
        e.step(); assertEquals(2, timur(e).turnstiles.size());
        assertTrue(timur(e).rain.arrows.isEmpty());
    }

    @Test void gateSeenByASnapshotIsRemovedEvenBeforeItsFirstBroadcast() {
        Engine e = arena();
        Turnstiles.Gate gate = timur(e).turnstiles.spawn(e, ArenaBounds.WIDTH + 99, 500, 600, 0, 0);
        byte[] snapshot = e.snapshotFrame();
        assertEquals(gate.id, ByteBuffer.wrap(snapshot).order(ByteOrder.LITTLE_ENDIAN).getInt(snapshot.length - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - Turnstiles.RECORD_BYTES - 4));
        e.step(); assertEquals(0, timur(e).turnstiles.size());
        byte[] delta = e.frame();
        ByteBuffer b = ByteBuffer.wrap(delta).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(1, b.getInt(delta.length - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - 8)); assertEquals(gate.id, b.getInt(delta.length - TimurEncounter.KICK_FRAME_BYTES - Engine.PLAYER_HIT_HEADER_BYTES - TimurEncounter.ATTACK_FRAME_BYTES - 4));
        assertEquals(delta.length - 4, e.frame().length);
    }

    @Test void configuredTongueAndAbsorptionStayOnTheirSeparateClocks() {
        Engine e = arena(); Engine.Player p = e.players.get(1);
        advance(e, KirillSettings.ticks(e.settings.tongueCooldown()) - 1); assertEquals(TimurEncounter.TonguePhase.IDLE, timur(e).tonguePhase);
        e.step(); assertEquals(TimurEncounter.TonguePhase.WARNING, timur(e).tonguePhase);
        while (timur(e).tonguePhase != TimurEncounter.TonguePhase.IDLE) e.step();
        assertEquals(e.settings.tongueCooldown(), timur(e).bossCooldown);

        Turnstiles.Gate gate = timur(e).turnstiles.spawn(e, p.x + 65, p.y, 0, 0, 0);
        double hp = p.hp, x = p.x, y = p.y, angle = gate.angle;
        e.damageBoss(Engine.HitBoss.TIMUR, 150, 99, e.body().x, e.body().y, 0, 0);
        assertEquals(TimurEncounter.Phase.ABSORPTION, timur(e).phase); assertEquals(0, e.body().hp);
        int motion = e.motionTick;
        e.input(1, e.epoch, 1, 1, 0, 960, 540, true, true);
        e.skill(1, e.epoch, "Q", 960, 540);
        advance(e, 120);
        assertEquals(75, e.body().hp); assertEquals(motion, e.motionTick);
        assertEquals(hp, p.hp); assertEquals(x, p.x); assertEquals(y, p.y);
        assertEquals(0, p.sequence); assertEquals(0, p.kit.qReady); assertEquals(0, p.dashUntil); assertTrue(e.bullets.isEmpty());
        assertTrue(Math.hypot(gate.x-e.body().x, gate.y-e.body().y) < Math.hypot(x+65-e.body().x, y-e.body().y)); assertEquals(angle + Math.PI, gate.angle, 1e-9);
        advance(e, 119); assertEquals(TimurEncounter.Phase.ABSORPTION, timur(e).phase);
        e.step(); assertEquals(TimurEncounter.Phase.REVIVAL, timur(e).phase); assertEquals(150, e.body().hp);
        assertEquals(0, timur(e).turnstiles.size()); assertEquals(150, timur(e).bruno.hp); assertEquals(ArenaBounds.CENTER_X, timur(e).bruno.x);
        advance(e, 179); assertEquals(TimurEncounter.Phase.REVIVAL, timur(e).phase);
        e.step(); assertEquals(TimurEncounter.Phase.FINAL, timur(e).phase); assertEquals(motion, e.motionTick);
        assertEquals(e.settings.tongueCooldown(), timur(e).bossCooldown);
        e.step(); assertEquals(motion + 1, e.motionTick); assertEquals(Bruno.Phase.WARNING, timur(e).bruno.phase);
        assertEquals(800, timur(e).rain.arrows.getFirst().speed);
        advance(e, 14); assertEquals(1, timur(e).rain.nextId);
        e.step(); assertEquals(2, timur(e).rain.nextId);
    }

    @Test void emptyArenaStillHealsAndRevivesBruno() {
        Engine e = arena();
        e.damageBoss(Engine.HitBoss.TIMUR, 150, 99, e.body().x, e.body().y, 0, 0);
        advance(e, 120); assertEquals(0, timur(e).turnstiles.size()); assertEquals(75, e.body().hp);
        advance(e, 120); assertEquals(TimurEncounter.Phase.REVIVAL, timur(e).phase); assertEquals(150, e.body().hp);
    }

    @Test void shotsHitFirstBossAndPassThroughTheDefeatedOneInEitherOrder() {
        for (boolean timurFirst : new boolean[] { true, false }) {
            Engine e = arena(); timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).rain.nextSpawn = 1e9;
            e.body().x = 960; e.body().y = 400; e.body().hp = 10;
            timur(e).bruno.x = 960; timur(e).bruno.hp = 10; timur(e).bruno.phase = Bruno.Phase.WARNING;
            double y = timurFirst ? 520 : 100, direction = timurFirst ? -Math.PI / 2 : Math.PI / 2;
            e.spawn(0, 960, y, direction, 30000, 10, 0); e.step();
            assertEquals(Engine.State.PLAYING, e.state);
            assertEquals(timurFirst ? 0 : 10, e.body().hp); assertEquals(timurFirst ? 10 : 0, timur(e).bruno.hp);
            e.spawn(0, 960, y, direction, 30000, 10, 0); e.step();
            assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.waveCleared);
            assertEquals(0, e.body().hp); assertEquals(0, timur(e).bruno.hp);
        }
    }
}
