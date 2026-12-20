#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/synth-infra.sh
localstack=(docker compose -f infra/compose.localstack.yaml)
"${localstack[@]}" up -d --wait --wait-timeout 180
"${localstack[@]}" cp "${CDK_OUTDIR:-cdk.out}/PatientLocalStack.template.json" localstack:/tmp/patient-network.json
"${localstack[@]}" exec -T localstack awslocal cloudformation deploy   --stack-name patient-management-local --template-file /tmp/patient-network.json --no-fail-on-empty-changeset
"${localstack[@]}" exec -T localstack awslocal cloudformation describe-stacks   --stack-name patient-management-local --query 'Stacks[0].Outputs' --output table
if [[ ${1:-} != "--infra-only" ]]; then
  scripts/start-local.sh
fi
