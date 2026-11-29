#!/usr/bin/env bash
set -Eeuo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
trap 'status=$?; printf "Deployment failed (exit %s), line %s.\n" "$status" "$LINENO" >&2; exit "$status"' ERR

# Update the checked-out branch before checking, building or replacing containers.
git pull --ff-only

if [[ ! -f .env ]]; then
    cp .env.example .env
fi

docker compose version > /dev/null
docker info > /dev/null
docker compose config --quiet

previous_container=$(docker compose ps --quiet game)
previous_image=""
if [[ -n "$previous_container" ]]; then
    previous_image=$(docker inspect --format '{{.Image}}' "$previous_container")
    docker image tag "$previous_image" last-fly-standing:rollback
fi

# Keep the current container running while the new image is built and tested.
docker compose build --pull game

if docker compose up --detach --no-build --wait --wait-timeout 120 game; then
    docker compose ps
else
    status=$?
    docker compose logs --tail 80 game >&2 || true
    if [[ -n "$previous_image" ]]; then
        printf '\nNew version failed. Restoring the previous image.\n' >&2
        docker image tag "$previous_image" last-fly-standing:local
        if ! docker compose up --detach --no-build --wait --wait-timeout 120 game; then
            printf 'Rollback failed. Inspect docker compose logs game.\n' >&2
        fi
    fi
    exit "$status"
fi

printf '\nDeployment complete. The game container is healthy.\n'
binding=$(docker compose port game 8090 | head -n 1)
port=${binding##*:}
server_ip=${PUBLIC_HOST:-$(hostname -I | awk '{print $1}')}
if [[ -n "$server_ip" ]]; then
    if [[ "$port" == 80 ]]; then
        printf 'Play: http://%s/\n' "$server_ip"
    else
        printf 'Play: http://%s:%s/\n' "$server_ip" "$port"
    fi
fi
