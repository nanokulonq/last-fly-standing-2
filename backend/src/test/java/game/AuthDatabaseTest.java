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
}
