#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
./scripts/init-env.sh
exec docker compose up --build --wait --wait-timeout 240
