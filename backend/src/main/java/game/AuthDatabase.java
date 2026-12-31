package game;

import jakarta.annotation.PreDestroy;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;

@Component
final class AuthDatabase {
    private static final String LOCAL_ISSUER = "urn:last-fly-standing:local";
    private static final String LOCAL_USERNAME = "Test Fly";
    record User(long id, String username, String role) {}
    record Login(String token, AuthSession session) {}
    record Statistics(int maxWave, long totalWaves, double damage, long deaths, long kills) {}
    record DefenseStatistics(int maxWave, long totalWaves, double damage, double gold, long catches, long matches) {}
    record LeaderboardEntry<T>(long id, String username, T statistics) {}
    private interface RowReader<T> { T read(ResultSet r) throws SQLException; }

    enum StatisticMetric {
        maxWave("s.max_wave"), totalWaves("s.total_waves"), damage("s.damage"),
        deaths("s.deaths"), kills("s.kills"), kd("CAST(s.kills AS REAL) / MAX(s.deaths, 1)");
        final String order;
        StatisticMetric(String order) { this.order = order; }
    }
    enum DefenseMetric {
        maxWave("s.max_wave"), totalWaves("s.total_waves"), damage("s.damage"),
        gold("s.gold"), catches("s.catches"), matches("s.matches");
        final String order;
        DefenseMetric(String order) { this.order = order; }
    }
    private final String url;
    final DefenseSettings initialDefenseSettings;
    private final SecureRandom random = new SecureRandom();
    private final Scheduler io = Schedulers.newBoundedElastic(1, 128, "auth-database");
    private final Map<String, Set<AuthSession>> sockets = new ConcurrentHashMap<>();
    /** Notified on the database worker after a committed arsenal selection refreshed the attached sockets. */
    volatile java.util.function.LongConsumer selectionListener;

    @org.springframework.beans.factory.annotation.Autowired
    AuthDatabase(AuthSettings settings, @Value("${game.td.enemy-hp-multiplier}") double multiplier) {
        this(settings.database, DefenseBalance.defaults(multiplier));
    }
    AuthDatabase(AuthSettings settings) { this(settings.database); }
    AuthDatabase(Path database) { this(database, DefenseBalance.DEFAULT); }
    AuthDatabase(Path database, DefenseBalance defaults) {
        try {
            Files.createDirectories(database.toAbsolutePath().getParent());
            url = "jdbc:sqlite:" + database.toAbsolutePath();
            try (Connection c = connection(); Statement s = c.createStatement()) { s.execute("PRAGMA journal_mode=WAL"); }
            Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration")
                    .cleanDisabled(true).validateMigrationNaming(true).load().migrate();
            String seed = DefenseSettings.JSON.writeValueAsString(defaults);
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement(
                    "INSERT OR IGNORE INTO defense_balance(id, settings) VALUES (1, ?)")) {
                p.setString(1, seed);
                p.executeUpdate();
            }
            // Older saves share one Hydrocannon push distance between all levels.
            try (Connection c = connection(); Statement s = c.createStatement()) {
                s.executeUpdate("""
                        UPDATE defense_balance SET settings=json_set(settings, '$.engineerSkills.pushDistance', json_array(
                            json_extract(settings,'$.engineerSkills.pushDistance'), json_extract(settings,'$.engineerSkills.pushDistance'),
                            json_extract(settings,'$.engineerSkills.pushDistance'), json_extract(settings,'$.engineerSkills.pushDistance')))
                        WHERE id=1 AND json_type(settings,'$.engineerSkills.pushDistance')='integer'
                        """);
            }
            // Fill missing balance fields in legacy saves without replacing edits.
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("""
                    UPDATE defense_balance SET settings=json_patch(?, CASE
                        WHEN json_array_length(settings,'$.orbCosts')=3
                        THEN json_insert(settings,'$.orbCosts[#]',?,'$.orbCosts[#]',?)
                        WHEN json_array_length(settings,'$.orbCosts')=4
                        THEN json_insert(settings,'$.orbCosts[#]',?)
                        ELSE settings END)
                    WHERE id=1 AND json_type(settings,'$.fire')='array'
                      AND (json_type(settings,'$.physical') IS NULL OR
                           json_type(settings,'$.dual.RAILGUN') IS NULL OR
                           json_type(settings,'$.dual.FLAMETHROWER') IS NULL OR
                           json_type(settings,'$.dual.CRYOCANNON') IS NULL OR
                           json_type(settings,'$.dual.HYDROCANNON') IS NULL OR
                           json_array_length(settings,'$.orbCosts') IN (3,4) OR
                           json_type(settings,'$.neutral') IS NULL OR
                           json_type(settings,'$.dual.CRUCIBLE') IS NULL OR
                           json_type(settings,'$.dual.STATUE') IS NULL OR
                           json_type(settings,'$.dual.ELECTROLYSIS') IS NULL OR
                           json_type(settings,'$.dual.ACID') IS NULL OR
                           json_type(settings,'$.dual.MINT') IS NULL OR
                           json_type(settings,'$.dual') IS NULL OR
                           json_type(settings,'$.triple') IS NULL OR
                           json_type(settings,'$.synthesizer') IS NULL OR
                           json_type(settings,'$.tripleSkills') IS NULL OR
                           json_type(settings,'$.orbCosts') IS NULL OR
                           json_type(settings,'$.elementals.PHYSICAL') IS NULL OR
                           json_type(settings,'$.elementals.NEUTRAL') IS NULL OR
                           json_type(settings,'$.mentorSkills') IS NULL OR
                           json_type(settings,'$.mintPool') IS NULL OR
                           json_type(settings,'$.alchemyGold') IS NULL OR
                           json_type(settings,'$.engineerSkills') IS NULL OR
                           json_type(settings,'$.mercenaries') IS NULL OR
                           json_type(settings,'$.talents.saveCooldownWaves') IS NULL OR
                           json_type(settings,'$.slowPercent') IS NULL OR
                           json_type(settings,'$.items') IS NULL OR
                           json_type(settings,'$.items.logicCooldown') IS NULL OR
                           json_type(settings,'$.armorPercent') IS NULL OR
                           json_type(settings,'$.interestSeconds') IS NULL OR
                           json_type(settings,'$.enemyHpMultiplier') IS NULL OR
                           json_type(settings,'$.enemyGold') IS NULL OR
                           (json_type(settings,'$.water') IS NULL AND json_type(settings,'$.electric') IS NULL
                            AND json_type(settings,'$.frost') IS NULL))
                    """)) {
                p.setString(1, seed);
                p.setInt(2, defaults.orbCosts().get(3));
                p.setInt(3, defaults.orbCosts().get(4));
                p.setInt(4, defaults.orbCosts().get(4));
                p.executeUpdate();
            }
            initialDefenseSettings = readDefenseSettings(true);
        } catch (Exception ex) { throw new IllegalStateException("Could not initialize the account database.", ex); }
    }
    Connection connection() throws SQLException {
        Connection c = DriverManager.getConnection(url);
        try (Statement s = c.createStatement()) { s.execute("PRAGMA foreign_keys=ON"); s.execute("PRAGMA busy_timeout=5000"); }
        catch (SQLException ex) { c.close(); throw ex; }
        return c;
    }
    <T> Mono<T> execute(Callable<T> action) { return Mono.fromCallable(action).subscribeOn(io); }

    private DefenseSettings readDefenseSettings(boolean startup) throws Exception {
        try (Connection c = connection(); Statement s = c.createStatement()) {
            DefenseBalance balance;
            try (ResultSet rows = s.executeQuery("SELECT settings, waves FROM defense_balance WHERE id=1")) {
                if (!rows.next()) throw new SQLException("Missing defense balance");
                balance = DefenseSettings.JSON.readValue(rows.getString(1), DefenseBalance.class);
                String waves = rows.getString(2);
                if (waves != null) return DefenseSettings.fromStored(balance,
                        DefenseSettings.JSON.readValue(waves, DefenseWaves.Definition[].class));
            }
            if (!startup) throw new SQLException("Missing defense waves");
            DefenseSettings initial = DefenseWaves.load(balance);
            try (PreparedStatement p = c.prepareStatement("UPDATE defense_balance SET waves=? WHERE id=1")) {
                p.setString(1, DefenseSettings.JSON.writeValueAsString(initial.waves()));
                p.executeUpdate();
            }
            return initial;
        }
    }

    Mono<DefenseSettings> defenseSettings() {
        return execute(() -> readDefenseSettings(false));
    }

    Mono<DefenseSettings> saveDefenseSettings(AuthSession auth, DefenseSettings settings) {
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement(
                    "UPDATE defense_balance SET settings=?, waves=? WHERE id=1")) {
                if (!auth.canEditDefense()) throw new AuthFailure(403, "You do not have permission to change match settings.");
                p.setString(1, DefenseSettings.JSON.writeValueAsString(settings.balance()));
                p.setString(2, DefenseSettings.JSON.writeValueAsString(settings.waves()));
                if (p.executeUpdate() != 1) throw new SQLException("Missing defense balance");
                return settings;
            }
        });
    }
    String randomToken() { byte[] bytes = new byte[32]; random.nextBytes(bytes); return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException(ex); }
    }
    static boolean same(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
    Mono<Login> login(String issuer, String subject, String previousToken) {
        return login(issuer, subject, previousToken, null);
    }
    Mono<Login> loginLocal(String previousToken) {
        return login(LOCAL_ISSUER, "test", previousToken, LOCAL_USERNAME);
    }
    private Mono<Login> login(String issuer, String subject, String previousToken, String initialUsername) {
        return execute(() -> {
            long now = Instant.now().getEpochSecond();
            String token = randomToken(), csrf = randomToken(), tokenHash = hash(token);
            try (Connection c = connection()) {
                c.setAutoCommit(false);
                try {
                    try (PreparedStatement p = c.prepareStatement("INSERT INTO users(telegram_issuer,telegram_sub,created_at,last_login_at) VALUES(?,?,?,?) ON CONFLICT(telegram_issuer,telegram_sub) DO UPDATE SET last_login_at=excluded.last_login_at")) {
                        p.setString(1, issuer); p.setString(2, subject); p.setLong(3, now); p.setLong(4, now); p.executeUpdate();
                    }
                    if (initialUsername != null) {
                        String key = usernameKey(initialUsername);
                        try (PreparedStatement p = c.prepareStatement("""
                                UPDATE users SET username=?,username_normalized=?
                                WHERE telegram_issuer=? AND telegram_sub=? AND username IS NULL
                                AND NOT EXISTS (SELECT 1 FROM users WHERE username_normalized=?)
                                """)) {
                            p.setString(1, initialUsername); p.setString(2, key); p.setString(3, issuer); p.setString(4, subject);
                            p.setString(5, key); p.executeUpdate();
                        }
                    }
                    User user;
                    try (PreparedStatement p = c.prepareStatement("SELECT id,username,role FROM users WHERE telegram_issuer=? AND telegram_sub=?")) {
                        p.setString(1, issuer); p.setString(2, subject);
                        try (ResultSet r = p.executeQuery()) { if (!r.next()) throw new SQLException("Missing account"); user = new User(r.getLong(1), r.getString(2), r.getString(3)); }
                    }
                    try (PreparedStatement p = c.prepareStatement("DELETE FROM sessions WHERE expires_at<=? OR token_hash=?")) {
                        p.setLong(1, now); p.setString(2, previousToken == null ? "" : hash(previousToken)); p.executeUpdate();
                    }
                    try (PreparedStatement p = c.prepareStatement("INSERT INTO sessions VALUES(?,?,?,?,?)")) {
                        p.setString(1, tokenHash); p.setLong(2, user.id()); p.setString(3, csrf); p.setLong(4, now); p.setLong(5, now + AuthSettings.SESSION_SECONDS); p.executeUpdate();
                    }
                    c.commit();
                    if (previousToken != null) revokeSockets(hash(previousToken));
                    return new Login(token, new AuthSession(tokenHash, csrf, user.id(), user.username(), user.role(),
                            now + AuthSettings.SESSION_SECONDS, LOCAL_ISSUER.equals(issuer)));
                } catch (Exception ex) { c.rollback(); throw ex; }
            }
        });
    }
    Mono<AuthSession> authenticate(String token, boolean socket) {
        return authenticate(token, socket, true);
    }
    Mono<AuthSession> authenticate(String token, boolean socket, boolean allowLocal) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) return Mono.empty();
        return authenticateHash(hash(token), socket, allowLocal);
    }
    Mono<AuthSession> attachSocket(AuthSession verified) { return authenticateHash(verified.tokenHash, true, verified.localTestAccount); }
    private Mono<AuthSession> authenticateHash(String tokenHash, boolean socket, boolean allowLocal) {
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("""
                    SELECT u.id,u.username,u.role,s.csrf_token,s.expires_at,u.telegram_issuer
                    FROM sessions s JOIN users u ON u.id=s.user_id
                    WHERE s.token_hash=? AND s.expires_at>? AND (? OR u.telegram_issuer<>?)
                    """)) {
                p.setString(1, tokenHash); p.setLong(2, Instant.now().getEpochSecond());
                p.setBoolean(3, allowLocal); p.setString(4, LOCAL_ISSUER);
                try (ResultSet r = p.executeQuery()) {
                    if (!r.next()) return null;
                    AuthSession auth = new AuthSession(tokenHash, r.getString(4), r.getLong(1), r.getString(2), r.getString(3),
                            r.getLong(5), LOCAL_ISSUER.equals(r.getString(6)));
                    auth.progress = progress(c, auth.userId);
                    if (socket) sockets.computeIfAbsent(tokenHash, ignored -> ConcurrentHashMap.newKeySet()).add(auth);
                    return auth;
                }
            }
        });
    }
    void release(AuthSession auth) {
        sockets.computeIfPresent(auth.tokenHash, (key, values) -> { values.remove(auth); return values.isEmpty() ? null : values; });
    }
    Mono<Boolean> logout(AuthSession auth) {
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("DELETE FROM sessions WHERE token_hash=?")) { p.setString(1, auth.tokenHash); p.executeUpdate(); }
            revokeSockets(auth.tokenHash); return true;
        });
    }
    private void revokeSockets(String tokenHash) {
        Set<AuthSession> active = sockets.remove(tokenHash);
        if (active != null) active.forEach(auth -> auth.revoked = true);
    }
    static final int USERNAME_MIN = 2, USERNAME_MAX = 20;
    static final String USERNAME_ERROR = "Username must be 2–20 characters without invisible characters or repeated spaces.";

    /** Returns the NFC display spelling, or null when the name is empty, too long or contains invisible/unsafe code points. */
    static String username(String value) {
        if (value == null) return null;
        String name = Normalizer.normalize(value, Normalizer.Form.NFC).strip();
        int length = name.codePointCount(0, name.length());
        if (length < USERNAME_MIN || length > USERNAME_MAX || name.contains("  ")) return null;
        for (int i = 0; i < name.length(); ) {
            int point = name.codePointAt(i); i += Character.charCount(point);
            switch (Character.getType(point)) {
                case Character.CONTROL, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
                     Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> { return null; }
                // Zero-width joiner composes emoji; other format characters hide or reorder text.
                case Character.FORMAT -> { if (point != 0x200D) return null; }
                case Character.SPACE_SEPARATOR -> { if (point != ' ') return null; }
                default -> { }
            }
        }
        return name;
    }
    /** Uniqueness key: compatibility-folded and lowercased, so `Fly`, `fLY` and full-width `Ｆｌｙ` collide. */
    static String usernameKey(String username) {
        return Normalizer.normalize(username, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }
    /** Sets the first username or renames a completed profile. Live room members keep their name until they rejoin. */
    Mono<User> chooseUsername(AuthSession auth, String value) {
        String username = username(value);
        if (username == null) return Mono.error(new AuthFailure(400, USERNAME_ERROR));
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("UPDATE users SET username=?,username_normalized=? WHERE id=? AND EXISTS (SELECT 1 FROM sessions WHERE token_hash=? AND expires_at>?)")) {
                p.setString(1, username); p.setString(2, usernameKey(username)); p.setLong(3, auth.userId); p.setString(4, auth.tokenHash); p.setLong(5, Instant.now().getEpochSecond());
                try { if (p.executeUpdate() != 1) throw new AuthFailure(401, "Please sign in."); }
                catch (SQLException ex) { if (ex.getErrorCode() == 19) throw new AuthFailure(409, "This username is already taken."); throw ex; }
                return new User(auth.userId, username, auth.role);
            }
        });
    }
    private Statistics statistics(ResultSet r) throws SQLException {
        return new Statistics(r.getInt("max_wave"), r.getLong("total_waves"), r.getDouble("damage"), r.getLong("deaths"), r.getLong("kills"));
    }
    Mono<Statistics> statistics(long userId) {
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("SELECT max_wave,total_waves,damage,deaths,kills FROM player_statistics WHERE user_id=?")) {
                p.setLong(1, userId);
                try (ResultSet r = p.executeQuery()) { return r.next() ? statistics(r) : new Statistics(0, 0, 0, 0, 0); }
            }
        });
    }
    private DefenseStatistics defenseStatistics(ResultSet r) throws SQLException {
        return new DefenseStatistics(r.getInt("max_wave"), r.getLong("total_waves"), r.getDouble("damage"),
                r.getDouble("gold"), r.getLong("catches"), r.getLong("matches"));
    }
    Mono<DefenseStatistics> defenseStatistics(long userId) {
        return execute(() -> {
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("SELECT * FROM defense_statistics WHERE user_id=?")) {
                p.setLong(1, userId);
                try (ResultSet r = p.executeQuery()) { return r.next() ? defenseStatistics(r) : new DefenseStatistics(0, 0, 0, 0, 0, 0); }
            }
        });
    }
    Mono<List<LeaderboardEntry<Statistics>>> leaderboard(StatisticMetric metric) {
        return leaderboard("player_statistics", metric.order, this::statistics);
    }
    Mono<List<LeaderboardEntry<DefenseStatistics>>> defenseLeaderboard(DefenseMetric metric) {
        return leaderboard("defense_statistics", metric.order, this::defenseStatistics);
    }
    private <T> Mono<List<LeaderboardEntry<T>>> leaderboard(String table, String order, RowReader<T> reader) {
        return execute(() -> {
            List<LeaderboardEntry<T>> entries = new ArrayList<>();
            // Only fixed tables and enum-owned expressions enter SQL; requests cannot supply a column or limit.
            try (Connection c = connection(); PreparedStatement p = c.prepareStatement("""
                    SELECT u.id,u.username,s.*
                    FROM %s s JOIN users u ON u.id=s.user_id
                    WHERE u.username IS NOT NULL
                    ORDER BY %s DESC,u.id ASC LIMIT 100
                    """.formatted(table, order)); ResultSet r = p.executeQuery()) {
                while (r.next()) entries.add(new LeaderboardEntry<>(r.getLong("id"), r.getString("username"), reader.read(r)));
            }
            return List.copyOf(entries);
        });
    }
    private MetaProgress.State progress(Connection c, long userId) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("""
                SELECT slow_ticks,shots,selected,symbiote_heart_healing,symbiote_healing,symbiote_hearts,selected_symbiote,volt_full_ticks,
                       volt_dash_charges,selected_volt,ace_hits,ace_full_ticks,ace_full_hits,selected_ace,ace_dashes,ace_dash_hits,ace_echo_hits,
                       queen_companion_hits,queen_empty_hits,queen_full_ticks,queen_survived_hits,selected_queen,
                       ace_orbit_hits,ace_launch_hits,ace_full_salvos
                FROM meta_progress WHERE user_id=?
                """)) {
            p.setLong(1, userId);
            try (ResultSet r = p.executeQuery()) {
                return r.next() ? new MetaProgress.State(r.getLong(1), r.getLong(2), MetaProgress.Node.valueOf(r.getString(3)),
                        r.getLong(4), r.getLong(5), r.getLong(6), MetaProgress.Node.valueOf(r.getString(7)),
                        r.getLong(8), r.getLong(9), MetaProgress.Node.valueOf(r.getString(10)),
                        r.getLong(11), r.getLong(12), r.getLong(13), MetaProgress.Node.valueOf(r.getString(14)),
                        r.getLong(15), r.getLong(16), r.getLong(17), r.getLong(18), r.getLong(19), r.getLong(20), r.getLong(21),
                        MetaProgress.Node.valueOf(r.getString(22)), r.getLong(23), r.getLong(24), r.getLong(25)) : MetaProgress.State.EMPTY;
            }
        }
    }
    Mono<MetaProgress.State> progress(long userId) {
        return execute(() -> { try (Connection c = connection()) { return progress(c, userId); } });
    }
    private void refreshProgress(long userId, MetaProgress.State state) {
        sockets.values().forEach(values -> values.forEach(auth -> { if (auth.userId == userId) auth.progress = state; }));
    }
    Mono<MetaProgress.State> selectProgress(long userId, String selection) {
        final MetaProgress.Node node;
        try { node = MetaProgress.Node.valueOf(selection); }
        catch (IllegalArgumentException | NullPointerException ex) { return Mono.error(new AuthFailure(400, "Unknown ability upgrade.")); }
        return execute(() -> {
            try (Connection c = connection()) {
                c.setAutoCommit(false);
                try {
                    MetaProgress.State old = progress(c, userId);
                    if (!old.unlocked(node)) throw new AuthFailure(409, "This ability upgrade is locked.");
                    // Lobbies may change the loadout; a running match or its results keep the captured one.
                    if (sockets.values().stream().flatMap(Set::stream).anyMatch(a -> a.userId == userId && a.valid() && a.inRoom && a.inMatch))
                        throw new AuthFailure(409, "Return to the lobby before changing abilities.");
                    String column = node.queen() ? "selected_queen" : node.ace() ? "selected_ace" : node.volt() ? "selected_volt"
                            : node.symbiote() ? "selected_symbiote" : "selected";
                    try (PreparedStatement p = c.prepareStatement("INSERT INTO meta_progress(user_id," + column + ") VALUES(?,?) ON CONFLICT(user_id) DO UPDATE SET " + column + "=excluded." + column)) {
                        p.setLong(1, userId); p.setString(2, node.name()); p.executeUpdate();
                    }
                    c.commit();
                    var state = old.select(node);
                    refreshProgress(userId, state);
                    var listener = selectionListener;
                    if (listener != null) listener.accept(userId);
                    return state;
                } catch (Exception ex) { c.rollback(); throw ex; }
            }
        });
    }
    Mono<Void> recordDefense(List<TowerDefense.AccountResult> results) {
        if (results.isEmpty()) return Mono.empty();
        return execute(() -> {
            try (Connection c = connection()) {
                c.setAutoCommit(false);
                try (PreparedStatement p = c.prepareStatement("""
                        INSERT INTO defense_statistics(user_id,max_wave,total_waves,damage,gold,catches,matches)
                        VALUES(?,?,?,ROUND(?,1),ROUND(?,1),?,1)
                        ON CONFLICT(user_id) DO UPDATE SET
                            max_wave=MAX(max_wave,excluded.max_wave),
                            total_waves=total_waves+excluded.total_waves,
                            damage=ROUND(damage+excluded.damage,1),
                            gold=ROUND(gold+excluded.gold,1),
                            catches=catches+excluded.catches,
                            matches=matches+1
                        """)) {
                    for (var result : results) {
                        p.setLong(1, result.userId()); p.setInt(2, result.waves()); p.setLong(3, result.waves());
                        p.setDouble(4, result.damage()); p.setDouble(5, result.gold()); p.setInt(6, result.catches());
                        p.addBatch();
                    }
                    p.executeBatch();
                    c.commit();
                } catch (Exception ex) { c.rollback(); throw ex; }
            }
            return true;
        }).then();
    }
    Mono<Void> recordStatistics(List<MatchStatistics.AccountResult> results) { return recordMatch(results).then(); }
    Mono<List<MetaProgress.Commit>> recordMatch(List<MatchStatistics.AccountResult> results) {
        if (results.isEmpty()) return Mono.just(List.of());
        return execute(() -> {
            var commits = new ArrayList<MetaProgress.Commit>(results.size());
            try (Connection c = connection()) {
                c.setAutoCommit(false);
                try (PreparedStatement p = c.prepareStatement("""
                        INSERT INTO player_statistics(user_id,max_wave,total_waves,damage,deaths,kills) VALUES(?,?,?,?,?,?)
                        ON CONFLICT(user_id) DO UPDATE SET
                            max_wave=MAX(max_wave,excluded.max_wave),
                            total_waves=total_waves+excluded.total_waves,
                            damage=ROUND(damage+excluded.damage,1),
                            deaths=deaths+excluded.deaths,
                            kills=kills+excluded.kills
                        """)) {
                    for (MatchStatistics.AccountResult result : results) {
                        p.setLong(1, result.userId()); p.setInt(2, result.maxWave()); p.setLong(3, result.totalWaves());
                        p.setDouble(4, result.damage()); p.setLong(5, result.deaths()); p.setLong(6, result.kills());
                        p.addBatch();
                    }
                    p.executeBatch();
                    try (PreparedStatement meta = c.prepareStatement("""
                            INSERT INTO meta_progress(user_id,slow_ticks,shots,symbiote_heart_healing,symbiote_healing,symbiote_hearts,
                                                      volt_full_ticks,volt_dash_charges,ace_hits,ace_full_ticks,ace_full_hits,
                                                      ace_dashes,ace_dash_hits,ace_echo_hits,queen_companion_hits,queen_empty_hits,queen_full_ticks,
                                                      queen_survived_hits,ace_orbit_hits,ace_launch_hits,ace_full_salvos)
                            VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                            ON CONFLICT(user_id) DO UPDATE SET slow_ticks=MIN(180000,slow_ticks+excluded.slow_ticks),shots=MIN(10000,shots+excluded.shots),
                                symbiote_heart_healing=MIN(10000,symbiote_heart_healing+excluded.symbiote_heart_healing),
                                symbiote_healing=MIN(50000,symbiote_healing+excluded.symbiote_healing),
                                symbiote_hearts=MIN(500,symbiote_hearts+excluded.symbiote_hearts),
                                volt_full_ticks=MIN(90000,volt_full_ticks+excluded.volt_full_ticks),
                                volt_dash_charges=MIN(1500,volt_dash_charges+excluded.volt_dash_charges),
                                ace_hits=MIN(2000,ace_hits+excluded.ace_hits),
                                ace_full_ticks=MIN(90000,ace_full_ticks+excluded.ace_full_ticks),
                                ace_full_hits=MIN(10000,ace_full_hits+excluded.ace_full_hits),
                                ace_dashes=MIN(1000,ace_dashes+excluded.ace_dashes),
                                ace_dash_hits=MIN(1000,ace_dash_hits+excluded.ace_dash_hits),
                                ace_echo_hits=MIN(2000,ace_echo_hits+excluded.ace_echo_hits),
                                queen_companion_hits=MIN(10000,queen_companion_hits+excluded.queen_companion_hits),
                                queen_empty_hits=MIN(100,queen_empty_hits+excluded.queen_empty_hits),
                                queen_full_ticks=MIN(90000,queen_full_ticks+excluded.queen_full_ticks),
                                queen_survived_hits=MIN(250,queen_survived_hits+excluded.queen_survived_hits),
                                ace_orbit_hits=MIN(500,ace_orbit_hits+excluded.ace_orbit_hits),
                                ace_launch_hits=MIN(1000,ace_launch_hits+excluded.ace_launch_hits),
                                ace_full_salvos=MIN(150,ace_full_salvos+excluded.ace_full_salvos)
                            """)) {
                        for (MatchStatistics.AccountResult result : results) {
                            if (result.slowTicks() <= 0 && result.cryoShots() <= 0 && result.symbioteHeartHealing() <= 0
                                    && result.symbioteHealing() <= 0 && result.symbioteHearts() <= 0 && result.voltFullTicks() <= 0
                                    && result.voltDashCharges() <= 0 && result.aceHits() <= 0 && result.aceFullTicks() <= 0 && result.aceFullHits() <= 0
                                    && result.aceDashes() <= 0 && result.aceDashHits() <= 0 && result.aceEchoHits() <= 0
                                    && result.queenCompanionHits() <= 0 && result.queenEmptyHits() <= 0 && result.queenFullTicks() <= 0
                                    && result.queenSurvivedHits() <= 0
                                    && result.aceOrbitHits() <= 0 && result.aceLaunchHits() <= 0 && result.aceFullSalvos() <= 0) continue;
                            MetaProgress.State before = progress(c, result.userId());
                            meta.setLong(1, result.userId()); meta.setLong(2, Math.clamp(result.slowTicks(), 0, MetaProgress.MAX_SLOW_TICKS));
                            meta.setLong(3, Math.clamp(result.cryoShots(), 0, MetaProgress.MAX_SHOTS));
                            meta.setLong(4, Math.clamp(result.symbioteHeartHealing(), 0, MetaProgress.MAX_HEART_HEALING));
                            meta.setLong(5, Math.clamp(result.symbioteHealing(), 0, MetaProgress.MAX_SYMBIOTE_HEALING));
                            meta.setLong(6, Math.clamp(result.symbioteHearts(), 0, MetaProgress.MAX_HEALING_HEARTS));
                            meta.setLong(7, Math.clamp(result.voltFullTicks(), 0, MetaProgress.MAX_VOLT_TICKS));
                            meta.setLong(8, Math.clamp(result.voltDashCharges(), 0, MetaProgress.MAX_VOLT_CHARGES));
                            meta.setLong(9, Math.clamp(result.aceHits(), 0, MetaProgress.ACE_HIT_GOAL));
                            meta.setLong(10, Math.clamp(result.aceFullTicks(), 0, MetaProgress.MAX_ACE_TICKS));
                            meta.setLong(11, Math.clamp(result.aceFullHits(), 0, MetaProgress.MAX_ACE_FULL_HITS));
                            meta.setLong(12, Math.clamp(result.aceDashes(), 0, MetaProgress.MAX_ACE_DASHES));
                            meta.setLong(13, Math.clamp(result.aceDashHits(), 0, MetaProgress.MAX_ACE_DASH_HITS));
                            meta.setLong(14, Math.clamp(result.aceEchoHits(), 0, MetaProgress.MAX_ACE_ECHO_HITS));
                            meta.setLong(15, Math.clamp(result.queenCompanionHits(), 0, MetaProgress.MAX_QUEEN_COMPANION_HITS));
                            meta.setLong(16, Math.clamp(result.queenEmptyHits(), 0, MetaProgress.MAX_QUEEN_EMPTY_HITS));
                            meta.setLong(17, Math.clamp(result.queenFullTicks(), 0, MetaProgress.MAX_QUEEN_FULL_TICKS));
                            meta.setLong(18, Math.clamp(result.queenSurvivedHits(), 0, MetaProgress.MAX_QUEEN_SURVIVED_HITS));
                            meta.setLong(19, Math.clamp(result.aceOrbitHits(), 0, MetaProgress.MAX_ACE_ORBIT_HITS));
                            meta.setLong(20, Math.clamp(result.aceLaunchHits(), 0, MetaProgress.MAX_ACE_LAUNCH_HITS));
                            meta.setLong(21, Math.clamp(result.aceFullSalvos(), 0, MetaProgress.MAX_ACE_FULL_SALVOS));
                            meta.executeUpdate();
                            MetaProgress.State after = progress(c, result.userId());
                            commits.add(new MetaProgress.Commit(result.userId(), after, MetaProgress.completed(before, after)));
                        }
                    }
                    c.commit();
                } catch (Exception ex) { c.rollback(); throw ex; }
            }
            for (var commit : commits) refreshProgress(commit.userId(), commit.progress());
            return List.copyOf(commits);
        });
    }
    @PreDestroy void close() {
        io.disposeGracefully().block();
        sockets.values().forEach(values -> values.forEach(auth -> auth.revoked = true)); sockets.clear();
    }
}
