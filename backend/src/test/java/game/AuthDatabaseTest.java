package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Mono;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthDatabaseTest {
    @TempDir Path temp;
    @Test void statisticsMigrationUpgradesExistingAccountsWithoutChangingTheirIdentity() throws Exception {
        Path file = temp.resolve("upgrade.sqlite");
        String url = "jdbc:sqlite:" + file;
        org.flywaydb.core.Flyway.configure().dataSource(url, null, null).locations("classpath:db/migration")
                .target("1").load().migrate();
        try (var c = DriverManager.getConnection(url); var s = c.createStatement()) {
            s.executeUpdate("INSERT INTO users(id,telegram_issuer,telegram_sub,username,username_normalized,created_at,last_login_at) VALUES(42,'issuer','existing','OldFly','oldfly',1,1)");
        }
        AuthDatabase db = new AuthDatabase(file);
        try {
            var user = db.login("issuer", "existing", null).block().session();
            assertEquals(42, user.userId); assertEquals("OldFly", user.username);
            db.recordStatistics(List.of(new MatchStatistics.AccountResult(user.userId, 0, 0, 0, 1, 0))).block();
        } finally { db.close(); }
        try (var c = DriverManager.getConnection(url); var s = c.createStatement();
             var r = s.executeQuery("SELECT user_id,deaths FROM player_statistics")) {
            assertTrue(r.next()); assertEquals(42, r.getLong(1)); assertEquals(1, r.getLong(2));
        }
    }
    @Test void migrationsPreserveIdentityProfileRolesAndSessionsAcrossReopen() throws Exception {
        Path file = temp.resolve("data/game.sqlite");
        AuthDatabase first = new AuthDatabase(file);
        AuthDatabase.Login login = first.login("https://issuer.example", "subject", null).block();
        assertNotNull(login); assertEquals("user", login.session().role); assertNull(login.session().username);
        assertEquals("Fly_One", first.chooseUsername(login.session(), " Fly_One ").block().username());
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var p = c.createStatement()) {
            assertEquals(1, p.executeUpdate("UPDATE users SET role='admin'"));
            assertThrows(java.sql.SQLException.class, () -> p.executeUpdate("UPDATE users SET role='owner'"));
            try (var r = p.executeQuery("SELECT token_hash FROM sessions")) { assertTrue(r.next()); assertEquals(AuthDatabase.hash(login.token()), r.getString(1)); assertNotEquals(login.token(), r.getString(1)); }
        }
        first.close();
        AuthDatabase reopened = new AuthDatabase(file);
        try {
            AuthSession existing = reopened.authenticate(login.token(), false).block();
            assertNotNull(existing); assertEquals("Fly_One", existing.username); assertEquals("admin", existing.role);
            AuthDatabase.Login again = reopened.login("https://issuer.example", "subject", login.token()).block();
            assertEquals(existing.userId, again.session().userId); assertEquals("Fly_One", again.session().username);
            assertNull(reopened.authenticate(login.token(), false).block());
            assertNotEquals(existing.userId, reopened.login("https://another.example", "subject", null).block().session().userId);
        } finally { reopened.close(); }
    }
    @Test void usernamesAreCaseInsensitiveAtomicAndCannotBeChangedAfterOnboarding() {
        Path file = temp.resolve("game.sqlite");
        AuthDatabase a = new AuthDatabase(file), b = new AuthDatabase(file);
        try {
            AuthDatabase.Login first = a.login("issuer", "one", null).block(), second = b.login("issuer", "two", null).block();
            AuthSession one = first.session(), two = second.session();
            List<Boolean> results = Mono.zip(
                    a.chooseUsername(one, "Fly").map(user -> true).onErrorReturn(AuthFailure.class, false),
                    b.chooseUsername(two, "fLY").map(user -> true).onErrorReturn(AuthFailure.class, false)
            ).map(pair -> List.of(pair.getT1(), pair.getT2())).block();
            assertEquals(1, results.stream().filter(Boolean::booleanValue).count());
            AuthSession winner = a.authenticate(results.getFirst() ? first.token() : second.token(), false).block();
            // Both the display spelling and normalized uniqueness survive separate DB connections.
            assertNotNull(winner);
            assertThrows(AuthFailure.class, () -> a.chooseUsername(winner, "Different").block());
            for (String invalid : List.of("x", "has spaces", "имя", "<script>", "a".repeat(21))) {
                AuthFailure ex = assertThrows(AuthFailure.class, () -> a.chooseUsername(one, invalid).block()); assertEquals(400, ex.status);
            }
        } finally { a.close(); b.close(); }
    }
    @Test void logoutRevokesEverySocketOfThatSessionAndExpiryIsEnforced() throws Exception {
        Path file = temp.resolve("game.sqlite");
        AuthDatabase db = new AuthDatabase(file);
        try {
            AuthDatabase.Login login = db.login("issuer", "subject", null).block();
            AuthSession socketA = db.authenticate(login.token(), true).block(), socketB = db.authenticate(login.token(), true).block();
            AuthDatabase.Login other = db.login("issuer", "subject", null).block();
            assertTrue(socketA.valid()); db.logout(login.session()).block();
            assertFalse(socketA.valid()); assertFalse(socketB.valid()); assertNull(db.authenticate(login.token(), false).block());
            assertNull(db.attachSocket(login.session()).block(), "Logout between HTTP upgrade and socket binding cannot restore access");
            assertNotNull(db.authenticate(other.token(), false).block());
            try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var p = c.createStatement()) { p.executeUpdate("UPDATE sessions SET expires_at=0"); }
            assertNull(db.authenticate(other.token(), false).block());
            assertFalse(new AuthSession("hash", "csrf", 1, "Fly", "user", Instant.now().getEpochSecond() - 1).valid());
            assertNull(db.authenticate("bad", false).block());
        } finally { db.close(); }
    }

    @Test void completedStatisticsAccumulateAtomicallyAndSurviveReopen() throws Exception {
        Path file = temp.resolve("statistics.sqlite");
        AuthDatabase db = new AuthDatabase(file);
        long first, second;
        try {
            first = db.login("issuer", "one", null).block().session().userId;
            second = db.login("issuer", "two", null).block().session().userId;
            Mono<Void> pending = db.recordStatistics(List.of(
                    new MatchStatistics.AccountResult(first, 4, 4, 12.3, 2, 3),
                    new MatchStatistics.AccountResult(second, 2, 2, 5.1, 1, 1)));
            try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement();
                 var r = s.executeQuery("SELECT COUNT(*) FROM player_statistics")) {
                assertTrue(r.next()); assertEquals(0, r.getInt(1));
            }
            pending.block();
            // Separate completed rooms of the same account serialize through the database worker.
            Mono.when(db.recordStatistics(List.of(new MatchStatistics.AccountResult(first, 1, 1, .1, 1, 0))),
                    db.recordStatistics(List.of(new MatchStatistics.AccountResult(first, 3, 3, .2, 1, 2)))).block();
            assertThrows(RuntimeException.class, () -> db.recordStatistics(List.of(
                    new MatchStatistics.AccountResult(first, 10, 10, 100, 10, 10),
                    new MatchStatistics.AccountResult(Long.MAX_VALUE, 1, 1, 1, 1, 1))).block());
        } finally { db.close(); }
        AuthDatabase reopened = new AuthDatabase(file);
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement();
             var r = s.executeQuery("SELECT * FROM player_statistics ORDER BY user_id")) {
            assertTrue(r.next()); assertEquals(first, r.getLong("user_id"));
            assertEquals(4, r.getInt("max_wave")); assertEquals(8, r.getLong("total_waves"));
            assertEquals(12.6, r.getDouble("damage")); assertEquals(4, r.getLong("deaths")); assertEquals(5, r.getLong("kills"));
            assertTrue(r.next()); assertEquals(second, r.getLong("user_id"));
            assertEquals(2, r.getInt("max_wave")); assertEquals(2, r.getLong("total_waves"));
            assertEquals(5.1, r.getDouble("damage")); assertEquals(1, r.getLong("deaths")); assertEquals(1, r.getLong("kills"));
            assertFalse(r.next());
        } finally { reopened.close(); }
    }

    @Test void productionRoomSavesOnlyAtMatchEndIncludingDepartedAccounts() throws Exception {
        Path file = temp.resolve("room.sqlite");
        AuthDatabase db = new AuthDatabase(file);
        GameServer server = new GameServer(db); server.shutdown();
        assertTrue(server.loop.awaitTermination(1, java.util.concurrent.TimeUnit.SECONDS));
        var hostOutput = new java.util.ArrayList<Object>();
        var guestOutput = new java.util.ArrayList<Object>();
        GameServer.Peer host = new GameServer.Peer(), guest = new GameServer.Peer();
        var hostSubscription = host.output.asFlux().subscribe(hostOutput::add);
        var guestSubscription = guest.output.asFlux().subscribe(guestOutput::add);
        try {
            var one = db.login("issuer", "one", null).block();
            var two = db.login("issuer", "two", null).block();
            db.chooseUsername(one.session(), "Host").block(); db.chooseUsername(two.session(), "Guest").block();
            host.id = 7; guest.id = 8;
            host.auth = db.authenticate(one.token(), false).block(); guest.auth = db.authenticate(two.token(), false).block();
            server.command(host, "{\"type\":\"create\",\"userId\":999}");
            assertNotNull(host.room);
            server.command(guest, "{\"type\":\"join\",\"code\":\"" + host.room.code + "\"}");
            server.command(host, "{\"type\":\"start\"}");
            assertEquals(Engine.State.PLAYING, host.room.engine.state);
            server.disconnect(guest);
            try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement();
                 var r = s.executeQuery("SELECT COUNT(*) FROM player_statistics")) {
                assertTrue(r.next()); assertEquals(0, r.getInt(1));
            }
            server.command(host, "{\"type\":\"surrender\"}");
            assertEquals(Engine.State.DEFEAT, host.room.engine.state);
            var message = server.json.readTree((String) hostOutput.getLast());
            assertFalse(message.has("accountResults"));
            assertFalse(message.path("players").get(0).has("userId"));
            assertEquals(2, message.path("matchResults").size());
            // Restart immediately: the queued batch must not reference the newly reset roster.
            server.command(host, "{\"type\":\"start\"}");
            server.disconnect(host);
            assertTrue(server.rooms.isEmpty());
        } finally { hostSubscription.dispose(); guestSubscription.dispose(); db.close(); }
        // Graceful database disposal drains both pending writes, including the last empty room.
        try (var c = DriverManager.getConnection("jdbc:sqlite:" + file); var s = c.createStatement();
             var r = s.executeQuery("SELECT user_id,deaths FROM player_statistics ORDER BY user_id")) {
            assertTrue(r.next()); assertEquals(host.auth.userId, r.getLong(1)); assertEquals(2, r.getLong(2));
            assertTrue(r.next()); assertEquals(guest.auth.userId, r.getLong(1)); assertEquals(1, r.getLong(2));
            assertFalse(r.next());
        }
    }
}
