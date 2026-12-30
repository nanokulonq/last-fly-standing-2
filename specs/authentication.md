# Authentication and player profiles

Owns account identity, onboarding, roles, sessions and database migrations. [Multiplayer](multiplayer.md) owns room membership/host rights; [networking](networking.md) owns game messages. Setup belongs to [README](../README.md#telegram-login-setup).

## Identity and onboarding

Public play requires Telegram login. Use OpenID Connect Authorization Code flow with S256 PKCE, random browser-bound state and nonce. Request only `openid`: no Telegram username, photo, phone or messaging permission. The server exchanges the single-use code using client credentials, verifies the ID token against the issuer's JWKS with RS256, and validates issuer, audience, expiry, issued-at, nonce and a nonempty string subject. The Telegram bot must use the default RS256 signing algorithm. The legacy iframe/HMAC widget and Mini App `initData` are not accepted.

The verifier accepts both plain and gzip-compressed JWKS responses on initial key retrieval and refresh. Failure to load or parse the signing keys fails the login.

The pair `(telegram_issuer, telegram_sub)` uniquely identifies an account across logins. Do not equate OIDC `sub` with numeric Telegram `id`. Internal user IDs are separate from ephemeral game actor/connection IDs. Telegram identity and session credentials never enter room broadcasts or game commands.

First Telegram authentication creates an unfinished profile and issues a session. Choose a game username before opening a game socket; a completed profile may rename itself later through the same endpoint. [AuthDatabase.username](../backend/src/main/java/game/AuthDatabase.java) owns validation: NFC-normalize, strip surrounding whitespace and accept 2–20 Unicode code points from any script, including digits, symbols and emoji. Reject control, surrogate, private-use and unassigned code points, line/paragraph separators, format characters other than the emoji zero-width joiner (so zero-width and bidirectional overrides are refused), spaces other than U+0020 and repeated spaces. [username.mjs](../frontend/src/username.mjs) mirrors these rules for early feedback only. Preserve the NFC display spelling and put an NFKC-folded, locale-independent lowercase key under a database unique constraint: `Fly`, `fLY` and full-width `Ｆｌｙ` occupy the same name, as do `Муха` and `МУХА`. Each save is atomic across concurrent attempts, frees the previous name and may change the account's own capitalization. Failure leaves the form usable. Subsequent logins recover the same account/name. Room members keep the name bound to their socket until they rejoin; statistics and rankings follow the account. Client-supplied names, identity IDs or roles never select the acting identity.

## Local test account

The server offers a test account when the configured public origin is HTTP on `localhost` or `127.0.0.1`. The request must come from a loopback peer, carry the exact configured Host, and omit `Forwarded`. If `X-Forwarded-For` is present, it must contain a single loopback address. The Vite proxy preserves the browser Host and appends the connecting client's address. The same requirements apply when using a test account session for HTTP or WebSocket authentication. Telegram remains available if configured.

The local account uses a reserved internal issuer/subject pair. Each SQLite installation has one shared test identity with the default `user` role and the initial name defined by [AuthDatabase](../backend/src/main/java/game/AuthDatabase.java). If the name is occupied, the normal username form opens. Renames, statistics and progression persist across sign-ins and restarts. Signing in rotates the current browser session and uses the usual cookie and logout mechanics.

## Roles

An account has exactly `user` or `admin`, enforced by SQLite with `user` as default. Change roles only by manually updating `users.role` in SQLite. No API/UI edits roles; profile writes accept only `username` and reject unknown fields, including `role`. The current user's role is returned in `/api/auth/me`, re-read on HTTP authentication/new handshakes; existing sockets retain a snapshot. Leave/rejoin a room to apply a manual role change to its socket.

In Classic, connected room members with a valid `admin` session or a valid [local test account](#local-test-account) session may change shared balance through `settings`: player/boss HP, damage, movement, classes, hazards, drops and every other editable settings field. The test account receives this permission on every authenticated connection, including existing profiles, independently of its stored role. Hosting alone grants no balance permission. Reject unauthorized commands before parsing/applying their patch. Authorized members may edit in the lobby and results before the next match. The server validates edits, locks them during countdown/play and enforces fixed parameters. Role-independent host authority still owns selecting waves or a specific boss, start/restart, surrender and returning to the lobby. Personal class/upgrade choices and local audio/language controls retain their existing permissions.

[Tower Defense balance](tower-defense.md#saved-balance) requires an authenticated `admin` role, including for local test accounts. Hosting grants no editing permission in either mode.

The private `welcome.canEditSettings` boolean reflects the authenticated socket's settings permission. The client uses it to enable every balance category and results controls, fails closed when absent and clears it on disconnect. Roles are not added to public room rosters; client-supplied permission flags never grant access.

## HTTP and cookies

| Route | Contract |
| --- | --- |
| `GET /api/auth/me` | Public session lookup: `{user: {id, username, role} or null, csrfToken or null, loginAvailable, localLoginAvailable}`. `loginAvailable` reports Telegram configuration. A null username means onboarding. |
| `GET /api/statistics/me`, `GET /api/leaderboard` | Session required; read-only [lifetime counters and rankings](player-statistics.md#read-api-and-rankings). |
| `GET /api/progression/me`, `PUT /api/progression/me` | Session required; [achievement progress and arsenal selection](meta-progression.md#counting-and-persistence). Mutation additionally requires trusted Origin/CSRF. |
| `GET /api/auth/telegram` | Redirect to Telegram. Preserve a valid six-character `room` and optional [room bot intent](telegram-bot.md#one-message-per-room) or one of the two [statistics destinations](telegram-bot.md#match-cards). A valid room takes precedence. Reject arbitrary return URLs. Returns 503 without configured credentials. |
| `GET /api/auth/callback` | Consume a browser-bound flow, validate tokens, rotate/create a local session and redirect to entry. Generic `authError=telegram` hides provider details on failure. |
| `POST /api/auth/local` | Local test account sign-in. Requires the exact configured Origin and the [local request conditions](#local-test-account). Returns the `/api/auth/me` payload and session cookie. |
| `PUT /api/profile` | Exact `{username}` body, session, trusted Origin and CSRF header required. Sets or renames the username. Invalid format is 400; a name occupied by another account is 409; an expired session is 401. |
| `POST /api/auth/logout` | Session, trusted Origin and CSRF header required. Delete that session, expire its cookie and revoke its sockets. Other sessions remain signed in. |

The cookie contains a cryptographically random opaque token; SQLite stores its SHA-256 hash and an independent CSRF token. Every protected HTTP request checks the session against SQLite. Authenticated mutations require the exact configured public Origin and `X-CSRF-Token` from `/api/auth/me`. Account responses use `Cache-Control: no-store`; auth URLs use `Referrer-Policy: no-referrer`.

Production cookies are host-only, `Secure`, `HttpOnly`, `SameSite=Lax`, `Path=/`, with the `__Host-` prefix. HTTP development is allowed only on localhost/loopback and uses unprefixed cookie names without Secure. Session/login-flow durations belong to [AuthSettings](../backend/src/main/java/game/AuthSettings.java). Login flows are single-use, bound to a separate HttpOnly browser cookie, capped at 256 and cleaned on new login attempts. Flows are in memory: a restart requires restarting unfinished login; completed sessions survive it. No provider access/ID tokens or client secrets are stored in SQLite or frontend storage.

## Socket lifecycle and ownership

Before upgrade, `/ws` requires the exact configured public Origin (scheme/hostname/port), an unexpired session and a completed profile; failures return 401/403. Bind the verified account, username and session deadline to the connection. Joining the same room from another socket of that account is rejected. Reconnect authenticates again. [Room membership](multiplayer.md#membership-and-host) determines whether the account resumes a seat.

Combat commands and ticks never access SQLite. Pre-match [Tower Defense settings and start](tower-defense.md#saved-balance) use the asynchronous database worker. The pulse checks the bound deadline/revocation flag, using ordinary disconnect cleanup. Logout/session rotation revoke that local session's sockets. Room/host permissions remain checked per command. Manual SQL deletion of a session affects subsequent HTTP/handshakes; live revocation is owned by logout/rotation and the bound deadline.

[AuthDatabase](../backend/src/main/java/game/AuthDatabase.java) uses a single bounded database executor and per-operation JDBC connections with foreign keys/busy timeout. [TelegramLogin](../backend/src/main/java/game/TelegramLogin.java) uses asynchronous exchange and separate bounded JWT/JWKS work. Neither blocks Netty or simulation. [AuthWeb](../backend/src/main/java/game/AuthWeb.java) owns HTTP, CSRF, Origin and cookies.

## Persistence and migrations

The database is `<project-root>/data/game.sqlite`. The entire root `/data/`, including `-wal`/`-shm` sidecars, is Git-ignored and excluded from Docker builds. [AuthSettings](../backend/src/main/java/game/AuthSettings.java) resolves the checkout root from the application location, independently of shell working directory. A copied standalone JAR defaults to its containing directory; `GAME_PROJECT_ROOT` explicitly selects the root when relocating it. SQLite uses WAL on local storage. Rooms/fights and current-match results remain in memory; [lifetime player statistics](player-statistics.md) persist in the same database.

Flyway validates/applies ordered SQL from [db/migration](../backend/src/main/resources/db/migration) during startup before requests are accepted. [V6](../backend/src/main/resources/db/migration/V6__unicode_usernames.sql) rebuilds `users` without the ASCII-only `lower()` check so the application owns the Unicode uniqueness key; Flyway's connection leaves foreign keys disabled, so sessions, statistics and progress rows survive the rebuild. Schema history records versions/checksums. Add a new migration for future changes; never edit applied migrations, silently recreate SQLite or enable Flyway clean. Validation/migration failure prevents startup. Only one application instance may migrate/use an installation.

Container persistence, backups and rollback limits belong to [deployment](../docs/DEPLOYMENT.md#https-and-persistence). Checks belong to [verification](verification.md#authentication-checks).
