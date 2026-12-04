package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;

/** Room-owned presentation clock, independent of simulation pauses and wave epochs. */
final class MusicPlayback {
    record Track(String id, double duration) {}
    record State(String track, long serial, double position) {}

    static List<Track> loadCatalog() {
        try (var input = MusicPlayback.class.getResourceAsStream("/static/music-catalog.json")) {
            if (input == null) return List.of();
            var tracks = new ObjectMapper().readValue(input, Track[].class);
            var ids = new HashSet<String>();
            for (var track : tracks) {
                if (track.id() == null || track.id().isBlank() || !ids.add(track.id())
                        || !Double.isFinite(track.duration()) || track.duration() <= 0)
                    throw new IOException("Invalid music catalog");
            }
            return List.of(tracks);
        } catch (IOException ex) { throw new IllegalStateException("Could not load music catalog", ex); }
    }

    private final List<Track> tracks;
    private final Random random;
    private final ArrayDeque<Track> queue = new ArrayDeque<>();
    private Track current, previous;
    private long started, serial;

    MusicPlayback(List<Track> tracks, Random random) { this.tracks = List.copyOf(tracks); this.random = random; }

    void start(long now) {
        queue.clear(); current = null;
        if (!tracks.isEmpty()) next(now);
    }

    boolean update(boolean playing, long now) {
        if (!playing) {
            boolean changed = current != null;
            current = null; queue.clear();
            return changed;
        }
        if (tracks.isEmpty()) return false;
        if (current == null || (now - started) / 1e9 >= current.duration()) { next(now); return true; }
        return false;
    }

    State snapshot(long now) {
        return current == null ? null : new State(current.id(), serial, Math.max(0, (now - started) / 1e9));
    }

    private void next(long now) {
        if (queue.isEmpty()) {
            var cycle = new ArrayList<>(tracks);
            Collections.shuffle(cycle, random);
            if (cycle.size() > 1 && cycle.getFirst().equals(previous))
                Collections.swap(cycle, 0, 1 + random.nextInt(cycle.size() - 1));
            queue.addAll(cycle);
        }
        current = queue.removeFirst(); previous = current; started = now; serial++;
    }
}
