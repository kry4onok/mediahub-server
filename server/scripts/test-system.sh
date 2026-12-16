#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
./scripts/init-env.sh
export SERVER_PORT="${MEDIAHUB_TEST_PORT:-18080}"
export MEDIAHUB_COMPOSE_PROJECT="mediahub-it-$$"
export MEDIAHUB_BASE_URL="http://localhost:$SERVER_PORT"
export MEDIAHUB_ALLOW_SERVICE_CONTROL=1
mkdir -p build/system-test
cleanup() {
    status=$?
    if [ "$status" -ne 0 ]; then
        docker compose -p "$MEDIAHUB_COMPOSE_PROJECT" logs --no-color > build/system-test/compose.log 2>&1 || true
    fi
    docker compose -p "$MEDIAHUB_COMPOSE_PROJECT" down -v --remove-orphans || true
    exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
docker compose -p "$MEDIAHUB_COMPOSE_PROJECT" up --build --wait --wait-timeout 240
./gradlew :tests:system:systemTest --console=plain --no-daemon --max-workers=2
