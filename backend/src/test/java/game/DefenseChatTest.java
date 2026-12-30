package game;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class DefenseChatTest {
    private final GameServer server = new GameServer();

    private final class Client {
        final GameServer.Peer peer = new GameServer.Peer();
        final List<JsonNode> received = new ArrayList<>();

        Client(int id, String join) throws Exception {
            peer.id = id;
            peer.auth = new AuthSession("test", "csrf", id, "Player" + id, "user", Long.MAX_VALUE);
            server.peers.put(id, peer);
            peer.output.asFlux().subscribe(value -> {
                try { received.add(server.json.readTree((String) value)); }
                catch (Exception ex) { throw new IllegalStateException(ex); }
            });
            server.command(peer, join);
        }

        void say(String scope, String text) throws Exception { say(scope, text, peer.room.defense.epoch); }

        void say(String scope, String text, int epoch) throws Exception {
            peer.nextChat = System.nanoTime();
            command(scope, text, epoch);
        }

        void command(String scope, String text, int epoch) throws Exception {
            server.command(peer, server.json.writeValueAsString(Map.of("type", "chat", "epoch", epoch, "scope", scope, "text", text)));
        }

        List<String> take(String type) {
            var texts = received.stream().filter(m -> m.path("type").asText().equals(type))
                    .map(m -> m.path(type.equals("chat") ? "text" : "message").asText()).toList();
            received.clear();
            return texts;
        }
    }

    @Test void relaysToTheRoomOrTheTeamOnlyDuringTheMatch() throws Exception {
        server.shutdown();
        assertTrue(server.loop.awaitTermination(1, TimeUnit.SECONDS));
        var host = new Client(1, "{\"type\":\"create\",\"game\":\"TOWER_DEFENSE\"}");
        TowerDefense game = host.peer.room.defense;
        String join = "{\"type\":\"join\",\"code\":\"" + host.peer.room.code + "\"}";
        var mate = new Client(2, join);
        var rival = new Client(3, join);
        host.say("ALL", "lobby");
        assertEquals(List.of(), mate.take("chat"));

        server.command(host.peer, "{\"type\":\"start\"}");
        var spectator = new Client(4, join);
        var everyone = List.of(host, mate, rival, spectator);
        everyone.forEach(c -> c.received.clear());

        host.say("ALL", "  hi\n\tthere\u202e ");
        JsonNode line = rival.received.getFirst();
        assertEquals("Player1", line.path("name").asText());
        assertEquals(0, line.path("team").asInt());
        assertEquals("ALL", line.path("scope").asText());
        for (Client c : everyone) assertEquals(List.of("hi there"), c.take("chat"));

        mate.say("TEAM", "secret");
        assertEquals(List.of("secret"), host.take("chat"));
        assertEquals(List.of("secret"), mate.take("chat"));
        assertEquals(List.of(), rival.take("chat"));
        assertEquals(List.of(), spectator.take("chat"));

        spectator.say("ALL", "watching");
        assertEquals(List.of("watching"), rival.take("chat"));
        everyone.forEach(c -> c.received.clear());
        spectator.say("TEAM", "nobody");
        assertEquals(1, spectator.take("error").size());

        for (String bad : List.of(" \n ", "x".repeat(TowerDefense.CHAT_LENGTH + 1))) {
            host.say("ALL", bad);
            assertEquals(1, host.take("error").size());
        }
        host.say("OTHER", "text");
        assertEquals(1, host.take("error").size());
        host.say("ALL", "first");
        host.command("ALL", "second", game.epoch);
        assertEquals(List.of("first"), rival.take("chat"));
        assertEquals(List.of("You are sending messages too quickly."), host.take("error"));

        host.say("ALL", "stale", game.epoch - 1);
        server.command(host.peer, "{\"type\":\"surrender\"}");
        host.say("ALL", "late");
        assertEquals(List.of(), rival.take("chat"));
    }
}
