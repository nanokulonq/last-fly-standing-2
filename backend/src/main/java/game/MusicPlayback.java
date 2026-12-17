package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;

/** Room-owned presentation clock. An epoch spans a Classic wave or a whole defense match. */
final class MusicPlayback {
    record Track(String id, double duration) {}
    record State(String track, long serial, double position, boolean loop) {}

    private static final Map<String, String> BOSS_PREFIXES = Map.of(
            "timur", Encounters.TIMUR.id(), "vlad", Encounters.VLAD.id(),
            "zhukov", Encounters.KIRILL.id(), "mentor", Encounters.MENTOR.id());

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

    private final List<Track> playlist = new ArrayList<>();
    private final Map<String, Track> themes = new HashMap<>();
    private final Random random;
    private final ArrayDeque<Track> queue = new ArrayDeque<>();
    private Track current, previous;
    private int playbackEpoch = -1;
    private boolean loop;
    private long started, serial;

    private MusicPlayback(Random random) {
        this.random = random;
    }

    static MusicPlayback shuffled(List<Track> tracks, Random random) {
        var music = new MusicPlayback(random);
        music.playlist.addAll(tracks);
        return music;
    }

    MusicPlayback(List<Track> tracks, Random random) {
        this(random);
        for (var track : tracks) {
            String filename = track.id().substring(track.id().lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            String encounter = BOSS_PREFIXES.entrySet().stream().filter(entry -> filename.startsWith(entry.getKey()))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            if (encounter == null) playlist.add(track);
            else themes.putIfAbsent(encounter, track);
        }
    }

    boolean stop() {
        boolean changed = current != null;
        current = null; queue.clear(); playbackEpoch = -1; loop = false;
        return changed;
    }

    boolean update(String encounter, int epoch, long now) {
        if (epoch != playbackEpoch) {
            boolean changed = current != null;
            playbackEpoch = epoch; queue.clear();
            Track theme = encounter == null ? null : themes.get(encounter);
            current = null;
            loop = theme != null;
            if (loop) select(theme, now);
            else if (!playlist.isEmpty()) next(now);
            return changed || current != null;
        }
        if (current != null && !loop && (now - started) / 1e9 >= current.duration()) { next(now); return true; }
        return false;
    }

    State snapshot(long now) {
        return current == null ? null : new State(current.id(), serial, Math.max(0, (now - started) / 1e9), loop);
    }

    private void next(long now) {
        if (queue.isEmpty()) {
            var cycle = new ArrayList<>(playlist);
            Collections.shuffle(cycle, random);
            if (cycle.size() > 1 && cycle.getFirst().equals(previous))
                Collections.swap(cycle, 0, 1 + random.nextInt(cycle.size() - 1));
            queue.addAll(cycle);
        }
        previous = queue.removeFirst();
        select(previous, now);
    }

    private void select(Track track, long now) {
        current = track;
        started = now;
        serial++;
    }
}
