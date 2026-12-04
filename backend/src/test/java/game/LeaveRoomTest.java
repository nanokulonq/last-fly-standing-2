package game;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class LeaveRoomTest {
    @Test void explicitLeaveReleasesRoomAndLoadoutBeforeAcknowledgementAndClose() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var room = new GameServer.Room(); room.code = "ABCDEF"; server.rooms.put(room.code, room);
        var host = member(server, room, 1); var guest = member(server, room, 2);
        var sent = new ArrayList<Object>(); var sub = host.output.asFlux().subscribe(value -> {
            assertNull(host.room); assertFalse(host.auth.inRoom); sent.add(value);
        });
        try {
            server.command(host, "{\"type\":\"leave\",\"id\":2}");
            assertEquals("left", server.json.readTree((String)sent.getFirst()).path("type").asText());
            assertFalse(server.peers.containsKey(1)); assertTrue(host.closed);
            assertEquals(2, room.engine.host); assertEquals(1, room.peers.size()); assertTrue(guest.auth.inRoom);
            assertFalse(room.engine.players.containsKey(1)); assertTrue(server.rooms.containsKey(room.code));
            server.command(guest, "{\"type\":\"leave\"}");
            assertTrue(server.rooms.isEmpty()); assertTrue(server.peers.isEmpty()); assertFalse(guest.auth.inRoom);
            server.disconnect(host); server.disconnect(guest); assertTrue(server.rooms.isEmpty());
        } finally { sub.dispose(); }
    }
    @Test void lastLivingParticipantLeavingFinishesAndPersistsMatchOnce() throws Exception {
        var batches = new ArrayList<List<MatchStatistics.AccountResult>>();
        var e = new Engine(batches::add);
        GameServer server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var room = new GameServer.Room(e); room.code = "ABCDEF"; server.rooms.put(room.code, room);
        var host = member(server, room, 1); EncounterTestSupport.startPlaying(e, 1);
        server.command(host, "{\"type\":\"leave\"}"); server.disconnect(host);
        assertEquals(Engine.State.DEFEAT, e.state); assertEquals(1, batches.size()); assertEquals(1, batches.getFirst().getFirst().deaths());
        assertTrue(server.rooms.isEmpty()); assertFalse(host.auth.inRoom);
    }
    private GameServer.Peer member(GameServer server, GameServer.Room room, int id) {
        var p = new GameServer.Peer(); p.id = id; p.room = room;
        p.auth = new AuthSession("test", "csrf", id, "Player" + id, "user", Long.MAX_VALUE); p.auth.inRoom = true;
        room.engine.join(id, p.auth.username, id); room.peers.put(id, p); server.peers.put(id, p); return p;
    }
}
