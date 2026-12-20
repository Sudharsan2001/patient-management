#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/init-local.sh
bash mvnw -B -ntp package
chmod a+r */target/*-0.0.1-SNAPSHOT.jar scripts/postgres-init.sh
docker compose up -d --wait --wait-timeout 180
