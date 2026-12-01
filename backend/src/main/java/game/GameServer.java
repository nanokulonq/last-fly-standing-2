package game;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.*;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;
import org.springframework.web.reactive.function.server.*;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.net.URI;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class GameServer implements WebSocketHandler {
    final ObjectMapper json = new ObjectMapper();
    final Map<String, Room> rooms = new HashMap<>();
    final Map<Integer, Peer> peers = new HashMap<>();
    final ArrayBlockingQueue<Runnable> commands = new ArrayBlockingQueue<>(8192);
    final AtomicInteger ids = new AtomicInteger();
    final ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "game-loop"));
    final SecureRandom random = new SecureRandom();
    long lastTick = System.nanoTime(); double accumulator;
    static final class Room { String code; Engine engine = new Engine(); Map<Integer, Peer> peers = new LinkedHashMap<>(); }
    static final class Peer {
        int id, messages, binaryVersion = 1; long window = System.nanoTime(), connected = System.nanoTime(), lastSeen = connected;
        Room room; Sinks.Many<Object> output = Sinks.many().unicast().onBackpressureBuffer(new ArrayBlockingQueue<>(32));
        volatile boolean closed;
        void send(Object value) {
            if (!closed && output.tryEmitNext(value).isFailure()) { closed = true; output.tryEmitError(new IllegalStateException("Slow connection.")); }
        }
    }
    public GameServer() { loop.scheduleAtFixedRate(this::pulse, 0, 4, TimeUnit.MILLISECONDS); }
    @Bean SimpleUrlHandlerMapping socketMapping() { return new SimpleUrlHandlerMapping(Map.of("/ws", this), -1); }
    @Bean WebSocketHandlerAdapter socketAdapter() { return new WebSocketHandlerAdapter(); }
    @Bean RouterFunction<ServerResponse> health() {
        return RouterFunctions.route(RequestPredicates.GET("/api/health"), req -> ServerResponse.ok().bodyValue(Map.of("status", "ok", "tickRate", 60)));
    }
    @Override public Mono<Void> handle(WebSocketSession session) {
        String origin = session.getHandshakeInfo().getHeaders().getOrigin();
        try {
            if (origin == null || !Objects.equals(URI.create(origin).getHost(), session.getHandshakeInfo().getUri().getHost()))
                return session.close(CloseStatus.POLICY_VIOLATION);
        } catch (Exception e) { return session.close(CloseStatus.POLICY_VIOLATION); }
        Peer peer = new Peer(); peer.id = ids.incrementAndGet();
        if (!commands.offer(() -> {
            if (peers.size() >= 128) { peer.closed = true; peer.output.tryEmitComplete(); }
            else peers.put(peer.id, peer);
        })) return session.close(CloseStatus.SERVICE_OVERLOAD);
        Mono<Void> receive = session.receive().doOnNext(message -> {
            long now = System.nanoTime();
            if (now - peer.window >= 1_000_000_000L) { peer.window = now; peer.messages = 0; }
            if (++peer.messages > 150 || message.getPayload().readableByteCount() > 4096) { peer.closed = true; peer.output.tryEmitComplete(); return; }
            String text = message.getPayloadAsText();
            if (!commands.offer(() -> command(peer, text))) { peer.closed = true; peer.output.tryEmitComplete(); }
        }).then();
        Mono<Void> send = session.send(peer.output.asFlux().map(value -> value instanceof byte[] bytes
                ? session.binaryMessage(factory -> factory.wrap(bytes)) : session.textMessage((String)value)));
        return Mono.firstWithSignal(receive, send).doFinally(signal -> peer.closed = true);
    }
    void command(Peer p, String text) {
        if (p.closed) return;
        try {
            p.lastSeen = System.nanoTime();
            JsonNode m = json.readTree(text); String type = m.path("type").asText();
            if (type.equals("ping")) { p.send(json.writeValueAsString(Map.of("type", "pong", "time", m.path("time").asDouble()))); return; }
            if (type.equals("create") || type.equals("join")) {
                if (p.room != null) throw new IllegalArgumentException("Already connected to a room.");
                int version = m.has("binaryVersion") ? m.path("binaryVersion").asInt(-1) : 1;
                if (m.has("binaryVersion") && (!m.path("binaryVersion").isIntegralNumber() || !m.path("binaryVersion").canConvertToInt())
                        || version != 1 && version != 2) throw new IllegalArgumentException("Unsupported binary version.");
                p.binaryVersion = version;
                Room room;
                if (type.equals("create")) {
                    if (rooms.size() >= 64) throw new IllegalArgumentException("Server is busy. Try again later.");
                    room = new Room();
                    do { room.code = code(); } while (rooms.containsKey(room.code));
                } else {
                    room = rooms.get(m.path("code").asText().toUpperCase(Locale.ROOT));
                    if (room == null) throw new IllegalArgumentException("Room not found. Check your invite link.");
                }
                room.engine.join(p.id, m.path("name").asText());
                rooms.put(room.code, room); room.peers.put(p.id, p); p.room = room;
                boolean snapshot = room.engine.state != Engine.State.LOBBY;
                p.send(json.writeValueAsString(Map.of("type", "welcome", "id", p.id, "snapshot", snapshot, "binaryVersion", p.binaryVersion)));
                broadcast(room);
                if (snapshot) p.send(room.engine.snapshotFrame(p.binaryVersion == 2));
                return;
            }
            if (p.room == null) throw new IllegalArgumentException("Create or join a room first.");
            Engine e = p.room.engine;
            switch (type) {
                case "input" -> e.input(p.id, m.path("epoch").asInt(), m.path("seq").asInt(),
                    m.path("dx").asDouble(), m.path("dy").asDouble(), m.path("x").asDouble(), m.path("y").asDouble(), m.path("fire").asBoolean(), m.path("dash").asBoolean());
                case "settings" -> { e.configure(p.id, readSettings(m.path("settings"), e.settings)); broadcast(p.room); }
                case "match" -> { e.selectMatch(p.id, m.path("mode").asText(), m.path("boss").asText()); broadcast(p.room); }
                case "class" -> { e.selectClass(p.id, m.path("class").asText()); broadcast(p.room); }
                case "skill" -> {
                    Engine.State before = e.state;
                    boolean clearedBefore = e.waveCleared;
                    e.skill(p.id, m.path("epoch").asInt(), m.path("slot").asText(), m.path("x").asDouble(), m.path("y").asDouble());
                    // An instant skill can clear a wave between simulation ticks.
                    if (before != e.state || !clearedBefore && e.waveCleared) {
                        sendFrame(p.room); broadcast(p.room);
                    }
                }
                case "start" -> { e.start(p.id); broadcast(p.room); }
                case "surrender" -> { e.surrender(p.id); sendFrame(p.room); broadcast(p.room); }
                case "lobby" -> { e.lobby(p.id); broadcast(p.room); }
                default -> throw new IllegalArgumentException("Unknown message type.");
            }
        } catch (Exception ex) {
            String message = ex instanceof IllegalArgumentException ? ex.getMessage() : "Invalid message or settings.";
            try { p.send(json.writeValueAsString(Map.of("type", "error", "message", message))); } catch (Exception ignored) { p.closed = true; }
        }
    }
    private Settings readSettings(JsonNode node, Settings previous) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (node instanceof ObjectNode patch) {
            ObjectNode next = json.valueToTree(previous);
            for (var field : patch.properties()) {
                String key = field.getKey();
                if (Set.of("kirill", "damage", "scaling", "classes").contains(key)) {
                    if (!(field.getValue() instanceof ObjectNode updates)
                            || updates.properties().stream().anyMatch(value -> !value.getValue().isNumber()))
                        throw new IllegalArgumentException("Nested settings must be numbers.");
                    ((ObjectNode) next.get(key)).setAll(updates);
                } else next.set(key, field.getValue());
            }
            ObjectNode fixed = json.valueToTree(Settings.defaults());
            if (!json.treeToValue(next.get("kirill"), KirillSettings.class).equals(KirillSettings.defaults()))
                throw new IllegalArgumentException("These encounter settings are fixed.");
            for (String key : Set.of("turnstileInterval", "turnstileSpeed", "turnstileDamage"))
                if (!next.get(key).isNumber() || next.get(key).asDouble() != fixed.get(key).asDouble())
                    throw new IllegalArgumentException("These encounter settings are fixed.");
            if (next.path("scaling").path("turnstile").asDouble() != 10)
                throw new IllegalArgumentException("Turnstile settings are fixed.");
            for (String key : Set.of("aceMaxStacks", "queenMaxBrood", "queenShieldCharges", "cryoMaxStacks", "voltMaxCharges", "voltDashCharges", "voltDischargeCost")) {
                JsonNode value = next.path("classes").path(key);
                if (!value.isNumber() || value.asDouble() != Math.rint(value.asDouble()))
                    throw new IllegalArgumentException("Class counts must be whole numbers.");
            }
            node = next;
        }
        return json.treeToValue(node, Settings.class);
    }
    void pulse() {
        try {
            long now = System.nanoTime(); accumulator += Math.min(.1, (now - lastTick) / 1e9); lastTick = now;
            for (int i = 0; i < 2048; i++) { Runnable cmd = commands.poll(); if (cmd == null) break; cmd.run(); }
            for (Peer p : new ArrayList<>(peers.values())) {
                if (now - p.lastSeen > 20_000_000_000L || (p.room == null && now - p.connected > 15_000_000_000L)) p.closed = true;
                if (p.closed) disconnect(p);
            }
            int steps = 0;
            while (accumulator >= Engine.DT && steps++ < 5) {
                for (Room room : rooms.values()) {
                    Engine e = room.engine; if (e.state != Engine.State.PLAYING) continue;
                    Engine.State before = e.state; int previousEpoch = e.epoch; long begin = System.nanoTime(); e.step();
                    e.tickMs = (System.nanoTime() - begin) / 1e6;
                    if (previousEpoch != e.epoch) broadcast(room);
                    if (e.tick % 3 == 0 || before != e.state || e.waveCleared || previousEpoch != e.epoch) { sendFrame(room); }
                    if (before != e.state) broadcast(room);
                }
                accumulator -= Engine.DT;
            }
            if (accumulator > .1) accumulator = 0;
        } catch (Exception e) { System.err.println("Game loop failure: " + e); }
    }
    void sendFrame(Room room) {
        boolean sections = false, legacy = false;
        for (Peer peer : room.peers.values()) {
            if (peer.binaryVersion == 2) sections = true; else legacy = true;
        }
        byte[] frame = room.engine.frame(sections);
        byte[] old = sections && legacy ? FrameSections.legacy(frame) : frame;
        for (Peer peer : room.peers.values()) peer.send(peer.binaryVersion == 2 ? frame : old);
    }
    void broadcast(Room r) {
        try {
            Engine e = r.engine;
            Map<String, Object> info = new LinkedHashMap<>(Map.of("type", "room", "code", r.code, "host", e.host,
                    "state", e.state.name(), "epoch", e.epoch, "elapsed", e.elapsed, "settings", e.settings, "encounter", e.encounter.id(),
                    "players", e.players.values().stream().map(p -> Map.of("id", p.id, "name", p.name, "inRound", p.inRound, "class", p.kit.kind.name())).toList()));
            info.put("wave", e.wave);
            info.put("mode", e.mode.name());
            info.put("selectedBoss", e.selectedBoss);
            info.put("matchResults", e.statistics.results());
            info.put("bossMaxHp", e.bossMaxHp());
            info.put("brunoMaxHp", e.combat().brunoHp());
            String message = json.writeValueAsString(info);
            r.peers.values().forEach(p -> p.send(message));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    void disconnect(Peer p) {
        peers.remove(p.id); p.output.tryEmitComplete();
        if (p.room != null) {
            Room room = p.room; room.peers.remove(p.id); room.engine.leave(p.id); p.room = null;
            if (room.peers.isEmpty()) rooms.remove(room.code); else broadcast(room);
        }
    }
    String code() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; StringBuilder result = new StringBuilder();
        for (int i = 0; i < 6; i++) result.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return result.toString();
    }
    @PreDestroy public void shutdown() { loop.shutdownNow(); }
}
