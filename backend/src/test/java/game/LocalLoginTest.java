package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LocalLoginTest {
    private static final String ORIGIN = "http://localhost:8090";
    private static final String HOST = "localhost:8090";
    @TempDir Path temp;

    private AuthSettings settings(String origin) {
        return new AuthSettings(new MockEnvironment().withProperty("game.public-url", origin)
                .withProperty("game.project-root", temp.toString()));
    }

    private WebTestClient client(AuthSettings settings, AuthDatabase db, TelegramLogin telegram, String host, String peer) {
        AuthWeb web = new AuthWeb(settings, db, telegram);
        return WebTestClient.bindToRouterFunction(web.authRoutes()).webFilter((exchange, chain) -> {
            var request = new ServerHttpRequestDecorator(exchange.getRequest()) {
                @Override public InetSocketAddress getRemoteAddress() { return new InetSocketAddress(peer, 12345); }
            };
            return chain.filter(exchange.mutate().request(request).build());
        }, web.authentication()).configureClient().defaultHeader(HttpHeaders.HOST, host).build();
    }

    @Test void testClockScaleIsBoundedAndLimitedToLoopbackHttp() {
        assertEquals(1, settings(ORIGIN).testTimeScale);
        assertEquals(1, settings("https://game.example").testTimeScale);
        assertEquals(4, scaled(ORIGIN, "4").testTimeScale);
        assertEquals(1, scaled("https://game.example", "1").testTimeScale);
        for (String invalid : List.of("0", "-1", "9"))
            assertThrows(IllegalArgumentException.class, () -> scaled(ORIGIN, invalid));
        for (String origin : List.of("https://game.example", "https://localhost"))
            assertThrows(IllegalArgumentException.class, () -> scaled(origin, "4"));
    }

    private AuthSettings scaled(String origin, String scale) {
        return new AuthSettings(new MockEnvironment().withProperty("game.public-url", origin)
                .withProperty("game.project-root", temp.toString()).withProperty("game.test.time-scale", scale));
    }

    @Test void localLoginAllowsSettingsEditsAndRecoversTheSameProfile() {
        AuthSettings settings = settings(ORIGIN);
        AuthDatabase db = new AuthDatabase(settings);
        TelegramLogin telegram = new TelegramLogin(settings, db);
        try {
            WebTestClient client = client(settings, db, telegram, HOST, "127.0.0.1");
            client.get().uri("/api/auth/me").exchange().expectStatus().isOk()
                    .expectBody().jsonPath("$.loginAvailable").isEqualTo(false).jsonPath("$.localLoginAvailable").isEqualTo(true);
            var first = client.post().uri("/api/auth/local").header(HttpHeaders.ORIGIN, ORIGIN)
                    .header("X-Forwarded-For", "::ffff:127.0.0.1").exchange()
                    .expectStatus().isOk().expectHeader().valueEquals(HttpHeaders.CACHE_CONTROL, "no-store")
                    .expectCookie().httpOnly(settings.cookieName(), true).expectCookie().sameSite(settings.cookieName(), "Lax")
                    .expectBody().jsonPath("$.user.username").isEqualTo("Test Fly").jsonPath("$.user.role").isEqualTo("user")
                    .returnResult();
            String token = first.getResponseCookies().getFirst(settings.cookieName()).getValue();
            AuthSession auth = db.authenticate(token, false).block();
            assertNotNull(auth);
            AuthSession socket = db.attachSocket(auth).block();
            assertNotNull(socket);
            assertTrue(socket.canEditSettings());
            client.put().uri("/api/profile").cookie(settings.cookieName(), token).header(HttpHeaders.ORIGIN, ORIGIN)
                    .header("X-CSRF-Token", auth.csrfToken).bodyValue(Map.of("username", "Local Fly"))
                    .exchange().expectStatus().isOk();
            client.post().uri("/api/auth/local").cookie(settings.cookieName(), token).header(HttpHeaders.ORIGIN, ORIGIN)
                    .exchange().expectStatus().isOk().expectBody().jsonPath("$.user.id").isEqualTo((int) auth.userId)
                    .jsonPath("$.user.username").isEqualTo("Local Fly");
            assertNull(db.authenticate(token, false).block(), "Signing in rotates the browser's previous session");
            assertFalse(socket.canEditSettings(), "The rotated session loses its settings permission");
        } finally { telegram.close(); db.close(); }
    }

    @Test void rejectsNonlocalLoginsAndSessionReuseOutsideTheLocalOrigin() {
        AuthSettings settings = settings(ORIGIN);
        AuthSettings publicSettings = settings("https://game.example");
        AuthDatabase db = new AuthDatabase(settings);
        TelegramLogin telegram = new TelegramLogin(settings, db);
        try {
            WebTestClient local = client(settings, db, telegram, HOST, "::1");
            local.post().uri("/api/auth/local").exchange().expectStatus().isForbidden();
            local.post().uri("/api/auth/local").header(HttpHeaders.ORIGIN, "http://localhost:5173")
                    .exchange().expectStatus().isForbidden();
            local.post().uri("/api/auth/local").header(HttpHeaders.ORIGIN, ORIGIN).header("X-Forwarded-For", "127.0.0.1,192.0.2.1")
                    .exchange().expectStatus().isNotFound();
            var login = db.loginLocal(null).block();
            WebTestClient remote = client(settings, db, telegram, HOST, "192.0.2.1");
            WebTestClient wrongHost = client(settings, db, telegram, "game.example", "127.0.0.1");
            WebTestClient publicClient = client(publicSettings, db, telegram, "game.example", "127.0.0.1");
            for (WebTestClient blocked : List.of(remote, wrongHost, publicClient)) {
                blocked.post().uri("/api/auth/local").header(HttpHeaders.ORIGIN, ORIGIN).exchange().expectStatus().isNotFound();
                blocked.get().uri("/api/auth/me").exchange().expectStatus().isOk()
                        .expectBody().jsonPath("$.localLoginAvailable").isEqualTo(false);
            }
            remote.get().uri("/api/statistics/me").cookie(settings.cookieName(), login.token()).exchange().expectStatus().isUnauthorized();
            publicClient.get().uri("/api/statistics/me").cookie(publicSettings.cookieName(), login.token()).exchange().expectStatus().isUnauthorized();
            publicClient.get().uri("/ws").header(HttpHeaders.ORIGIN, publicSettings.publicOrigin)
                    .cookie(publicSettings.cookieName(), login.token()).exchange().expectStatus().isUnauthorized();
        } finally { telegram.close(); db.close(); }
    }

    @Test void aTakenDefaultNameFallsBackToOnboardingWithoutClaimingTheOtherAccount() {
        AuthDatabase db = new AuthDatabase(settings(ORIGIN));
        try {
            var existing = db.login("https://oauth.telegram.org", "test", null).block();
            db.chooseUsername(existing.session(), "Ｔｅｓｔ Ｆｌｙ").block();
            var local = db.loginLocal(null).block().session();
            assertNotEquals(existing.session().userId, local.userId);
            assertNull(local.username);
            AuthSession ordinary = db.authenticate(existing.token(), false).block();
            assertEquals("Ｔｅｓｔ Ｆｌｙ", ordinary.username);
            assertFalse(ordinary.canEditSettings());
        } finally { db.close(); }
    }
}
