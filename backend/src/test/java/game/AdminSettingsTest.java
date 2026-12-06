package game;

import org.junit.jupiter.api.Test;
import reactor.core.Disposable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AdminSettingsTest {
    private GameServer server() throws Exception {
        GameServer server = new GameServer(); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS)); return server;
    }
    private AuthSession auth(int id, String role) { return new AuthSession("test", "csrf", id, "Player" + id, role, Long.MAX_VALUE); }
    private GameServer.Peer member(GameServer.Room room, int id, String role) {
        GameServer.Peer peer = new GameServer.Peer(); peer.id = id; peer.room = room; peer.auth = auth(id, role);
        room.engine.join(id, peer.auth.username); room.peers.put(id, peer); return peer;
    }
    @Test void roleIsRequiredEvenForHostAndCannotBeForgedInTheMessage() throws Exception {
        GameServer server = server(); GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        GameServer.Peer host = member(room, 1, "user"), guest = member(room, 2, "user");
        for (GameServer.Peer peer : List.of(host, guest)) {
            List<Object> sent = new ArrayList<>(); Disposable sub = peer.output.asFlux().subscribe(sent::add);
            try {
                Settings before = room.engine.settings;
                for (String payload : List.of("{\"playerHp\":14}", "{}", "{\"classes\":{\"aceQCooldown\":2}}")) {
                    server.command(peer, "{\"type\":\"settings\",\"role\":\"admin\",\"id\":99,\"settings\":" + payload + "}");
                    assertSame(before, room.engine.settings);
                    assertEquals("You do not have permission to change match settings.", server.json.readTree((String) sent.getLast()).path("message").asText());
                }
                for (AuthSession invalid : List.of(auth(peer.id, "user"), new AuthSession("test", "csrf", peer.id, "Player", "admin", 0), auth(peer.id, "admin"))) {
                    peer.auth = invalid;
                    if (invalid.expiresAt == Long.MAX_VALUE && invalid.role.equals("admin")) invalid.revoked = true;
                    server.command(peer, "{\"type\":\"settings\",\"settings\":{\"playerHp\":14}}");
                    assertSame(before, room.engine.settings);
                }
                peer.auth = null;
                server.command(peer, "{\"type\":\"settings\",\"settings\":{\"playerHp\":14}}"); assertSame(before, room.engine.settings);
            } finally { sub.dispose(); }
        }
    }
    @Test void adminGuestChangesSharedBalanceButOnlyHostSelectsAndStartsMatches() throws Exception {
        GameServer server = server(); GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF";
        GameServer.Peer host = member(room, 1, "user"), admin = member(room, 2, "admin");
        List<Object> sent = new ArrayList<>(); Disposable sub = admin.output.asFlux().subscribe(sent::add);
        try {
            server.command(admin, "{\"type\":\"settings\",\"settings\":{\"playerHp\":14,\"bossHp\":321,\"classes\":{\"aceQCooldown\":2},\"damage\":{\"coconut\":3},\"scaling\":{\"coconut\":20}}}");
            Settings updated = room.engine.settings;
            assertEquals(14, updated.playerHp()); assertEquals(321, updated.bossHp()); assertEquals(2, updated.classes().aceQCooldown());
            assertEquals(3, updated.damage().coconut()); assertEquals(20, updated.scaling().coconut());
            assertEquals("room", server.json.readTree((String) sent.getLast()).path("type").asText());
            server.command(admin, "{\"type\":\"match\",\"mode\":\"BOSS\",\"boss\":\"KIRILL\"}");
            assertEquals(Engine.MatchMode.WAVES, room.engine.mode);
            server.command(admin, "{\"type\":\"start\"}"); assertEquals(Engine.State.LOBBY, room.engine.state);
            server.command(host, "{\"type\":\"match\",\"mode\":\"BOSS\",\"boss\":\"KIRILL\"}");
            assertEquals(Engine.MatchMode.BOSS, room.engine.mode);
            server.command(host, "{\"type\":\"start\"}"); assertEquals(Engine.State.PLAYING, room.engine.state);
            server.command(admin, "{\"type\":\"settings\",\"settings\":{\"playerHp\":20}}");
            assertSame(updated, room.engine.settings); assertTrue(((String) sent.getLast()).contains("locked"));
            room.engine.finish(Engine.State.DEFEAT);
            server.command(admin, "{\"type\":\"settings\",\"settings\":{\"playerHp\":20}}"); assertEquals(20, room.engine.settings.playerHp());
            server.command(host, "{\"type\":\"lobby\"}");
            server.command(host, "{\"type\":\"match\",\"mode\":\"WAVES\",\"boss\":\"TIMUR\"}"); assertEquals(Engine.MatchMode.WAVES, room.engine.mode);
            room.engine.leave(host.id); assertEquals(admin.id, room.engine.host);
            server.command(admin, "{\"type\":\"settings\",\"settings\":{\"playerHp\":22}}"); assertEquals(22, room.engine.settings.playerHp());
        } finally { sub.dispose(); }
    }
    @Test void welcomePublishesOnlyTheVerifiedConnectionsSettingsPermission() throws Exception {
        GameServer server = server(); GameServer.Room room = new GameServer.Room(); room.code = "ABCDEF"; server.rooms.put(room.code, room);
        for (int id = 1; id <= 2; id++) {
            GameServer.Peer peer = new GameServer.Peer(); peer.id = id; peer.auth = auth(id, id == 1 ? "user" : "admin");
            List<Object> sent = new ArrayList<>(); Disposable sub = peer.output.asFlux().subscribe(sent::add);
            try {
                server.command(peer, "{\"type\":\"join\",\"code\":\"ABCDEF\",\"canEditSettings\":true}");
                var welcome = server.json.readTree((String) sent.getFirst());
                assertEquals("welcome", welcome.path("type").asText()); assertEquals(id == 2, welcome.path("canEditSettings").asBoolean());
                assertEquals(1, room.engine.host);
            } finally { sub.dispose(); }
        }
    }
}
