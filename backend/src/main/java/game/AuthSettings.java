package game;

import org.springframework.boot.system.ApplicationHome;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
final class AuthSettings {
    static final long SESSION_SECONDS = 30L * 24 * 60 * 60;
    static final long LOGIN_SECONDS = 600;
    final String publicOrigin, clientId, clientSecret, issuer, authorizationUri, tokenUri, jwksUri;
    final boolean secure;
    final String localAuthority;
    final Path database;
    /** Fixture-only multiplier for the simulation clock. Always 1 outside loopback HTTP. */
    final int testTimeScale;

    AuthSettings(Environment env) {
        publicOrigin = env.getProperty("game.public-url", "http://localhost:" + env.getProperty("server.port", "8090"));
        URI origin = URI.create(publicOrigin);
        if (origin.getHost() == null || origin.getUserInfo() != null || origin.getQuery() != null || origin.getFragment() != null
                || origin.getRawPath() != null && !origin.getRawPath().isEmpty()
                || !origin.getScheme().equals("https") && !origin.getScheme().equals("http"))
            throw new IllegalArgumentException("GAME_PUBLIC_URL must be an HTTP(S) origin without a trailing slash.");
        secure = origin.getScheme().equals("https");
        boolean loopback = origin.getHost().equals("localhost") || origin.getHost().equals("127.0.0.1");
        if (!secure && !loopback)
            throw new IllegalArgumentException("Telegram login requires HTTPS outside localhost.");
        localAuthority = !secure && loopback ? origin.getRawAuthority() : null;
        testTimeScale = env.getProperty("game.test.time-scale", Integer.class, 1);
        if (testTimeScale < 1 || testTimeScale > 8) throw new IllegalArgumentException("GAME_TEST_TIME_SCALE must be between 1 and 8.");
        if (testTimeScale != 1 && localAuthority == null)
            throw new IllegalArgumentException("GAME_TEST_TIME_SCALE is allowed only with a loopback HTTP GAME_PUBLIC_URL.");
        clientId = env.getProperty("game.telegram.client-id", "");
        clientSecret = env.getProperty("game.telegram.client-secret", "");
        issuer = env.getProperty("game.telegram.issuer", "https://oauth.telegram.org");
        authorizationUri = env.getProperty("game.telegram.authorization-uri", issuer + "/auth");
        tokenUri = env.getProperty("game.telegram.token-uri", issuer + "/token");
        jwksUri = env.getProperty("game.telegram.jwks-uri", issuer + "/.well-known/jwks.json");
        Path home = new ApplicationHome(Application.class).getDir().toPath().toAbsolutePath().normalize();
        Path root = home;
        for (Path parent = home; parent != null; parent = parent.getParent()) {
            if (Files.isRegularFile(parent.resolve("settings.gradle"))) { root = parent; break; }
        }
        // An explicit root also supports a JAR copied outside its original checkout.
        root = Path.of(env.getProperty("game.project-root", root.toString())).toAbsolutePath().normalize();
        database = root.resolve("data/game.sqlite");
    }
    boolean configured() { return !clientId.isBlank() && !clientSecret.isBlank(); }
    String callback() { return publicOrigin + "/api/auth/callback"; }
    String cookieName() { return secure ? "__Host-lfs-session" : "lfs-session"; }
    String flowCookieName() { return secure ? "__Host-lfs-login" : "lfs-login"; }
}
