package game;

import java.security.Principal;
import java.time.Instant;

/** A verified identity bound to one socket, never supplied by a game message. */
final class AuthSession implements Principal {
    final String tokenHash, csrfToken, username, role;
    final long userId, expiresAt;
    volatile boolean revoked;
    volatile boolean inRoom;
    volatile MetaProgress.State progress = MetaProgress.State.EMPTY;

    AuthSession(String tokenHash, String csrfToken, long userId, String username, String role, long expiresAt) {
        this.tokenHash = tokenHash; this.csrfToken = csrfToken; this.userId = userId;
        this.username = username; this.role = role; this.expiresAt = expiresAt;
    }
    @Override public String getName() { return Long.toString(userId); }
    boolean valid() { return !revoked && Instant.now().getEpochSecond() < expiresAt; }
    boolean canEditSettings() { return valid() && "admin".equals(role); }
}
