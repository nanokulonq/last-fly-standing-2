package game;

import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class BossBattleTest {
    private Engine arena(String boss) {
        Engine e = new Engine();
        e.join(1, "Host"); e.join(2, "Guest");
        e.selectMatch(1, "BOSS", boss); EncounterTestSupport.startPlaying(e, 1);
        return e;
    }

    private void finalPhase(Engine e) {
        if (e.encounter instanceof TimurEncounter fight) {
            fight.phase = TimurEncounter.Phase.FINAL;
            fight.bruno.defeat(e); fight.bruno.hp = 0;
        } else if (e.encounter instanceof MentorEncounter m) { m.phase = MentorEncounter.Phase.FINAL; m.assistantHp = 0; }
        else if (e.encounter instanceof KirillEncounter) kirill(e).phase = Kirill.Phase.FINALE;
    }

    @Test void selectionIsAtomicHostOnlyAndLockedOutsideLobby() {
        Engine e = new Engine(); e.join(1, "Host"); e.join(2, "Guest");
        assertEquals(Engine.MatchMode.WAVES, e.mode);
        assertThrows(IllegalArgumentException.class, () -> e.selectMatch(2, "BOSS", "KIRILL"));
        assertThrows(IllegalArgumentException.class, () -> e.selectMatch(1, "INVALID", "KIRILL"));
        assertThrows(IllegalArgumentException.class, () -> e.selectMatch(1, "BOSS", "BRUNO"));
        assertEquals(Engine.MatchMode.WAVES, e.mode); assertEquals("TIMUR", e.selectedBoss);
        e.selectMatch(1, "BOSS", "KIRILL"); EncounterTestSupport.startPlaying(e, 1);
        assertEquals("KIRILL", e.encounter.id());
        assertThrows(IllegalArgumentException.class, () -> e.selectMatch(1, "WAVES", "TIMUR"));
        e.surrender(1);
        assertThrows(IllegalArgumentException.class, () -> e.selectMatch(1, "WAVES", "TIMUR"));
        e.lobby(1); e.leave(1);
        e.selectMatch(2, "WAVES", "TIMUR"); EncounterTestSupport.startPlaying(e, 2);
        assertEquals(Engine.MatchMode.WAVES, e.mode);
    }

    @Test void bothBossesFinishWithFrozenStatisticsAndNoNextWave() {
        for (String boss : List.of("TIMUR", "KIRILL", "MENTOR")) {
            Engine e = arena(boss);
            assertEquals(boss, e.encounter.id());
            assertEquals(1, e.wave); assertEquals(e.bossMaxHp(), e.body().hp);
            e.step(); e.join(3, "Waiting"); finalPhase(e);
            e.body().hp = 2.5;
            e.spawn(0, 100, 100, 0, 100, 1, 1);
            int epoch = e.epoch; double elapsed = e.elapsed;
            e.damageBoss(e.primaryBoss(), 999, 12, 960, 540, 0, 0, 1);
            e.checkWaveClear();
            assertEquals(Engine.State.VICTORY, e.state);
            assertFalse(e.waveCleared); assertTrue(e.bullets.isEmpty()); assertEquals(0, e.projectileCount());
            var results = e.statistics.results();
            assertEquals(List.of(1, 2), results.stream().map(MatchStatistics.Result::id).toList());
            assertEquals(2.5, results.getFirst().damage());
            assertEquals(Engine.DT, results.getFirst().survivalSeconds(), 1e-9);
            assertEquals(Engine.State.VICTORY.ordinal(), java.nio.ByteBuffer.wrap(e.frame()).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(8));
            e.step(); e.join(4, "Results guest");
            assertEquals(results, e.statistics.results()); assertEquals(epoch, e.epoch);
            assertEquals(1, e.wave); assertEquals(elapsed, e.elapsed);
            EncounterTestSupport.startPlaying(e, 1);
            assertEquals(boss, e.encounter.id()); assertEquals(0, e.elapsed);
            assertTrue(e.statistics.results().isEmpty()); assertTrue(e.players.get(3).alive());
        }
    }

    @Test void intermediateDeathsDoNotWinAndEliminationTakesPriority() {
        Engine timur = arena("TIMUR");
        timur.body().hp = 0; timur(timur).phase = TimurEncounter.Phase.ABSORPTION;
        timur.checkWaveClear(); assertEquals(Engine.State.PLAYING, timur.state);
        finalPhase(timur); timur(timur).bruno.hp = 1;
        timur.checkWaveClear(); assertEquals(Engine.State.PLAYING, timur.state);
        Engine kirill = arena("KIRILL");
        kirill.body().hp = 0; kirill(kirill).phase = Kirill.Phase.TRANSFORMATION;
        kirill.checkWaveClear(); assertEquals(Engine.State.PLAYING, kirill.state);
        for (Engine e : List.of(timur, kirill)) {
            finalPhase(e); e.players.values().forEach(p -> p.hp = 0);
            e.checkWaveClear(); assertEquals(Engine.State.DEFEAT, e.state);
            assertEquals(2, e.statistics.results().size());
        }
    }

    @Test void instantVictoryBroadcastsFinalImpactBeforeIdenticalResults() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        Engine e = room.engine; e.join(1, "Host"); e.join(2, "Guest");
        List<Object> hostMessages = new ArrayList<>(), guestMessages = new ArrayList<>();
        GameServer.Peer host = new GameServer.Peer(); host.id = 1; host.room = room;
        GameServer.Peer guest = new GameServer.Peer(); guest.id = 2; guest.room = room;
        room.peers.put(1, host); room.peers.put(2, guest);
        var hostSub = host.output.asFlux().subscribe(hostMessages::add);
        var guestSub = guest.output.asFlux().subscribe(guestMessages::add);
        try {
            server.command(guest, "{\"type\":\"match\",\"mode\":\"BOSS\",\"boss\":\"KIRILL\"}");
            assertEquals("error", server.json.readTree((String)guestMessages.getLast()).path("type").asText());
            server.command(host, "{\"type\":\"match\",\"mode\":\"BOSS\",\"boss\":\"KIRILL\"}");
            var selection = server.json.readTree((String)hostMessages.getLast());
            assertEquals("BOSS", selection.path("mode").asText()); assertEquals("KIRILL", selection.path("selectedBoss").asText());
            e.selectClass(1, "CRYO"); EncounterTestSupport.startPlaying(e, 1); finalPhase(e);
            e.body().hp = 9.3; e.targets.primary().effects.stacks = 10;
            hostMessages.clear(); guestMessages.clear();
            String cast = "{\"type\":\"skill\",\"epoch\":" + e.epoch + ",\"slot\":\"E\",\"x\":960,\"y\":540}";
            server.command(host, cast);
            assertEquals(Engine.State.VICTORY, e.state); assertEquals(2, hostMessages.size());
            assertArrayEquals((byte[])hostMessages.getFirst(), (byte[])guestMessages.getFirst());
            assertEquals(hostMessages.getLast(), guestMessages.getLast());
            var result = server.json.readTree((String)hostMessages.getLast());
            assertEquals("VICTORY", result.path("state").asText());
            assertEquals(9.3, result.path("matchResults").get(0).path("damage").asDouble());
            server.command(host, cast); assertEquals(2, hostMessages.size());
        } finally { hostSub.dispose(); guestSub.dispose(); }
    }
}
