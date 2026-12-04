package game;

import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class MusicPlaybackTest {
    private final List<MusicPlayback.Track> tracks = List.of(new MusicPlayback.Track("a.mp3", 10), new MusicPlayback.Track("nested/b.ogg", 10), new MusicPlayback.Track("c.wav", 10));

    @Test void sharedClockCyclesWithoutRepeatsAndIgnoresSimulationTime() {
        var music = new MusicPlayback(tracks, new Random(7));
        music.start(0);
        var selected = new ArrayList<String>();
        for (int i = 0; i < 12; i++) {
            music.update(true, i * 10_000_000_000L);
            var state = music.snapshot(i * 10_000_000_000L + 3_000_000_000L);
            selected.add(state.track()); assertEquals(i + 1, state.serial()); assertEquals(3, state.position());
            if (i > 0) assertNotEquals(selected.get(i - 1), state.track());
        }
        for (int i = 0; i < 12; i += 3) assertEquals(Set.of("a.mp3", "nested/b.ogg", "c.wav"), new HashSet<>(selected.subList(i, i + 3)));
        assertFalse(music.update(true, 115_000_000_000L));
        assertTrue(music.update(false, 116_000_000_000L)); assertNull(music.snapshot(116_000_000_000L));
        music.start(117_000_000_000L); assertEquals(0, music.snapshot(117_000_000_000L).position());
        assertNotEquals(selected.getLast(), music.snapshot(117_000_000_000L).track());
    }

    @Test void emptyAndSingleTrackPlaylistsAndLongSuspensionsRemainBounded() {
        var empty = new MusicPlayback(List.of(), new Random()); empty.start(0);
        assertFalse(empty.update(true, Long.MAX_VALUE)); assertNull(empty.snapshot(0));
        var only = new MusicPlayback(List.of(tracks.getFirst()), new Random()); only.start(0);
        assertTrue(only.update(true, Long.MAX_VALUE));
        assertEquals(2, only.snapshot(Long.MAX_VALUE).serial()); assertEquals(0, only.snapshot(Long.MAX_VALUE).position());
        only.start(Long.MAX_VALUE); assertEquals(3, only.snapshot(Long.MAX_VALUE).serial());
    }

    @Test void roomPeersLateJoinAndPongReceiveAuthoritativeMusicAndResultsClearIt() throws Exception {
        var server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var room = new GameServer.Room(); room.code = "ABCDEF"; room.music = new MusicPlayback(tracks, new Random(1)); server.rooms.put(room.code, room);
        var host = peer(1); var guest = peer(2);
        room.engine.join(1, host.auth.username, 1); room.peers.put(1, host); host.room = room;
        var hostMessages = new ArrayList<String>(); var guestMessages = new ArrayList<String>();
        var h = host.output.asFlux().subscribe(v -> { if (v instanceof String s) hostMessages.add(s); });
        var g = guest.output.asFlux().subscribe(v -> { if (v instanceof String s) guestMessages.add(s); });
        try {
            server.command(host, "{\"type\":\"start\"}");
            var first = server.json.readTree(hostMessages.getLast()).path("music"); assertFalse(first.isNull());
            server.command(guest, "{\"type\":\"join\",\"code\":\"ABCDEF\"}");
            var a = server.json.readTree(hostMessages.getLast()).path("music"); var b = server.json.readTree(guestMessages.getLast()).path("music");
            assertEquals(a, b); assertEquals(first.path("track"), b.path("track")); assertEquals(first.path("serial"), b.path("serial"));
            server.command(guest, "{\"type\":\"ping\",\"time\":123}");
            var pong = server.json.readTree(guestMessages.getLast()); assertEquals("pong", pong.path("type").asText());
            assertEquals(a.path("track"), pong.path("music").path("track"));
            server.command(host, "{\"type\":\"surrender\"}"); assertTrue(server.json.readTree(hostMessages.getLast()).path("music").isNull());
            server.command(host, "{\"type\":\"start\"}");
            var restarted = server.json.readTree(hostMessages.getLast()).path("music");
            assertTrue(restarted.path("serial").asLong() > first.path("serial").asLong()); assertNotEquals(first.path("track"), restarted.path("track"));
        } finally { h.dispose(); g.dispose(); }
    }
    private GameServer.Peer peer(int id) {
        var peer = new GameServer.Peer(); peer.id = id;
        peer.auth = new AuthSession("test", "csrf", id, "Player" + id, "user", Long.MAX_VALUE); return peer;
    }
}
