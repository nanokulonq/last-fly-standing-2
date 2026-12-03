package game;

import static game.EncounterTestSupport.*;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class WaveBroadcastTest {
    @Test void ignoredSkillsAfterAnInstantClearDoNotRebroadcastOrFillTheOutgoingQueue() throws Exception {
        GameServer server = new GameServer();
        server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        room.engine = new Engine(List.of(Encounters.TIMUR));
        Engine e = room.engine;
        e.join(1, "Host"); e.selectClass(1, "CRYO"); EncounterTestSupport.startPlaying(e, 1);
        timur(e).phase = TimurEncounter.Phase.FINAL; timur(e).bruno.defeat(e); timur(e).bruno.hp = 0;
        e.body().hp = 9.3; e.targets.primary().effects.stacks = 10;
        GameServer.Peer peer = new GameServer.Peer(); peer.id = 1; peer.room = room;
        room.peers.put(1, peer);
        List<Object> sent = new ArrayList<>();
        var subscription = peer.output.asFlux().subscribe(sent::add);
        try {
            String skill = "{\"type\":\"skill\",\"epoch\":" + e.epoch + ",\"slot\":\"E\",\"x\":960,\"y\":540}";
            server.command(peer, skill);
            assertTrue(e.waveCleared);
            assertEquals(2, sent.size());
            assertInstanceOf(byte[].class, sent.getFirst());
            assertEquals(1, server.json.readTree((String) sent.getLast()).path("wave").asInt());
            for (int i = 0; i < 100; i++) server.command(peer, skill);
            assertEquals(2, sent.size(), "Only the clearing cast sends its final frame and room state");
            assertFalse(peer.closed);
            e.step();
            assertEquals(1, e.wave); chooseUpgrades(e); e.step(); finishCountdown(e); assertEquals(2, e.wave);
        } finally { subscription.dispose(); }
    }
}
