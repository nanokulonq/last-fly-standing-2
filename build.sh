#!/usr/bin/env bash
set -Eeuo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
trap 'status=$?; printf "Deployment failed (exit %s), line %s.\n" "$status" "$LINENO" >&2; exit "$status"' ERR

# Update the checked-out branch before checking, building or replacing containers.
git pull --ff-only

docker compose version > /dev/null
docker info > /dev/null
docker compose config --quiet

# Keep the current container running while the new image is built and tested.
docker compose build --pull game
docker compose up --detach --no-build --wait --wait-timeout 120 game

docker compose ps
printf '\nDeployment complete. The game container is healthy.\n'
