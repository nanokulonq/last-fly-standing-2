package game;

import lfs.telegram.MessageStore.Address;
import lfs.telegram.RoomCard;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TelegramRoomsTest {
    private GameServer server;

    @BeforeEach void controlLoop() throws Exception {
        server = new GameServer();
        server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
    }

    private RoomCard.Feed reserve(boolean defense) {
        var future = server.telegram.reserve(defense);
        assertFalse(future.isDone());
        server.commands.remove().run();
        return future.join();
    }

    private GameServer.Peer join(int id, String code) {
        var peer = new GameServer.Peer();
        peer.id = id;
        peer.auth = new AuthSession("test", "csrf", id, "<Fly & " + id + ">", "user", Long.MAX_VALUE);
        server.peers.put(id, peer);
        server.command(peer, "{\"type\":\"join\",\"code\":\"" + code + "\"}");
        return peer;
    }

    @Test void firstRealPlayerOwnsTheRoomAndOtherInvitationsAreIndependent() {
        var classic = reserve(false);
        var defense = reserve(true);
        assertEquals(10, classic.latest().capacity());
        assertEquals(12, defense.latest().capacity());
        assertNotEquals(classic.latest().code(), defense.latest().code());
        assertTrue(server.rooms.isEmpty());
        var host = join(41, defense.latest().code());
        assertEquals(41, host.room.defense.host);
        var guest = join(43, defense.latest().code());
        assertSame(host.room, guest.room);
        server.command(guest, "{\"type\":\"class\",\"class\":\"AQUARIUS\"}");
        server.command(guest, "{\"type\":\"team\",\"team\":3}");
        var roster = defense.latest().players();
        assertEquals(3, roster.getLast().team());
        assertEquals("AQUARIUS", roster.getLast().kind());
        assertTrue(roster.getFirst().host());
        server.disconnect(host);
        assertEquals(43, guest.room.defense.host);
        server.disconnect(guest);
        assertTrue(defense.closed());
        assertNull(join(49, defense.latest().code()).room);
        assertTrue(classic.latest().players().isEmpty());
        var first = join(42, classic.latest().code());
        assertEquals(42, first.room.engine.host);
        server.command(first, "{\"type\":\"start\"}");
        join(44, classic.latest().code());
        TelegramRooms.publish(first.room);
        assertEquals(RoomCard.Phase.PLAYING, classic.latest().phase());
        assertTrue(classic.latest().players().getLast().waiting());
        assertFalse(classic.latest().players().getLast().alive());
    }

    @Test void boundedReservationsExpireAndDoNotHoldAnActiveRoom() {
        var first = reserve(false);
        for (int i = 1; i < 16; i++) assertNotNull(reserve(true));
        assertNull(reserve(false));
        server.telegram.refresh(System.nanoTime() + TelegramRooms.RESERVATION_LIFETIME + 1);
        assertTrue(first.closed());
        assertNull(join(5, first.latest().code()).room);
        assertNotNull(reserve(false));
    }

    @Test void offlineDefenseSeatsAndSpectatorsCountAgainstTheLimit() {
        var feed = reserve(true);
        String code = feed.latest().code();
        var host = join(1, code);
        var defender = join(2, code);
        server.command(host, "{\"type\":\"start\"}");
        server.disconnect(defender);
        for (int i = 3; i <= 12; i++) assertSame(host.room, join(i, code).room);
        TelegramRooms.publish(host.room);
        var roster = feed.latest().players();
        assertEquals(12, roster.size());
        assertEquals(10, roster.stream().filter(RoomCard.Player::waiting).count());
        assertFalse(roster.get(1).online());
        assertNull(join(13, code).room);
        assertSame(host.room, join(2, code).room);
        TelegramRooms.publish(host.room);
        assertTrue(feed.latest().players().get(1).online());
    }

    @Test void captureGoldAfterInterestAndKeepSlotsSecretUntilTheReelStops() {
        var feed = reserve(true);
        var peer = join(1, feed.latest().code());
        server.command(peer, "{\"type\":\"start\"}");
        var game = peer.room.defense;
        var player = game.members.get(1);
        int starting = player.gold;
        player.gold = 500;
        game.tick = game.spawnAt - 1;
        player.interestStart = -100000;
        double interest = player.interest();
        game.step();
        assertEquals(500 + (int) interest, player.waveStartGold);
        assertNotEquals(starting, player.waveStartGold);
        player.gold += 100;
        player.items.slots[0] = DefenseItems.Reward.COIN;
        player.items.slots[2] = DefenseContent.Element.FIRE;
        player.items.slots[3] = DefenseMercenaries.Kind.QUEEN;
        player.items.slots[4] = DefenseMercenaries.Kind.QUEEN;
        player.items.slots[6] = DefenseItems.Reward.CIGAR;
        player.items.spin = new DefenseItems.Spin(DefenseItems.Reward.COIN, game.tick, game.tick + 1);
        TelegramRooms.publish(peer.room);
        var row = feed.latest().players().getFirst();
        assertEquals(player.waveStartGold, row.gold());
        assertEquals(List.of("?", "", "FIRE", "QUEEN", "QUEEN", ""), row.slots());
        game.tick++;
        TelegramRooms.publish(peer.room);
        assertEquals("COIN", feed.latest().players().getFirst().slots().getFirst());
        server.command(peer, "{\"type\":\"surrender\"}");
        assertEquals(1, feed.latest().results().size());
        server.disconnect(peer);
        assertTrue(feed.closed());
        assertEquals(RoomCard.Phase.DEFEAT, feed.latest().phase());
    }

    @Test void everyClassAndEquippableItemHasAnEmoji() throws Exception {
        var keys = new HashSet<String>();
        try (var catalog = RoomCard.class.getResourceAsStream("/lfs-emoji.tsv")) {
            for (String line : new String(catalog.readAllBytes(), StandardCharsets.UTF_8).lines().toList())
                keys.addAll(List.of(line.split("\t")[1].split(",")));
        }
        for (var type : DefenseItems.Item.class.getPermittedSubclasses())
            for (Object item : type.getEnumConstants()) {
                // Free mercenaries are summoned units. They have no contract to equip.
                if (item == DefenseContent.Element.NONE || item instanceof DefenseMercenaries.Kind unit && unit.cost == 0) continue;
                assertTrue(keys.contains(((DefenseItems.Item) item).name()), item.toString());
            }
        for (var kind : Classes.ALL) assertTrue(keys.contains("CLASS_" + kind.name()), kind.name());
        for (var kind : DefenseContent.DefenseClass.values()) assertTrue(keys.contains("CLASS_" + kind.name()), kind.name());
    }

    @Test void cleanupAddressesAreScopedToTheBotAndSurviveRestart(@TempDir Path temp) {
        var settings = new AuthSettings(new MockEnvironment().withProperty("game.project-root", temp.toString()));
        var address = new Address(-10000000001L, 22, true);
        for (int i = 0; i < 2; i++) {
            var db = new AuthDatabase(settings);
            var owner = new GameServer(db);
            try {
                var journal = new TelegramIntegration(owner, settings, "", "");
                if (i == 0) journal.remember(5, address);
                assertTrue(journal.previous(4).isEmpty());
                assertEquals(List.of(address), journal.previous(5));
                if (i == 1) {
                    journal.forget(5, address);
                    assertTrue(journal.previous(5).isEmpty());
                }
            } finally { owner.shutdown(); db.close(); }
        }
    }
}
