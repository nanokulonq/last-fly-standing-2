# Container deployment

This is an environment-independent guide. Keep actual addresses, credentials, machine paths and operational reports out of project documentation.

## Requirements

Git, Docker Engine and Compose with `up --wait` support are required. Java, Node.js and Gradle run inside build images. Use a checkout with a configured upstream branch.

## Build and update

From the checkout:

```sh
./build.sh
```

The script first runs `git pull --ff-only`, preserves or creates `.env`, validates Compose/Caddy configuration, builds and tests the image, starts containers and checks HTTPS endpoints. Download caches are reused. A failed build leaves the current container running; failed replacement attempts to restore the previous image. Image rollback does not restore rooms or earlier Compose configuration.

Use `.env.example` for settings. Configure `PUBLIC_HOST` for the chosen public hostname/address, keeping real values in the ignored `.env` file. Configure DNS before requesting a domain certificate. Public certificate issuance requires reachable TCP ports 80 and 443. UDP 443 is optional for HTTP/3.

## HTTPS and persistence

Caddy handles certificates, renewal, HTTP-to-HTTPS redirects and WebSocket proxying. The application listens only on the internal container network. Configuration is in `deploy/caddy/Caddyfile` and reloaded by the update script.

Preserve the `caddy_data` and `caddy_config` volumes across updates. Routine updates must not use `docker compose down --volumes`. The game has no persistent room storage: replacing its container disconnects players and clears rooms. Use one game replica.

## Operations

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
