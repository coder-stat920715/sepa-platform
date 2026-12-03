#!/usr/bin/env bash
# Creates one least-privilege PostgreSQL role per service (owner of its own database only) and publishes the
# credentials into that service's own Key Vault. Idempotent: re-running keeps existing passwords.
#
# Required env: PGHOST PGADMIN PGPASSWORD  KV_LEDGER KV_PAYMENT KV_FRAUD   (Key Vault names)
set -euo pipefail
: "${PGHOST:?}" "${PGADMIN:?}" "${PGPASSWORD:?}" "${KV_LEDGER:?}" "${KV_PAYMENT:?}" "${KV_FRAUD:?}"
export PGSSLMODE=require

bootstrap_service() {
  local role="$1" db="$2" vault="$3" password new_password=false

  password="$(az keyvault secret show --vault-name "$vault" --name spring-datasource-password \
              --query value -o tsv 2>/dev/null || true)"
  if [ -z "$password" ]; then
    password="$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | head -c 32)"
    new_password=true
  fi

  psql -h "$PGHOST" -U "$PGADMIN" -d postgres -v ON_ERROR_STOP=1 \
       -v role="$role" -v pw="$password" -v db="$db" -v admin="$PGADMIN" <<'SQL'
SELECT format('CREATE ROLE %I LOGIN', :'role')
 WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = :'role') \gexec
SELECT format('ALTER ROLE %I PASSWORD %L', :'role', :'pw') \gexec
-- the admin must be a member of a role before it can hand a database over to it
SELECT format('GRANT %I TO %I', :'role', :'admin') \gexec
SELECT format('ALTER DATABASE %I OWNER TO %I', :'db', :'role') \gexec
SELECT format('REVOKE ALL ON DATABASE %I FROM PUBLIC', :'db') \gexec
SQL

  if [ "$new_password" = true ]; then
    az keyvault secret set --vault-name "$vault" --name spring-datasource-username --value "$role" -o none
    az keyvault secret set --vault-name "$vault" --name spring-datasource-password --value "$password" -o none
  fi
  echo "database role $role ready (database $db, vault $vault)"
}

bootstrap_service ledger_app  ledger   "$KV_LEDGER"
bootstrap_service payment_app payments "$KV_PAYMENT"
bootstrap_service fraud_app   fraud    "$KV_FRAUD"
