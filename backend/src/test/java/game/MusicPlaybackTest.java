package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class MusicPlaybackTest {
    private static final long SECOND = 1_000_000_000L;
    private final List<MusicPlayback.Track> tracks = List.of(new MusicPlayback.Track("a.mp3", 10), new MusicPlayback.Track("nested/b.ogg", 10), new MusicPlayback.Track("c.wav", 10));

    @Test void sharedClockCyclesWithoutRepeatsAndIgnoresSimulationTime() {
        var music = new MusicPlayback(tracks, new Random(7));
        var selected = new ArrayList<String>();
        for (int i = 0; i < 12; i++) {
            music.update("MENTOR", 1, i * 10_000_000_000L);
            var state = music.snapshot(i * 10_000_000_000L + 3_000_000_000L);
            selected.add(state.track()); assertEquals(i + 1, state.serial()); assertEquals(3, state.position());
            if (i > 0) assertNotEquals(selected.get(i - 1), state.track());
        }
        for (int i = 0; i < 12; i += 3) assertEquals(Set.of("a.mp3", "nested/b.ogg", "c.wav"), new HashSet<>(selected.subList(i, i + 3)));
        assertFalse(music.update("MENTOR", 1, 115 * SECOND));
        assertTrue(music.stop()); assertNull(music.snapshot(116 * SECOND));
        music.update("MENTOR", 2, 117 * SECOND); assertEquals(0, music.snapshot(117 * SECOND).position());
        assertNotEquals(selected.getLast(), music.snapshot(117_000_000_000L).track());
    }

    @Test void emptyAndSingleTrackPlaylistsAndLongSuspensionsRemainBounded() {
        var empty = new MusicPlayback(List.of(), new Random());
        assertFalse(empty.update("MENTOR", 1, Long.MAX_VALUE)); assertNull(empty.snapshot(0));
        var only = new MusicPlayback(List.of(tracks.getFirst()), new Random()); only.update("MENTOR", 1, 0);
        assertTrue(only.update("MENTOR", 1, Long.MAX_VALUE));
        assertEquals(2, only.snapshot(Long.MAX_VALUE).serial()); assertEquals(0, only.snapshot(Long.MAX_VALUE).position());
        only.update("VLAD", 2, Long.MAX_VALUE); assertEquals(3, only.snapshot(Long.MAX_VALUE).serial());
    }

    @Test void bossPrefixesReserveThemesAndStartOneLoopPerWave() {
        var themes = Map.of("MENTOR", "bosses/Mentor-theme.ogg", "VLAD", "VladTheme.mp3",
                "TIMUR", "timur.wav", "KIRILL", "bosses/Zhukov phase 1.flac");
        var catalog = themes.values().stream().map(id -> new MusicPlayback.Track(id, 4)).toList();
        var music = new MusicPlayback(catalog, new Random(7));
        int epoch = 0;
        for (var entry : themes.entrySet()) {
            long now = ++epoch * 30 * SECOND;
            assertTrue(music.update(entry.getKey(), epoch, now));
            assertEquals(new MusicPlayback.State(entry.getValue(), epoch, 0, true), music.snapshot(now));
            assertFalse(music.update(entry.getKey(), epoch, now + 21 * SECOND));
            assertEquals(new MusicPlayback.State(entry.getValue(), epoch, 21, true), music.snapshot(now + 21 * SECOND));
        }
        var timurOnly = new MusicPlayback(List.of(new MusicPlayback.Track("timur.wav", 4)), new Random(1));
        timurOnly.update("TIMUR", 1, 0);
        assertTrue(timurOnly.update("KIRILL", 2, SECOND));
        assertNull(timurOnly.snapshot(SECOND));
    }

    @Test void everyWaveReselectsMusicAndFallbackNeverUsesAnotherBossTheme() {
        var catalog = new ArrayList<>(tracks);
        catalog.add(new MusicPlayback.Track("timur.wav", 4));
        var music = new MusicPlayback(catalog, new Random(7));
        music.update("MENTOR", 1, 0);
        var mentor = music.snapshot(0);
        assertTrue(music.update("VLAD", 2, SECOND));
        var vlad = music.snapshot(SECOND);
        assertNotEquals(mentor.track(), vlad.track());
        assertEquals(0, vlad.position());
        assertFalse(vlad.loop());
        music.update("TIMUR", 3, 2 * SECOND);
        assertEquals(new MusicPlayback.State("timur.wav", 3, 0, true), music.snapshot(2 * SECOND));
        music.update("KIRILL", 4, 3 * SECOND);
        var kirill = music.snapshot(3 * SECOND);
        assertTrue(tracks.stream().anyMatch(track -> track.id().equals(kirill.track())));
        assertEquals(new MusicPlayback.State(kirill.track(), 4, 0, false), kirill);
    }

    @Test void roomChangesMusicWhenTheNextWaveStartsAfterUpgrades() throws Exception {
        var server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var room = new GameServer.Room(); room.code = "ABCDEF"; room.music = new MusicPlayback(tracks, new Random(1)); server.rooms.put(room.code, room);
        var host = peer(1);
        var player = room.engine.join(1, host.auth.username, 1); room.peers.put(1, host); host.room = room;
        var messages = new ArrayList<String>();
        var subscription = host.output.asFlux().subscribe(v -> { if (v instanceof String s) messages.add(s); });
        try {
            server.command(host, "{\"type\":\"start\"}");
            var first = server.json.readTree(messages.getLast()).path("music");
            var engine = room.engine;
            while (engine.startCountdown() >= 0) engine.step();
            engine.waveCleared = true;
            engine.upgrades.open(engine);
            server.broadcast(room);
            var choosing = server.json.readTree(messages.getLast());
            assertTrue(choosing.path("choosingUpgrades").asBoolean());
            assertEquals(first.path("serial"), choosing.path("music").path("serial"));
            server.command(host, "{\"type\":\"upgrade\",\"epoch\":%d,\"wave\":1,\"card\":\"%s\"}"
                    .formatted(engine.epoch, player.upgrades.common.getFirst().name()));
            server.accumulator = Engine.DT; server.lastTick = System.nanoTime(); server.pulse();
            var started = server.json.readTree(messages.getLast());
            assertEquals(2, started.path("wave").asInt());
            assertEquals(1, started.path("startCountdown").asInt());
            var second = started.path("music");
            assertNotEquals(first.path("track"), second.path("track"));
            assertEquals(first.path("serial").asLong() + 1, second.path("serial").asLong());
            assertEquals(0, second.path("position").asDouble());
        } finally { subscription.dispose(); }
    }

    @Test void defenseShufflesEveryFileIncludingAllBossThemesWithoutLooping() {
        var files = List.of("bosses/Timur.wav", "timur-alt.wav", "mentor.ogg", "ordinary.mp3");
        var music = MusicPlayback.shuffled(files.stream().map(id -> new MusicPlayback.Track(id, 1)).toList(), new Random(7));
        String previous = null;
        long now = 0;
        for (int cycle = 0; cycle < 4; cycle++) {
            var remaining = new HashSet<>(files);
            for (int i = 0; i < files.size(); i++, now += SECOND) {
                assertTrue(music.update(null, 1, now));
                var sample = music.snapshot(now);
                assertFalse(sample.loop());
                assertTrue(remaining.remove(sample.track()));
                assertNotEquals(previous, sample.track());
                previous = sample.track();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void roomPeersLateJoinAndPongReceiveAuthoritativeMusicAndResultsClearIt(boolean defense) throws Exception {
        var server = new GameServer(); server.shutdown(); assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var host = peer(1); var guest = peer(2);
        var room = defense ? new GameServer.Room(new TowerDefense(server.defenseContent)) : new GameServer.Room();
        room.code = "ABCDEF"; server.rooms.put(room.code, room);
        room.music = defense ? MusicPlayback.shuffled(tracks, new Random(1)) : new MusicPlayback(tracks, new Random(1));
        if (defense) host.defenseId = room.defense.join(1, host.auth.username, host.auth.userId);
        else room.engine.join(1, host.auth.username, 1);
        room.peers.put(1, host); host.room = room;
        var hostMessages = new ArrayList<String>(); var guestMessages = new ArrayList<String>();
        var h = host.output.asFlux().subscribe(v -> { if (v instanceof String s) hostMessages.add(s); });
        var g = guest.output.asFlux().subscribe(v -> { if (v instanceof String s) guestMessages.add(s); });
        try {
            server.command(host, "{\"type\":\"start\"}");
            var first = server.json.readTree(hostMessages.getLast()).path("music"); assertTrue(first.isObject());
            if (defense) room.defense.wave++;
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
