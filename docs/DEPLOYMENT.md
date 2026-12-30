# Container deployment

This is an environment-independent operations guide. Keep actual addresses, credentials, machine paths and operational reports out of project documentation. [README](../README.md) covers local setup; [architecture](../specs/architecture.md) covers runtime contracts.

## Requirements

Git, Docker Engine and Compose with `up --wait` and `--wait-timeout` support, repository access and permission to run Docker are required. Java, Node.js and Gradle run inside build images. Use a checkout with a configured upstream branch.

## Build and update

From the checkout:

```sh
./build.sh
```

The script changes into its checkout, first runs `git pull --ff-only`, preserves or creates `.env`, validates Compose/Caddy configuration, builds the image with frontend/backend unit tests and starts containers. npm/Gradle download caches persist. It waits for healthy services, reloads Caddy and checks `/api/health` and the homepage over HTTPS with normal certificate verification, retrying issuance for up to three minutes. Success prints the playable URL. An existing checkout can invoke the script from any working directory.

A failed pull/configuration check/test/build stops before replacing the running application. Resolve a diverged branch manually: the script does not reset, stash or overwrite local changes. If replacement or HTTPS verification fails, it attempts to restore the previous image, retaining the `last-fly-standing:rollback` tag, and still exits with an error. Image rollback does not restore rooms or earlier Compose configuration.

Use `.env.example` for settings. When `PUBLIC_HOST` is empty the script detects an IPv4 address; set it explicitly in ignored `.env` if detection is unsuitable. Configure DNS before using a public domain. Public certificate issuance requires free, reachable TCP ports 80 and 443. UDP 443 is optional for HTTP/3. Share invites created using the configured HTTPS origin.

## HTTPS and persistence

Configure Telegram credentials in ignored `.env` using [the setup guide](../README.md#telegram-login-setup) before inviting players. Register the public origin and its `/api/auth/callback` in BotFather. Compose supplies the public HTTPS origin and backend-only credentials; absent credentials keep gameplay login unavailable.

The [optional room bot](../README.md#telegram-room-bot) uses the same game container. Configure its token and optional emoji mapping separately. Only one instance may poll a given bot.

Compose bind-mounts the checkout's ignored [account data directory](../specs/authentication.md#persistence-and-migrations) at `/game/data`. The build script initializes only that directory's ownership/mode for the non-root game UID/GID; account files are never copied into the image. Preserve the directory, including SQLite sidecars, across updates. Standalone containers need a persistent writable mount at `/game/data` to retain profiles/sessions after removal.

Flyway validates/applies migrations on application startup. Back up SQLite before schema upgrades using SQLite's backup API/`.backup`, or stop the game and copy the complete data directory; copying only a live database file can omit WAL changes. Image rollback does not roll back the database. Keep migrations compatible with rollback images or restore a matching backup while stopped. Never run multiple game replicas/migrators against this installation.

Caddy handles certificates, renewal, HTTP-to-HTTPS redirects and WebSocket proxying, preserving the public Host header for Origin validation. The application listens only on the internal container network. Configuration is in [Caddyfile](../deploy/caddy/Caddyfile); its containing directory is mounted so Git updates are visible to reload. The public HTTPS configuration requires a public domain/address, not localhost or a private address; no browser trust bypass is part of the workflow.

Preserve the `caddy_data` and `caddy_config` volumes across updates. Routine updates must not use `docker compose down --volumes`. The game has no persistent room storage: replacing its container disconnects players and clears rooms. Deploy between matches and use one game replica.

The game runs as a non-root container user. Services restart unless explicitly stopped and rotate logs. Runtime memory limits and other deployment values belong to [compose.yaml](../compose.yaml); builds may need more memory than runtime.

## Operations

Compose mounts the initial [Tower Defense waves](../content/td/waves.json) through the read-only `/game/content/td` directory. A standalone image uses the bundled rotation unless an external directory is mounted there. After the first import, SQLite owns the [rotation](../specs/tower-defense.md#wave-configuration). Restarting the container does not reimport the file.

Run from the checkout:

```sh
docker compose ps
docker compose logs --follow --tail 100 game caddy
docker compose down
```

To build a standalone application image without Compose:

```sh
docker build -t last-fly-standing .
docker run --rm -p 8090:8090 last-fly-standing
```
