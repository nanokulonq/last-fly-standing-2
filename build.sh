#!/usr/bin/env bash
set -Eeuo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
trap 'status=$?; printf "Deployment failed (exit %s), line %s.\n" "$status" "$LINENO" >&2; exit "$status"' ERR

# Update the checked-out branch before checking, building or replacing containers.
git pull --ff-only

if [[ ! -f .env ]]; then
    cp .env.example .env
fi

# Keep existing settings; add the HTTPS hostname for older .env files as needed.
if [[ -z "${PUBLIC_HOST:-}" ]] && ! grep -qE '^PUBLIC_HOST=.+$' .env; then
    server_ip=$(hostname -I | tr ' ' '\n' | awk '/^[0-9]+\./ {print; exit}')
    if [[ -z "$server_ip" ]]; then
        printf 'Set PUBLIC_HOST in .env to your public IP address or domain.\n' >&2
        exit 1
    fi
    sed -i '/^PUBLIC_HOST=/d' .env
    printf '\nPUBLIC_HOST=%s\n' "$server_ip" >> .env
fi

docker compose version > /dev/null
docker info > /dev/null
docker compose config --quiet

docker compose pull caddy
docker compose run --rm --no-deps caddy caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile

previous_container=$(docker compose ps --quiet game)
previous_image=""
if [[ -n "$previous_container" ]]; then
    previous_image=$(docker inspect --format '{{.Image}}' "$previous_container")
    docker image tag "$previous_image" last-fly-standing:rollback
fi

# Keep the current container running while the new image is built and tested.
docker compose build --pull game

# Initialize only the bound database directory for the non-root game process.
# Account data and SQLite sidecars remain in this checkout across image updates.
docker compose run --rm --no-deps --user 0:0 --cap-add CHOWN --cap-add FOWNER --entrypoint sh game \
    -c 'mkdir -p /game/data && chown 10001:10001 /game/data && chmod 700 /game/data'

verify_https() {
    docker compose exec -T caddy caddy reload --config /etc/caddy/Caddyfile --adapter caddyfile || return
    public_host=$(docker compose exec -T caddy printenv PUBLIC_HOST | tr -d '\r') || return
    public_url="https://${public_host}"
    # Verify the public certificate chain and hostname; never disable TLS checks.
    curl --fail --silent --show-error --connect-timeout 5 --max-time 10 \
        --retry 30 --retry-all-errors --retry-delay 2 --retry-max-time 180 \
        "${public_url}/api/health" || return
    curl --fail --silent --show-error --connect-timeout 5 --max-time 10 \
        "${public_url}/" > /dev/null
}

if docker compose up --detach --no-build --wait --wait-timeout 120 && verify_https; then
    docker compose ps
else
    status=$?
    docker compose logs --tail 80 game caddy >&2 || true
    if [[ -n "$previous_image" ]]; then
        printf '\nNew version failed. Restoring the previous image.\n' >&2
        docker image tag "$previous_image" last-fly-standing:local
        if ! docker compose up --detach --no-build --wait --wait-timeout 120; then
            printf 'Rollback failed. Inspect docker compose logs game caddy.\n' >&2
        fi
    fi
    exit "$status"
fi

printf '\nDeployment complete. HTTPS and the game are healthy.\n'
printf 'Play: %s/\n' "$public_url"
