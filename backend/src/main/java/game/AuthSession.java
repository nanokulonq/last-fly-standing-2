package game;

import java.security.Principal;
import java.time.Instant;

/** A verified identity bound to one socket, never supplied by a game message. */
final class AuthSession implements Principal {
    final String tokenHash, csrfToken, username, role;
    final long userId, expiresAt;
    final boolean localTestAccount;
    volatile boolean revoked;
    volatile boolean inRoom;
    /** The socket's room is outside its lobby (countdown, play or results), which locks arsenal changes. */
    volatile boolean inMatch;
    volatile MetaProgress.State progress = MetaProgress.State.EMPTY;

    AuthSession(String tokenHash, String csrfToken, long userId, String username, String role, long expiresAt) {
        this(tokenHash, csrfToken, userId, username, role, expiresAt, false);
    }

    AuthSession(String tokenHash, String csrfToken, long userId, String username, String role, long expiresAt, boolean localTestAccount) {
        this.tokenHash = tokenHash; this.csrfToken = csrfToken; this.userId = userId;
        this.username = username; this.role = role; this.expiresAt = expiresAt;
        this.localTestAccount = localTestAccount;
    }
    @Override public String getName() { return Long.toString(userId); }
    boolean valid() { return !revoked && Instant.now().getEpochSecond() < expiresAt; }
    boolean canEditSettings() { return valid() && (localTestAccount || "admin".equals(role)); }
    boolean canEditDefense() { return valid() && "admin".equals(role); }
}
