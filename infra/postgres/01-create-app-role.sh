#!/bin/sh
set -eu

psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
  --set=app_password="$EMBEDLOCK_APP_PASSWORD" <<'SQL'
CREATE ROLE embedlock_app LOGIN PASSWORD :'app_password';
SQL
