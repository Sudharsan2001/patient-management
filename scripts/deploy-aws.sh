#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${AWS_REGION:?Set the verified AWS region}"
: "${AWS_APPROVED_ACCOUNT_ID:?Set the explicitly approved AWS account ID after checking the cost assessment}"
: "${AWS_ZERO_COST_APPROVED_UNTIL:?Set the approved UTC deadline as an ISO-8601 date and time}"
: "${AWS_SSH_KEY_NAME:?Set the name of an existing EC2 key pair}"
: "${AWS_SSH_PRIVATE_KEY:?Set the local path to the matching SSH private key}"
: "${AWS_ADMIN_CIDR:?Set your approved public IPv4 address with a /32 suffix}"
stack=${AWS_STACK_NAME:-patient-management}
type=${INSTANCE_TYPE:-t3.medium}
export AWS_DEFAULT_REGION="$AWS_REGION"
expected="$AWS_APPROVED_ACCOUNT_ID/$AWS_REGION/$stack"
[[ ${AWS_CONFIRM_CREATE:-} == "$expected" ]] || { printf 'AWS_CONFIRM_CREATE must match %s after explicit approval.\n' "$expected" >&2; exit 1; }

[[ -r $AWS_SSH_PRIVATE_KEY ]] || { echo "The SSH private key is unreadable." >&2; exit 1; }
[[ $type == t3.medium || $type == t3a.medium ]] || { echo "Select a supported 4 GiB instance." >&2; exit 1; }
until_epoch=$(date -u -d "$AWS_ZERO_COST_APPROVED_UNTIL" +%s)
(( until_epoch > $(date -u +%s) )) || { echo "The approved deployment window has expired." >&2; exit 1; }
account=$(aws sts get-caller-identity --query Account --output text)
[[ $account == "$AWS_APPROVED_ACCOUNT_ID" ]] || { echo "Unexpected AWS account." >&2; exit 1; }
scripts/aws-preflight.sh
ami=$(aws ssm get-parameter --name /aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64 \
  --query Parameter.Value --output text)
aws ec2 describe-key-pairs --key-names "$AWS_SSH_KEY_NAME" >/dev/null
scripts/synth-infra.sh
bash mvnw -B -ntp package
chmod a+r */target/*-0.0.1-SNAPSHOT.jar scripts/postgres-init.sh
aws cloudformation deploy --stack-name "$stack" --template-file "${CDK_OUTDIR:-cdk.out}/PatientManagement.template.json" \
  --parameter-overrides SshKeyName="$AWS_SSH_KEY_NAME" AdminCidr="$AWS_ADMIN_CIDR" InstanceType="$type" AmiId="$ami" \
  --no-fail-on-empty-changeset
host=$(aws cloudformation describe-stacks --stack-name "$stack" \
  --query 'Stacks[0].Outputs[?OutputKey==`PublicIp`].OutputValue | [0]' --output text)
target="ec2-user@$host"
ssh_args=(-i "$AWS_SSH_PRIVATE_KEY" -o ConnectTimeout=5 -o StrictHostKeyChecking=accept-new)
for ((attempt=0; attempt<30; attempt++)); do
  if ssh "${ssh_args[@]}" "$target" 'docker compose version >/dev/null 2>&1'; then
    break
  fi
  sleep 5
done
ssh "${ssh_args[@]}" "$target" 'docker compose version && mkdir -p ~/patient-management'
tar -czf - compose.yaml scripts/init-local.sh scripts/postgres-init.sh \
  patient-service/target/patient-service-0.0.1-SNAPSHOT.jar billing-service/target/billing-service-0.0.1-SNAPSHOT.jar \
  auth-service/target/auth-service-0.0.1-SNAPSHOT.jar analytics-service/target/analytics-service-0.0.1-SNAPSHOT.jar \
  api-gateway/target/api-gateway-0.0.1-SNAPSHOT.jar |
  ssh "${ssh_args[@]}" "$target" 'tar -xzf - -C ~/patient-management'
ssh "${ssh_args[@]}" "$target" 'cd ~/patient-management && scripts/init-local.sh && docker compose up -d --wait --wait-timeout 240'
scripts/verify-aws.sh
