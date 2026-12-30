package game;

import lfs.telegram.RoomCard;
import lfs.telegram.RoomCard.*;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;

import static game.DefenseContent.TEAMS;
import static game.DefenseContent.TEAM_SIZE;

/** Game-loop side of /lfs. A reservation has no engine, peers, host or game account. */
final class TelegramRooms implements RoomCard.Rooms {
    static final int CAPACITY = TEAMS * TEAM_SIZE;
    static final long RESERVATION_LIFETIME = Duration.ofMinutes(15).toNanos();
    private record Invitation(Feed feed, long deadline) {}
    private final Map<String, Invitation> invitations = new HashMap<>();
    private final GameServer server;
    private long nextRefresh;

    TelegramRooms(GameServer server) { this.server = server; }

    @Override public CompletableFuture<Feed> reserve(boolean defense) {
        var result = new CompletableFuture<Feed>();
        if (!server.commands.offer(() -> {
            if (result.isDone()) return;
            if (invitations.size() >= 16 || full()) { result.complete(null); return; }
            String code = server.freeCode();
            Feed feed = new Feed(RoomCard.empty(code, defense, defense ? CAPACITY : Engine.MAX_PLAYERS));
            invitations.put(code, new Invitation(feed, System.nanoTime() + RESERVATION_LIFETIME));
            if (!result.complete(feed)) invitations.remove(code);
        })) result.complete(null);
        return result;
    }

    boolean full() { return server.rooms.size() + invitations.size() >= 64; }
    boolean reserved(String code) { return invitations.containsKey(code); }

    GameServer.Room open(String code, long now) {
        Invitation invitation = invitations.get(code);
        if (invitation == null || expired(invitation, now)) return null;
        GameServer.Room room = server.newRoom(invitation.feed.latest().defense() ? "TOWER_DEFENSE" : "CLASSIC", code);
        room.feed = invitation.feed;
        return room;
    }

    void joined(String code) { invitations.remove(code); }

    private boolean expired(Invitation invitation, long now) {
        return now - invitation.deadline >= 0 || invitation.feed.detached();
    }

    void refresh(long now) {
        if (now - nextRefresh < 0) return;
        nextRefresh = now + 500_000_000L;
        if (!invitations.isEmpty()) invitations.values().removeIf(invitation -> {
            if (!expired(invitation, now)) return false;
            invitation.feed.close();
            return true;
        });
        for (var room : server.rooms.values()) if (room.feed != null) publish(room);
    }

    static void publish(GameServer.Room room) {
        if (room.feed == null) return;
        if (room.feed.detached()) { room.feed = null; return; }
        room.feed.publish(room.defense == null ? classic(room.code, room.engine) : defense(room.code, room.defense));
    }

    static RoomCard classic(String code, Engine e) {
        boolean playing = e.state == Engine.State.PLAYING;
        var players = e.players.values().stream().map(p -> new Player(p.name, p.kit.kind.name(), p.id == e.host,
                playing && !p.inRound ? -1 : 0, playing && !p.inRound, p.alive(), true, 0, List.of())).toList();
        var results = e.statistics.results().stream().map(r ->
                new Result(r.name(), 0, r.damage(), r.survivalSeconds(), 0, 0, 0)).toList();
        return new RoomCard(code, false, Engine.MAX_PLAYERS, Phase.valueOf(e.state.name()), e.wave, e.encounter.id(),
                e.mode == Engine.MatchMode.BOSS, e.upgrades.active, false, false,
                playing ? 0 : (int) e.elapsed, e.clearedWaves, players, results);
    }

    static RoomCard defense(String code, TowerDefense game) {
        var players = new ArrayList<Player>();
        for (var m : game.members.values()) {
            var slots = new ArrayList<String>(DefenseItems.EQUIPPED);
            if (game.state == Engine.State.PLAYING && m.team >= 0) {
                for (int i = 0; i < DefenseItems.EQUIPPED; i++) {
                    var item = m.items.slots[i];
                    var spin = m.items.spin;
                    boolean hidden = spin != null && game.tick < spin.until() && item == spin.item();
                    slots.add(item == null ? "" : hidden ? "?" : item.name());
                }
            }
            players.add(new Player(m.name, m.flyClass.name(), game.host == m.id, m.team, m.team < 0,
                    game.active(m), m.online, m.waveStartGold, List.copyOf(slots)));
        }
        var results = game.results().stream().map(r ->
                new Result(r.name(), r.team(), r.damageDealt(), 0, r.goldEarned(), r.catches(), r.fishingChances())).toList();
        return new RoomCard(code, true, CAPACITY, Phase.valueOf(game.state.name()), game.wave, "", false, false,
                game.training(), game.spawnAt != 0, 0, 0, players, results);
    }
}
