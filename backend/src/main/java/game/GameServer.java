package game;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.*;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;
import org.springframework.web.reactive.function.server.*;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class GameServer implements WebSocketHandler {
    static final long CHAT_INTERVAL = 500_000_000L;
    final AuthDatabase authDatabase;
    final ObjectMapper json = new ObjectMapper();
    final Map<String, Room> rooms = new HashMap<>();
    final TelegramRooms telegram = new TelegramRooms(this);
    final Map<Integer, Peer> peers = new HashMap<>();
    final ArrayBlockingQueue<Runnable> commands = new ArrayBlockingQueue<>(8192);
    final AtomicInteger ids = new AtomicInteger();
    final ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor(r -> new Thread(r, "game-loop"));
    final SecureRandom random = new SecureRandom();
    final List<MusicPlayback.Track> musicCatalog = MusicPlayback.loadCatalog();
    final DefenseContent defenseContent;
    final int timeScale;
    long lastTick = System.nanoTime(); double accumulator;
    static final class Room {
        String code; Engine engine; final TowerDefense defense;
        lfs.telegram.RoomCard.Feed feed;
        PendingDefenseStart start;
        Map<Integer, Peer> peers = new LinkedHashMap<>();
        MusicPlayback music = new MusicPlayback(List.of(), new Random());
        Room() { this(new Engine()); }
        Room(Engine engine) { this.engine = engine; defense = null; }
        Room(TowerDefense defense) { this.defense = defense; }
        Engine.State state() { return defense == null ? engine.state : defense.state; }
    }
    static final class Peer {
        AuthSession auth;
        PendingDefenseSettings settings;
        int defenseId; // Stable across reconnects. Both peer maps remain keyed by socket ID.
        int id, messages, binaryVersion = 1; long window = System.nanoTime(), connected = System.nanoTime(), lastSeen = connected;
        long nextChat = connected;
        Room room; Sinks.Many<Object> output = Sinks.many().unicast().onBackpressureBuffer(new ArrayBlockingQueue<>(32));
        volatile boolean closed;
        void send(Object value) {
            if (!closed && output.tryEmitNext(value).isFailure()) { closed = true; output.tryEmitError(new IllegalStateException("Slow connection.")); }
        }
    }
    GameServer() { this(null); }
    GameServer(AuthDatabase authDatabase) { this(authDatabase, 1); }
    @org.springframework.beans.factory.annotation.Autowired
    GameServer(AuthDatabase authDatabase, AuthSettings settings) { this(authDatabase, settings.testTimeScale); }
    private GameServer(AuthDatabase authDatabase, int timeScale) {
        this.authDatabase = authDatabase;
        this.timeScale = timeScale;
        defenseContent = (authDatabase == null ? DefenseWaves.load(DefenseBalance.DEFAULT) : authDatabase.initialDefenseSettings).content();
        if (authDatabase != null) authDatabase.selectionListener = this::loadoutChanged;
        loop.scheduleAtFixedRate(this::pulse, 0, 4, TimeUnit.MILLISECONDS);
    }
    /** Re-equips a lobby member after an arsenal change so the roster and class descriptions follow it. */
    private void loadoutChanged(long userId) {
        if (!commands.offer(() -> {
            for (Peer peer : peers.values()) {
                if (peer.auth == null || peer.auth.userId != userId || peer.room == null) continue;
                if (peer.room.defense != null) continue;
                Engine e = peer.room.engine; Engine.Player player = e.players.get(peer.id);
                if (e.state != Engine.State.LOBBY || player == null) continue;
                player.progress = peer.auth.progress; player.equipped = player.progress.selectedFor(player.kit.kind);
                broadcast(peer.room);
            }
        })) System.err.println("Could not enqueue a loadout refresh.");
    }
    @Bean SimpleUrlHandlerMapping socketMapping() { return new SimpleUrlHandlerMapping(Map.of("/ws", this), -1); }
    @Bean WebSocketHandlerAdapter socketAdapter() { return new WebSocketHandlerAdapter(); }
    @Bean RouterFunction<ServerResponse> health() {
        return RouterFunctions.route(RequestPredicates.GET("/api/health"), req -> ServerResponse.ok().bodyValue(Map.of("status", "ok", "tickRate", 60)));
    }
    @Override public Mono<Void> handle(WebSocketSession session) {
        return session.getHandshakeInfo().getPrincipal().ofType(AuthSession.class)
                // Attach on the actual socket lifecycle, serializing against logout even across the upgrade boundary.
                .flatMap(auth -> authDatabase.attachSocket(auth).doOnDiscard(AuthSession.class, authDatabase::release))
                .map(auth -> handleAuthenticated(session, auth))
                .defaultIfEmpty(Mono.defer(() -> session.close(CloseStatus.POLICY_VIOLATION))).flatMap(result -> result);
    }
    private Mono<Void> handleAuthenticated(WebSocketSession session, AuthSession auth) {
        Peer peer = new Peer(); peer.id = ids.incrementAndGet(); peer.auth = auth;
        if (!commands.offer(() -> {
            if (peers.size() >= 128) { peer.closed = true; peer.output.tryEmitComplete(); }
            else peers.put(peer.id, peer);
        })) return session.close(CloseStatus.SERVICE_OVERLOAD).doFinally(signal -> authDatabase.release(auth));
        Mono<Void> receive = session.receive().doOnNext(message -> {
            long now = System.nanoTime();
            if (now - peer.window >= 1_000_000_000L) { peer.window = now; peer.messages = 0; }
            int bytes = message.getPayload().readableByteCount();
            boolean large = bytes > 4096;
            if (++peer.messages > 150 || bytes > 48 * 1024 || (large && !auth.canEditDefense())) {
                peer.closed = true; peer.output.tryEmitComplete(); return;
            }
            String text = message.getPayloadAsText();
            if (!commands.offer(() -> command(peer, text, large))) { peer.closed = true; peer.output.tryEmitComplete(); }
        }).then();
        Mono<Void> send = session.send(peer.output.asFlux().map(value -> value instanceof byte[] bytes
                ? session.binaryMessage(factory -> factory.wrap(bytes)) : session.textMessage((String)value)));
        return Mono.firstWithSignal(receive, send).doFinally(signal -> { peer.closed = true; authDatabase.release(auth); });
    }
    void command(Peer p, String text) { command(p, text, false); }
    private void command(Peer p, String text, boolean large) {
        if (p.closed) return;
        try {
            p.lastSeen = System.nanoTime();
            JsonNode m = json.readTree(text); String type = m.path("type").asText();
            if (large && !type.equals("saveDefenseSettings")) { p.closed = true; p.output.tryEmitComplete(); return; }
            if (type.equals("ping")) {
                Map<String, Object> pong = new LinkedHashMap<>(Map.of("type", "pong", "time", m.path("time").asDouble()));
                if (p.room != null) {
                    long now = System.nanoTime(); updateMusic(p.room, now);
                    pong.put("music", p.room.music.snapshot(now));
                }
                p.send(json.writeValueAsString(pong)); return;
            }
            if (type.equals("leave")) {
                leaveRoom(p);
                p.send(json.writeValueAsString(Map.of("type", "left")));
                disconnect(p); return;
            }
            if (type.equals("create") || type.equals("join")) {
                if (p.auth == null || !p.auth.valid() || p.auth.username == null) throw new IllegalArgumentException("Please sign in.");
                if (p.room != null) throw new IllegalArgumentException("Already connected to a room.");
                int version = m.has("binaryVersion") ? m.path("binaryVersion").asInt(-1) : 1;
                if (m.has("binaryVersion") && (!m.path("binaryVersion").isIntegralNumber() || !m.path("binaryVersion").canConvertToInt())
                        || version != 1 && version != 2) throw new IllegalArgumentException("Unsupported binary version.");
                p.binaryVersion = version;
                Room room;
                if (type.equals("create")) {
                    if (telegram.full()) throw new IllegalArgumentException("Server is busy. Try again later.");
                    room = newRoom(m.has("game") ? m.path("game").asText() : "CLASSIC", freeCode());
                } else {
                    String code = m.path("code").asText().toUpperCase(Locale.ROOT);
                    room = rooms.get(code);
                    // A join can be queued before the pulse has collected closed sockets.
                    if (room != null && room.defense != null) {
                        room.peers.values().stream().filter(peer -> expired(peer, p.lastSeen)).toList().forEach(this::disconnect);
                        if (room.peers.isEmpty()) room = null;
                    }
                    if (room == null) room = telegram.open(code, p.lastSeen);
                    if (room == null) throw new IllegalArgumentException("Room not found. Check your invite link.");
                }
                if (room.defense != null) {
                    p.defenseId = room.defense.join(p.id, p.auth.username, p.auth.userId);
                } else {
                    if (room.peers.values().stream().anyMatch(member -> member.auth != null && member.auth.userId == p.auth.userId))
                        throw new IllegalArgumentException("You are already in this room in another tab.");
                    Engine.Player joined = room.engine.join(p.id, p.auth.username, p.auth.userId);
                    joined.progress = p.auth.progress; joined.equipped = p.auth.progress.selectedFor(joined.kit.kind);
                }
                if (room.feed != null) telegram.joined(room.code);
                rooms.put(room.code, room); room.peers.put(p.id, p); p.room = room;
                p.auth.inRoom = true;
                boolean snapshot = room.defense == null && room.state() != Engine.State.LOBBY;
                p.send(json.writeValueAsString(Map.of("type", "welcome", "id", room.defense == null ? p.id : p.defenseId, "snapshot", snapshot, "binaryVersion", p.binaryVersion,
                        "canEditSettings", room.defense == null ? p.auth.canEditSettings() : p.auth.canEditDefense())));
                broadcast(room);
                if (snapshot) p.send(room.engine.snapshotFrame(p.binaryVersion == 2));
                return;
            }
            if (p.room == null) throw new IllegalArgumentException("Create or join a room first.");
            if (p.room.defense != null) { defenseCommand(p, type, m); return; }
            Engine e = p.room.engine;
            switch (type) {
                case "input" -> e.input(p.id, m.path("epoch").asInt(), m.path("seq").asInt(),
                    m.path("dx").asDouble(), m.path("dy").asDouble(), m.path("x").asDouble(), m.path("y").asDouble(), m.path("fire").asBoolean(), m.path("dash").asBoolean());
                case "settings" -> {
                    requireSettingsPermission(p);
                    e.configure(p.id, readSettings(m.path("settings"), e.settings)); broadcast(p.room);
                }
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
                case "upgrade" -> {
                    if (!m.path("epoch").isIntegralNumber() || !m.path("epoch").canConvertToInt()
                            || !m.path("wave").isIntegralNumber() || !m.path("wave").canConvertToInt() || !m.path("card").isTextual())
                        throw new IllegalArgumentException("Invalid upgrade choice.");
                    e.upgrades.choose(e, p.id, m.path("epoch").asInt(), m.path("wave").asInt(), m.path("card").asText());
                    broadcast(p.room);
                }
                case "start" -> {
                    for (Peer member : p.room.peers.values()) if (member.auth != null) e.players.get(member.id).progress = member.auth.progress;
                    e.start(p.id); broadcast(p.room); sendFrame(p.room);
                }
                case "surrender" -> { e.surrender(p.id); sendFrame(p.room); broadcast(p.room); }
                case "lobby" -> { e.lobby(p.id); broadcast(p.room); }
                default -> throw new IllegalArgumentException("Unknown message type.");
            }
        } catch (Exception ex) {
            String message = ex instanceof IllegalArgumentException ? ex.getMessage() : "Invalid message or settings.";
            try { p.send(json.writeValueAsString(Map.of("type", "error", "message", message))); } catch (Exception ignored) { p.closed = true; }
        }
    }
    private static int integer(JsonNode m, String field) {
        JsonNode value = m.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt()) throw new IllegalArgumentException("Invalid message or settings.");
        return value.intValue();
    }

    private static double coordinate(JsonNode m, String field) {
        JsonNode value = m.path(field);
        return value.isNumber() ? value.doubleValue() : Double.NaN;
    }

    private void defenseCommand(Peer p, String type, JsonNode m) throws com.fasterxml.jackson.core.JsonProcessingException {
        TowerDefense game = p.room.defense;
        switch (type) {
            case "team" -> game.choose(p.defenseId, integer(m, "team"));
            case "class" -> game.chooseClass(p.defenseId, m.path("class").asText());
            case "shuffle" -> game.shuffle(p.defenseId);
            case "start" -> {
                game.requireReset(p.defenseId);
                if (p.room.start != null) return;
                boolean training = m.path("training").booleanValue();
                if (authDatabase == null) game.start(p.defenseId, defenseContent, training);
                else {
                    var request = new PendingDefenseSettings(p, authDatabase.defenseSettings().toFuture());
                    p.room.start = new PendingDefenseStart(request, training);
                    return;
                }
            }
            case "defenseSettings", "saveDefenseSettings" -> {
                if (p.auth == null || !p.auth.canEditDefense())
                    throw new IllegalArgumentException("You do not have permission to change match settings.");
                if (game.state == Engine.State.PLAYING)
                    throw new IllegalArgumentException("Wait until the match ends.");
                if (p.room.start != null || p.settings != null) {
                    sendDefenseSettings(p, null);
                    return;
                }
                Mono<DefenseSettings> request;
                if (type.equals("defenseSettings")) request = authDatabase.defenseSettings();
                else {
                    DefenseSettings settings;
                    try {
                        settings = Objects.requireNonNull(DefenseSettings.JSON.treeToValue(m.path("settings"), DefenseSettings.class));
                    } catch (Exception ex) {
                        sendDefenseSettings(p, null);
                        return;
                    }
                    request = authDatabase.saveDefenseSettings(p.auth, settings);
                }
                p.settings = new PendingDefenseSettings(p, request.toFuture());
                return;
            }
            case "lobby" -> {
                if (p.room.start != null) return;
                game.reset(p.defenseId, false);
            }
            case "surrender" -> game.surrender(p.defenseId);
            case "pause" -> {
                if (!m.path("paused").isBoolean()) throw new IllegalArgumentException("Invalid message or settings.");
                game.pause(p.defenseId, integer(m, "epoch"), m.path("paused").booleanValue());
            }
            case "talent" -> {
                game.talent(p.defenseId, integer(m, "epoch"), m.path("action").asText(),
                        m.path("value").asText(), m.has("target") ? integer(m, "target") : -1);
                return;
            }
            case "build" -> {
                game.build(p.defenseId, integer(m, "epoch"), integer(m, "team"), integer(m, "cell"), m.path("tower").asText(), m.path("free").asBoolean(false));
                return;
            }
            case "upgradeTower" -> {
                game.upgrade(p.defenseId, integer(m, "epoch"), integer(m, "team"), integer(m, "cell"), integer(m, "level"));
                return;
            }
            case "targetTower" -> {
                game.target(p.defenseId, integer(m, "epoch"), integer(m, "team"), integer(m, "cell"), m.path("targeting").asText());
                return;
            }
            case "aimTower" -> {
                if (!m.path("direction").isNumber()) throw new IllegalArgumentException("Invalid message or settings.");
                game.aim(p.defenseId, integer(m, "epoch"), integer(m, "team"), integer(m, "cell"), m.path("direction").doubleValue());
                return;
            }
            case "sellTower" -> {
                game.sell(p.defenseId, integer(m, "epoch"), integer(m, "team"), integer(m, "cell"), integer(m, "level"));
                return;
            }
            case "buyMercenary" -> {
                game.buyMercenary(p.defenseId, integer(m, "epoch"), m.path("item").asText());
                return;
            }
            case "sendMercenary" -> {
                game.sendMercenary(p.defenseId, integer(m, "epoch"), integer(m, "slot"), m.path("item").asText(),
                        integer(m, "team"), integer(m, "route"), integer(m, "wave"));
                return;
            }
            case "buyOrb" -> {
                game.buyOrb(p.defenseId, integer(m, "epoch"), m.path("element").asText());
                return;
            }
            case "useOrb" -> {
                int epoch = integer(m, "epoch"), slot = integer(m, "slot");
                String element = m.path("element").asText();
                if (m.has("x") || m.has("y"))
                    game.useOrb(p.defenseId, epoch, slot, element, coordinate(m, "x"), coordinate(m, "y"));
                else game.useOrb(p.defenseId, epoch, slot, element);
                return;
            }
            case "moveItem" -> {
                game.moveItem(p.defenseId, integer(m, "epoch"), integer(m, "slot"), integer(m, "to"),
                        m.path("item").asText(), m.path("other").asText());
                return;
            }
            case "chooseItem" -> {
                game.chooseItem(p.defenseId, integer(m, "epoch"), m.path("item").asText());
                return;
            }
            case "useItem" -> {
                game.useItem(p.defenseId, integer(m, "epoch"), integer(m, "slot"), m.path("item").asText(),
                        integer(m, "team"), m.has("cell") ? integer(m, "cell") : -1,
                        m.has("level") ? integer(m, "level") : -1, m.has("to") ? integer(m, "to") : -1,
                        coordinate(m, "x"), coordinate(m, "y"));
                return;
            }
            case "fishCast" -> {
                p.send(json.writeValueAsString(game.cast(p.defenseId, integer(m, "epoch"), System.nanoTime())));
                return;
            }
            case "fishHook" -> {
                if (!m.path("elapsed").isNumber()) throw new IllegalArgumentException("Invalid message or settings.");
                p.send(json.writeValueAsString(game.hook(p.defenseId, integer(m, "attempt"), m.path("elapsed").doubleValue(), System.nanoTime())));
                return;
            }
            case "chat" -> {
                TowerDefense.Chat line = game.chat(p.defenseId, integer(m, "epoch"), m.path("scope").asText(), m.path("text").asText());
                if (line == null) return;
                // Every line fans out to the room, so the pace keeps the bounded output queues clear.
                long now = System.nanoTime();
                if (now - p.nextChat < 0) throw new IllegalArgumentException("You are sending messages too quickly.");
                p.nextChat = now + CHAT_INTERVAL;
                String text = json.writeValueAsString(line);
                for (Peer peer : p.room.peers.values()) if (game.hears(peer.defenseId, line)) peer.send(text);
                return;
            }
            case "move" -> {
                if (m.path("x").isNumber() && m.path("y").isNumber())
                    game.move(p.defenseId, integer(m, "epoch"), integer(m, "seq"), m.path("x").doubleValue(), m.path("y").doubleValue());
                return;
            }
            default -> throw new IllegalArgumentException("Unknown message type.");
        }
        broadcast(p.room);
    }

    // At most one editor request per peer and one start per room. Only the game loop consumes completions.
    private record PendingDefenseStart(PendingDefenseSettings request, boolean training) {}

    private record PendingDefenseSettings(Peer peer, CompletableFuture<DefenseSettings> result) {
        DefenseSettings completed() {
            try { return result.getNow(null); }
            catch (CompletionException ex) {
                System.err.println("Could not access defense settings: " + ex.getCause());
                return null;
            }
        }
    }

    private void sendDefenseSettings(Peer peer, DefenseSettings settings) {
        try {
            peer.send(json.writeValueAsString(settings == null ? Map.of("type", "defenseSettings", "failed", true)
                    : Map.of("type", "defenseSettings", "settings", settings)));
        } catch (Exception ex) { peer.closed = true; }
    }

    private void finishStart(Room room) throws com.fasterxml.jackson.core.JsonProcessingException {
        PendingDefenseStart start = room.start;
        if (!start.request.result.isDone()) return;
        room.start = null;
        Peer p = start.request.peer;
        if (p.closed || p.room != room || p.defenseId != room.defense.host || !p.auth.valid()) return;
        DefenseSettings settings = start.request.completed();
        if (settings == null) {
            p.send(json.writeValueAsString(Map.of("type", "error", "message", "Could not load defense settings.")));
            return;
        }
        room.defense.start(p.defenseId, settings.content(), start.training);
        broadcast(room);
    }

    private void requireSettingsPermission(Peer peer) {
        if (peer.auth == null || !peer.auth.canEditSettings())
            throw new IllegalArgumentException("You do not have permission to change match settings.");
    }
    private void progressCommitted(List<MetaProgress.Commit> commits) {
        if (!commands.offer(() -> {
            for (var commit : commits) for (Peer peer : peers.values()) {
                if (peer.auth == null || peer.auth.userId != commit.userId() || !peer.auth.valid()) continue;
                try { peer.send(json.writeValueAsString(Map.of("type", "achievements", "completed", commit.achievements(), "progress", commit.progress()))); }
                catch (Exception ex) { peer.closed = true; }
            }
        })) System.err.println("Could not enqueue achievement notifications.");
    }
    private Settings readSettings(JsonNode node, Settings previous) throws com.fasterxml.jackson.core.JsonProcessingException {
        return SettingsPatch.read(json, node, previous);
    }

    private static boolean expired(Peer p, long now) {
        return p.closed || p.auth != null && !p.auth.valid() || now - p.lastSeen > 20_000_000_000L
                || p.room == null && now - p.connected > 15_000_000_000L;
    }

    void pulse() {
        try {
            long now = System.nanoTime(); accumulator += Math.min(.1, (now - lastTick) / 1e9) * timeScale; lastTick = now;
            for (int i = 0; i < 2048; i++) { Runnable cmd = commands.poll(); if (cmd == null) break; cmd.run(); }
            for (Peer p : new ArrayList<>(peers.values())) {
                if (expired(p, now)) disconnect(p);
                else if (p.settings != null && p.settings.result.isDone()) {
                    sendDefenseSettings(p, p.settings.completed());
                    p.settings = null;
                }
            }
            for (Room room : rooms.values()) if (room.start != null) finishStart(room);
            int steps = 0;
            while (accumulator >= Engine.DT && steps++ < 5 * timeScale) {
                for (Room room : rooms.values()) {
                    if (room.defense != null) { stepDefense(room); continue; }
                    Engine e = room.engine; if (e.state != Engine.State.PLAYING) continue;
                    Engine.State before = e.state; int previousEpoch = e.epoch, previousUpgradeRevision = e.upgrades.revision, previousTick = e.tick, previousCountdown = e.startCountdown(); long begin = System.nanoTime(); e.step();
                    e.tickMs = (System.nanoTime() - begin) / 1e6;
                    if (previousEpoch != e.epoch) broadcast(room);
                    if (e.tick != previousTick && e.tick % 3 == 0 || before != e.state || previousUpgradeRevision != e.upgrades.revision || previousEpoch != e.epoch) { sendFrame(room); }
                    if (before != e.state || previousEpoch == e.epoch && (previousCountdown != e.startCountdown() || previousUpgradeRevision != e.upgrades.revision)) broadcast(room);
                }
                accumulator -= Engine.DT;
            }
            if (accumulator > .1 * timeScale) accumulator = 0;
            telegram.refresh(now);
            for (Room room : rooms.values()) updateMusic(room, System.nanoTime());
        } catch (Exception e) { System.err.println("Game loop failure: " + e); }
    }
    private void stepDefense(Room room) throws com.fasterxml.jackson.core.JsonProcessingException {
        TowerDefense game = room.defense;
        if (game.state != Engine.State.PLAYING || game.paused) return;
        game.step();
        if (game.dirty) broadcast(room);
        if (game.tick % 3 == 0 && game.state == Engine.State.PLAYING) {
            String text = json.writeValueAsString(game.frame(false));
            game.shots.clear();
            room.peers.values().forEach(peer -> peer.send(text));
        }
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
            if (r.feed != null && r.state() != Engine.State.PLAYING) TelegramRooms.publish(r);
            long now = System.nanoTime();
            refreshMusic(r, now);
            if (r.defense != null) {
                sendRoom(r, json.writeValueAsString(r.defense.snapshot(r.code, r.music.snapshot(now))));
                r.defense.dirty = false;
                return;
            }
            Engine e = r.engine;
            Map<String, Object> info = new LinkedHashMap<>(Map.of("type", "room", "code", r.code, "host", e.host,
                    "state", e.state.name(), "epoch", e.epoch, "elapsed", e.elapsed, "settings", e.settings, "encounter", e.encounter.id(),
                    "players", e.players.values().stream().map(p -> Map.of("id", p.id, "name", p.name, "inRound", p.inRound, "class", p.kit.kind.name(), "upgrades", e.upgrades.snapshot(e, p), "ability", p.equipped.name())).toList()));
            info.put("wave", e.wave);
            info.put("music", r.music.snapshot(now));
            info.put("choosingUpgrades", e.upgrades.active);
            info.put("startCountdown", e.startCountdown());
            info.put("mode", e.mode.name());
            info.put("selectedBoss", e.selectedBoss);
            info.put("matchResults", e.statistics.results());
            info.put("bossMaxHp", e.bossMaxHp());
            info.put("brunoMaxHp", e.combat().brunoHp());
            sendRoom(r, json.writeValueAsString(info));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private void sendRoom(Room r, String message) {
        boolean inMatch = r.state() != Engine.State.LOBBY;
        r.peers.values().forEach(p -> { if (p.auth != null) p.auth.inMatch = inMatch; p.send(message); });
    }
    private void updateMusic(Room room, long now) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (!refreshMusic(room, now)) return;
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("type", "music"); message.put("music", room.music.snapshot(now));
        String text = json.writeValueAsString(message);
        room.peers.values().forEach(peer -> peer.send(text));
    }
    private boolean refreshMusic(Room room, long now) {
        if (room.state() != Engine.State.PLAYING) return room.music.stop();
        if (room.defense != null) return room.music.update(null, room.defense.epoch, now);
        Engine e = room.engine;
        return room.music.update(e.encounter.id(), e.epoch, now);
    }
    void disconnect(Peer p) {
        p.closed = true;
        peers.remove(p.id); p.output.tryEmitComplete();
        leaveRoom(p);
    }
    private void leaveRoom(Peer p) {
        if (p.auth != null) { p.auth.inRoom = false; p.auth.inMatch = false; }
        if (p.room != null) {
            Room room = p.room; room.peers.remove(p.id); p.room = null;
            if (room.defense != null) room.defense.leave(p.defenseId); else room.engine.leave(p.id);
            if (room.peers.isEmpty()) {
                rooms.remove(room.code);
                if (room.defense != null) room.defense.abandon();
                if (room.feed != null) room.feed.close();
            } else broadcast(room);
        }
    }
    Room newRoom(String game, String code) {
        Room room = switch (game) {
            case "CLASSIC" -> new Room(new Engine(results -> authDatabase.recordMatch(results)
                    .subscribe(this::progressCommitted, error -> System.err.println("Could not save completed match statistics: " + error))));
            case "TOWER_DEFENSE" -> new Room(new TowerDefense(defenseContent, results -> {
                if (authDatabase != null) authDatabase.recordDefense(results)
                        .subscribe(null, error -> System.err.println("Could not save completed Tower Defense statistics: " + error));
            }));
            default -> throw new IllegalArgumentException("Unknown match mode.");
        };
        var musicRandom = new Random(random.nextLong());
        room.music = room.defense == null ? new MusicPlayback(musicCatalog, musicRandom)
                : MusicPlayback.shuffled(musicCatalog, musicRandom);
        room.code = code;
        return room;
    }
    String freeCode() {
        String code;
        do { code = code(); } while (rooms.containsKey(code) || telegram.reserved(code));
        return code;
    }
    String code() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; StringBuilder result = new StringBuilder();
        for (int i = 0; i < 6; i++) result.append(alphabet.charAt(random.nextInt(alphabet.length())));
        return result.toString();
    }
    @PreDestroy public void shutdown() { loop.shutdownNow(); }
}
