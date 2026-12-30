package game;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TelegramLoginTest {
    @TempDir Path temp;
    private AuthSettings settings(String origin) {
        return new AuthSettings(new MockEnvironment().withProperty("game.public-url", origin)
                .withProperty("game.project-root", temp.toString()).withProperty("game.telegram.client-id", "client")
                .withProperty("game.telegram.client-secret", "secret"));
    }
    @Test void flowsAreBoundToBrowserSingleUseBoundedAndPreserveOnlyValidInvites() {
        AuthSettings settings = settings("https://game.example");
        assertEquals(temp.resolve("data/game.sqlite"), settings.database);
        AuthDatabase db = new AuthDatabase(settings); TelegramLogin login = new TelegramLogin(settings, db);
        try {
            TelegramLogin.Start first = login.start("ABCDEF", null), second = login.start("ABCDEF", null);
            var params = UriComponentsBuilder.fromUriString(first.location()).build().getQueryParams();
            String state = params.getFirst("state");
            assertEquals("openid", params.getFirst("scope")); assertEquals("S256", params.getFirst("code_challenge_method"));
            assertThrows(AuthFailure.class, () -> login.consume(state, second.cookie()));
            TelegramLogin.Flow flow = login.consume(state, first.cookie());
            assertEquals("/?room=ABCDEF", flow.returnTo()); assertNotNull(flow.nonce()); assertNotNull(flow.verifier());
            assertThrows(AuthFailure.class, () -> login.consume(state, first.cookie()));
            TelegramLogin.Start unsafe = login.start("https://evil.example/", null);
            String unsafeState = UriComponentsBuilder.fromUriString(unsafe.location()).build().getQueryParams().getFirst("state");
            assertEquals("/", login.consume(unsafeState, unsafe.cookie()).returnTo());
            for (int i = 0; i < 255; i++) login.start(null, null);
            assertEquals(429, assertThrows(AuthFailure.class, () -> login.start(null, null)).status);
        } finally { login.close(); db.close(); }
    }
    @Test void roomBotDestinationsAreFixedAndNeverAcceptArbitraryRedirects() {
        AuthSettings settings = settings("https://game.example");
        AuthDatabase db = new AuthDatabase(settings); TelegramLogin login = new TelegramLogin(settings, db);
        try {
            for (String view : java.util.List.of("statistics", "leaderboard", "//example.org", "room&from=telegram")) {
                var start = login.start(null, null, view, true);
                String state = UriComponentsBuilder.fromUriString(start.location()).build().getQueryParams().getFirst("state");
                assertEquals(view.matches("statistics|leaderboard") ? "/?view=" + view : "/", login.consume(state, start.cookie()).returnTo());
            }
            var start = login.start("ABCDEF", null, "statistics", true);
            String state = UriComponentsBuilder.fromUriString(start.location()).build().getQueryParams().getFirst("state");
            assertEquals("/?room=ABCDEF&from=telegram", login.consume(state, start.cookie()).returnTo());
        } finally { login.close(); db.close(); }
    }
    @Test void productionLoginCookiesAreHostOnlySecureHttpOnlyAndLax() {
        AuthSettings settings = settings("https://game.example");
        AuthDatabase db = new AuthDatabase(settings); TelegramLogin login = new TelegramLogin(settings, db);
        try {
            WebTestClient client = WebTestClient.bindToRouterFunction(new AuthWeb(settings, db, login).authRoutes()).build();
            client.get().uri("/api/auth/telegram").exchange().expectStatus().isTemporaryRedirect()
                    .expectCookie().httpOnly("__Host-lfs-login", true)
                    .expectCookie().secure("__Host-lfs-login", true)
                    .expectCookie().path("__Host-lfs-login", "/")
                    .expectCookie().sameSite("__Host-lfs-login", "Lax");
            assertEquals("__Host-lfs-session", settings.cookieName());
            assertThrows(IllegalArgumentException.class, () -> settings("http://game.example"));
            assertThrows(IllegalArgumentException.class, () -> settings("https://game.example/"));
        } finally { login.close(); db.close(); }
    }
}
