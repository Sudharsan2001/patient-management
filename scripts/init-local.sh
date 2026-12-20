#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
mkdir -p secrets
chmod 700 secrets
if [[ ! -f secrets/jwt-private.pem ]]; then
  [[ ! -e secrets/jwt-public.pem ]] || { echo "Remove or restore the mismatched JWT key pair." >&2; exit 1; }
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt-private.pem 2>/dev/null
fi
if [[ ! -f secrets/jwt-public.pem ]]; then
  openssl pkey -in secrets/jwt-private.pem -pubout -out secrets/jwt-public.pem
fi
chmod 644 secrets/jwt-public.pem secrets/jwt-private.pem
if [[ ! -e .env ]]; then
  {
    for name in POSTGRES_ADMIN_PASSWORD PATIENT_DB_PASSWORD BILLING_DB_PASSWORD AUTH_DB_PASSWORD ANALYTICS_DB_PASSWORD REDIS_PASSWORD AUTH_BOOTSTRAP_PASSWORD; do
      printf '%s=%s\n' "$name" "$(openssl rand -hex 24)"
    done
    printf 'AUTH_BOOTSTRAP_EMAIL=operator@example.test\n'
  } > .env
fi
echo "Local credentials and signing keys are available in .env and secrets/."
