#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
npm ci --prefix infra --no-audit --no-fund
node infra/app.cjs
