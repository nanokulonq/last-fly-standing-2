package game;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class StartCountdownTest {
    @Test void allModesAndEncountersFreezeUntilVisibleZeroFinishes() {
        for (Engine.MatchMode mode : Engine.MatchMode.values()) for (var definition : Encounters.ALL) {
            Engine e = new Engine(List.of(definition));
            e.join(1, "Host"); e.selectClass(1, "VOLT");
            e.selectMatch(1, mode.name(), definition.id()); e.start(1);
            var p = e.players.get(1);
            double x = p.x, y = p.y, bossX = e.body().x, bossY = e.body().y;
            byte[] snapshot = e.snapshotFrame();
            for (int digit = 3; digit >= 0; digit--) {
                assertEquals(digit, e.startCountdown());
                for (int i = 0; i < 60; i++) {
                    e.input(1, e.epoch, i + 1, 1, 0, 0, 0, true, true);
                    e.skill(1, e.epoch, "Q", 0, 0); e.skill(1, e.epoch, "E", 0, 0);
                    e.step();
                    assertEquals(0, e.tick); assertEquals(0, e.motionTick); assertEquals(0, e.elapsed);
                    assertEquals(x, p.x); assertEquals(y, p.y);
                    assertEquals(bossX, e.body().x); assertEquals(bossY, e.body().y);
                    assertEquals(0, p.sequence); assertFalse(p.fire); assertFalse(p.dashRequested);
                    assertEquals(0, p.kit.qReady); assertEquals(0, p.kit.eReady);
                    assertEquals(0, e.projectileCount());
                    assertArrayEquals(snapshot, e.snapshotFrame());
                }
            }
            assertEquals(-1, e.startCountdown());
            e.step(); assertEquals(1, e.tick); assertEquals(1, e.motionTick);
            assertEquals(x, p.x); assertEquals(y, p.y, "Paused inputs must not accumulate");
            e.input(1, e.epoch, 61, 1, 0, 0, 0, true);
            e.step(); assertTrue(p.x > x); assertTrue(e.projectileCount() > 0);
            e.surrender(1);
            assertEquals(2 * Engine.DT, e.statistics.results().getFirst().survivalSeconds(), 1e-9);
        }
    }

    @Test void newWaveFreezesRecoveredSquadForOnlyOneAndZero() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Host"); e.join(2, "Ally"); startPlaying(e, 1);
        e.step(); double elapsed = e.elapsed;
        e.players.get(2).hp = 0;
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.body().hp = 0; e.checkWaveClear(); e.frame();
        for (int i = 0; i < 300; i++) e.step();
        assertEquals(-1, e.startCountdown()); assertEquals(1, e.wave);
        chooseUpgrades(e); e.step();
        assertEquals(2, e.wave); assertEquals(1, e.startCountdown());
        assertTrue(e.players.get(2).alive());
        for (int digit = 1; digit >= 0; digit--) {
            assertEquals(digit, e.startCountdown());
            for (int i = 0; i < 60; i++) {
                e.input(1, e.epoch, i + 1, 1, 0, 0, 0, true, true); e.step();
                assertEquals(0, e.tick); assertEquals(0, e.motionTick); assertEquals(elapsed, e.elapsed);
                assertEquals(0, e.players.get(1).sequence);
            }
        }
        assertEquals(-1, e.startCountdown()); e.step();
        assertEquals(1, e.tick); assertEquals(elapsed + Engine.DT, e.elapsed);
        e.surrender(1);
        assertEquals(2 * Engine.DT, e.statistics.results().getFirst().survivalSeconds(), 1e-9);
        assertEquals(2 * Engine.DT, e.statistics.results().get(1).survivalSeconds(), 1e-9);
    }

    @Test void surrenderDisconnectLateJoinAndRestartKeepOrdinaryLifecycle() {
        Engine e = new Engine(); e.join(1, "Host"); e.join(2, "Ally"); e.start(1);
        for (int i = 0; i < 80; i++) e.step();
        e.join(3, "Spectator"); assertFalse(e.players.get(3).inRound);
        e.leave(1); assertEquals(2, e.host); assertEquals(2, e.startCountdown());
        e.surrender(2); assertEquals(-1, e.startCountdown());
        assertTrue(e.statistics.results().stream().allMatch(r -> r.survivalSeconds() == 0));
        e.start(2); assertEquals(3, e.startCountdown()); assertTrue(e.players.get(3).inRound);
        e.leave(2); e.leave(3); assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(-1, e.startCountdown());
    }

    @Test void startSendsArenaImmediatelyThenOnlyChangedCountdownValues() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        room.engine.join(1, "Host"); server.rooms.put(room.code, room);
        GameServer.Peer host = new GameServer.Peer(); host.id = 1; host.room = room;
        room.peers.put(1, host);
        List<Object> sent = new ArrayList<>();
        var sub = host.output.asFlux().subscribe(sent::add);
        try {
            server.command(host, "{\"type\":\"start\"}");
            assertEquals(2, sent.size());
            assertEquals(3, server.json.readTree((String) sent.getFirst()).path("startCountdown").asInt());
            assertInstanceOf(byte[].class, sent.get(1));
            for (int i = 0; i < Engine.START_COUNTDOWN_TICKS; i++) {
                server.accumulator = Engine.DT; server.lastTick = System.nanoTime(); server.pulse();
            }
            assertEquals(6, sent.size());
            for (int i = 2; i < 6; i++)
                assertEquals(4 - i, server.json.readTree((String) sent.get(i)).path("startCountdown").asInt());
            assertEquals(0, room.engine.tick); assertFalse(host.closed);
        } finally { sub.dispose(); }
    }
}
