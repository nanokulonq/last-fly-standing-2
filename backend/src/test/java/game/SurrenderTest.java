package game;

import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class SurrenderTest {
    private Engine arena() {
        Engine e = new Engine(List.of(Encounters.TIMUR));
        e.join(1, "Host"); e.join(2, "Guest");
        return e;
    }

    @Test void onlyCurrentHostCanSurrenderARunningMatch() {
        Engine e = arena();
        assertThrows(IllegalArgumentException.class, () -> e.surrender(1));
        assertEquals(Engine.State.LOBBY, e.state);
        EncounterTestSupport.startPlaying(e, 1); e.step();
        assertThrows(IllegalArgumentException.class, () -> e.surrender(2));
        assertEquals(Engine.State.PLAYING, e.state);
        assertTrue(e.statistics.results().isEmpty());
        e.leave(1);
        assertThrows(IllegalArgumentException.class, () -> e.surrender(1));
        e.surrender(2);
        var results = e.statistics.results();
        assertThrows(IllegalArgumentException.class, () -> e.surrender(2));
        assertEquals(results, e.statistics.results());
    }

    @Test void surrenderUsesDefeatCleanupAndFreezesRealStatisticsWithoutKillingPlayers() {
        Engine e = arena(); EncounterTestSupport.startPlaying(e, 1);
        timur(e).rain.nextSpawn = timur(e).bossCooldown = timur(e).kickCooldown = 1e9;
        for (int i = 0; i < 6; i++) e.step();
        e.damageBoss(Engine.HitBoss.TIMUR, 2.5, 1, 960, 540, 0, 0, 1);
        e.spawn(0, 100, 100, 0, 100, 1, 1);
        double hp = e.players.get(1).hp, elapsed = e.elapsed;
        int epoch = e.epoch, wave = e.wave;
        e.surrender(1);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertTrue(e.bullets.isEmpty()); assertFalse(e.waveCleared);
        assertEquals(hp, e.players.get(1).hp);
        assertEquals(elapsed, e.elapsed); assertEquals(epoch, e.epoch); assertEquals(wave, e.wave);
        var results = e.statistics.results();
        assertEquals(2, results.size()); assertEquals(2.5, results.getFirst().damage());
        assertEquals(.1, results.getFirst().survivalSeconds(), 1e-9);
        e.step(); e.snapshotFrame();
        assertEquals(results, e.statistics.results()); assertEquals(elapsed, e.elapsed);
        EncounterTestSupport.startPlaying(e, 1);
        assertEquals(Engine.State.PLAYING, e.state); assertTrue(e.statistics.results().isEmpty());
        assertEquals(1, e.wave); assertEquals(0, e.elapsed);
        e.surrender(1); e.lobby(1);
        assertEquals(Engine.State.LOBBY, e.state); assertTrue(e.statistics.results().isEmpty());
    }

    @Test void deadAndWaitingHostsCanSurrenderDuringCutscenes() {
        Engine e = arena(); EncounterTestSupport.startPlaying(e, 1); e.players.get(1).hp = 0;
        timur(e).bruno.intro(e); e.beginCutscene(false);
        e.surrender(1);
        assertEquals(Engine.State.DEFEAT, e.state);
        EncounterTestSupport.startPlaying(e, 1); e.join(3, "Waiting host");
        e.host = 3;
        assertFalse(e.players.get(3).inRound);
        timur(e).bruno.intro(e); e.beginCutscene(false);
        e.surrender(3);
        assertEquals(Engine.State.DEFEAT, e.state);
        assertEquals(List.of(1, 2), e.statistics.results().stream().map(MatchStatistics.Result::id).toList());
    }

    @Test void commandImmediatelySendsFinalFrameAndIdenticalResultsToEveryPeer() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF"; room.engine = arena();
        Engine e = room.engine; EncounterTestSupport.startPlaying(e, 1); e.step();
        GameServer.Peer host = new GameServer.Peer(), guest = new GameServer.Peer();
        host.id = 1; guest.id = 2; host.room = guest.room = room;
        room.peers.put(1, host); room.peers.put(2, guest);
        List<Object> hostSent = new ArrayList<>(), guestSent = new ArrayList<>();
        var hs = host.output.asFlux().subscribe(hostSent::add);
        var gs = guest.output.asFlux().subscribe(guestSent::add);
        try {
            server.command(guest, "{\"type\":\"surrender\"}");
            assertEquals(Engine.State.PLAYING, e.state); assertTrue(hostSent.isEmpty());
            assertEquals("error", server.json.readTree((String) guestSent.removeFirst()).path("type").asText());
            server.command(host, "{\"type\":\"surrender\"}");
            assertEquals(Engine.State.DEFEAT, e.state);
            assertEquals(2, hostSent.size()); assertEquals(2, guestSent.size());
            assertInstanceOf(byte[].class, hostSent.getFirst());
            assertSame(hostSent.getFirst(), guestSent.getFirst());
            assertEquals(hostSent.getLast(), guestSent.getLast());
            var message = server.json.readTree((String) hostSent.getLast());
            assertEquals("DEFEAT", message.path("state").asText());
            assertEquals(2, message.path("matchResults").size());
        } finally { hs.dispose(); gs.dispose(); }
    }
}
