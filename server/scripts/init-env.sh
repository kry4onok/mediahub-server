#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ -e .env ]; then
    printf '%s\n' '.env already exists; keeping it.'
    exit 0
fi
umask 077
{
    for key in POSTGRES_PASSWORD IDENTITY_DATABASE_PASSWORD CATALOG_DATABASE_PASSWORD LIBRARY_DATABASE_PASSWORD JWT_SECRET SERVICE_TOKEN; do
        printf '%s=%s\n' "$key" "$(openssl rand -hex 32)"
    done
    printf '%s\n' 'SERVER_PORT=8080'
} > .env
printf '%s\n' 'Created .env with random local secrets.'
