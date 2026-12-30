package lfs.telegram;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** A small immutable projection. The bot never sees mutable world state or account IDs. */
public record RoomCard(String code, boolean defense, int capacity, Phase phase,
                       int wave, String boss, boolean singleBoss, boolean choosing,
                       boolean training, boolean preparing, int seconds, int clearedWaves,
                       List<Player> players, List<Result> results) {
    public enum Phase { LOBBY, PLAYING, DEFEAT, VICTORY }
    public record Player(String name, String kind, boolean host, int team, boolean waiting,
                         boolean alive, boolean online, int gold, List<String> slots) {}
    public record Result(String name, int team, double damage, double survivalSeconds,
                         double earned, int catches, int chances) {}

    public RoomCard {
        players = List.copyOf(players);
        results = List.copyOf(results);
    }

    public static RoomCard empty(String code, boolean defense, int capacity) {
        return new RoomCard(code, defense, capacity, Phase.LOBBY, 0, "", false, false,
                false, false, 0, 0, List.of(), List.of());
    }

    /** Single writer on the simulation thread, one latest value per room. */
    public static final class Feed {
        private volatile RoomCard latest;
        private volatile boolean closed;
        private volatile boolean detached;
        public Feed(RoomCard initial) { latest = initial; }
        public RoomCard latest() { return latest; }
        public void publish(RoomCard next) { if (!latest.equals(next)) latest = next; }
        public void close() { closed = true; }
        public boolean closed() { return closed; }
        public boolean detached() { return detached; }
        void detach() { detached = true; }
    }

    @FunctionalInterface
    public interface Rooms {
        CompletableFuture<Feed> reserve(boolean defense);
    }
}
