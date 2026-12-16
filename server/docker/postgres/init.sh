#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  --set=identity_password="$IDENTITY_DATABASE_PASSWORD" \
  --set=catalog_password="$CATALOG_DATABASE_PASSWORD" \
  --set=library_password="$LIBRARY_DATABASE_PASSWORD" <<'SQL'
CREATE ROLE identity LOGIN PASSWORD :'identity_password';
CREATE ROLE catalog LOGIN PASSWORD :'catalog_password';
CREATE ROLE library LOGIN PASSWORD :'library_password';
CREATE DATABASE identity OWNER identity;
CREATE DATABASE catalog OWNER catalog;
CREATE DATABASE library OWNER library;
REVOKE ALL ON DATABASE identity FROM PUBLIC;
REVOKE ALL ON DATABASE catalog FROM PUBLIC;
REVOKE ALL ON DATABASE library FROM PUBLIC;
SQL
