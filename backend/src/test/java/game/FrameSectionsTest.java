package game;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static game.EncounterTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FrameSectionsTest {
    static ByteBuffer section(byte[] bytes, int id) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(FrameSections.MAGIC, b.getInt()); assertEquals(2, b.getInt());
        int count = b.getInt();
        for (int i = 0; i < count; i++) {
            int kind = b.getInt(), length = b.getInt(); assertEquals(1, b.getInt());
            assertTrue(length >= 0 && length <= b.remaining());
            if (kind == id) return b.slice(b.position(), length).order(ByteOrder.LITTLE_ENDIAN);
            b.position(b.position() + length);
        }
        fail("Missing section " + id); return null;
    }
    @Test void payloadsAndWireIdsAreIdenticalForBothEncountersAndSnapshotsDoNotConsumeDeltas() {
        for (var definition : Encounters.ALL) {
            Engine e = new Engine(List.of(definition)); e.join(1, "Host"); e.selectClass(1, "VOLT"); EncounterTestSupport.startPlaying(e, 1);
            e.spawn(0, 100, 100, 0, 100, 1, 0);
            ((Volt)e.players.get(1).kit).blinkSerial = 4;
            if (definition == Encounters.TIMUR) {
                timur(e).rain.spawn(e, 100, 100, 0, 60);
                timur(e).turnstiles.spawn(e, 100, 100, 60, 0, 0);
                timur(e).bruno.y = 1700;
                ByteBuffer position = section(e.snapshotFrame(true), FrameSections.BRUNO_POSITION);
                assertEquals(Bruno.POSITION_FRAME_BYTES, position.remaining());
                assertEquals(FrameSections.BRUNO_POSITION, position.getInt()); assertEquals(1700, position.getFloat());
            }
            assertArrayEquals(e.snapshotFrame(), FrameSections.legacy(e.snapshotFrame(true)));
            assertArrayEquals(e.snapshotFrame(), FrameSections.legacy(e.snapshotFrame(true)));
            byte[] delta = e.frame(true);
            assertEquals(1, section(delta, FrameSections.CORE).getInt(140));
            if (definition == Encounters.TIMUR) assertEquals(1, section(delta, FrameSections.FLIGHT).getInt(12));
            else { int id = definition == Encounters.KIRILL ? FrameSections.KIRILL : FrameSections.MENTOR; assertEquals(id, section(delta, id).getInt()); }
            assertEquals(0, section(e.frame(true), FrameSections.CORE).getInt(140));
            e.finish(Engine.State.DEFEAT); EncounterTestSupport.startPlaying(e, 1);
            assertEquals(0, section(e.snapshotFrame(true), FrameSections.CORE).getInt(140));
        }
    }
    @Test void mixedPeersReceiveTheSameOnceOnlyDeltaAndLateJoinDoesNotConsumePlayerHits() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        room.engine = new Engine(List.of(Encounters.TIMUR));
        Engine e = room.engine; e.join(1, "Host"); EncounterTestSupport.startPlaying(e, 1); e.frame();
        e.spawn(0, 100, 100, 0, 100, 1, 0); Classes.hurt(e, e.players.get(1), 1);
        List<Object> old = new ArrayList<>(), modern = new ArrayList<>();
        GameServer.Peer a = new GameServer.Peer(), b = new GameServer.Peer();
        a.id = 1; b.id = 2; b.binaryVersion = 2; a.room = b.room = room;
        room.peers.put(1, a); room.peers.put(2, b);
        var first = a.output.asFlux().subscribe(old::add);
        var second = b.output.asFlux().subscribe(modern::add);
        try {
            assertEquals(0, section(e.snapshotFrame(true), FrameSections.HITS).getInt(4));
            server.sendFrame(room);
            assertArrayEquals((byte[])old.getFirst(), FrameSections.legacy((byte[])modern.getFirst()));
            assertEquals(1, section((byte[])modern.getFirst(), FrameSections.HITS).getInt(4));
            server.sendFrame(room);
            assertEquals(0, section((byte[])modern.getLast(), FrameSections.HITS).getInt(4));
            assertEquals(0, section((byte[])modern.getLast(), FrameSections.CORE).getInt(140));
        } finally { first.dispose(); second.dispose(); }
    }
    @Test void negotiationAcceptsOldClientsAndRejectsUnsupportedVersionsBeforeJoining() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        for (String version : List.of("0", "3", "2.5", "\"2\"", "4294967298")) {
            GameServer.Peer peer = new GameServer.Peer(); peer.id = 1;
            peer.auth = new AuthSession("test", "csrf", peer.id, "Host", "user", Long.MAX_VALUE);
            server.command(peer, "{\"type\":\"create\",\"name\":\"Host\",\"binaryVersion\":" + version + "}");
            assertNull(peer.room);
        }
        for (String version : List.of("", ",\"binaryVersion\":2")) {
            GameServer.Peer peer = new GameServer.Peer(); peer.id = server.ids.incrementAndGet();
            peer.auth = new AuthSession("test", "csrf", peer.id, "Host", "user", Long.MAX_VALUE);
            server.command(peer, "{\"type\":\"create\",\"name\":\"Host\"" + version + "}");
            assertNotNull(peer.room); assertEquals(version.isEmpty() ? 1 : 2, peer.binaryVersion);
        }
    }
}
