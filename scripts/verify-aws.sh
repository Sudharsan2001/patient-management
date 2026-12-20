#!/usr/bin/env bash
set -euo pipefail
: "${AWS_REGION:?Set the verified AWS region}"
: "${AWS_SSH_PRIVATE_KEY:?Set the matching SSH private key}"
host=$(aws cloudformation describe-stacks --region "$AWS_REGION" --stack-name "${AWS_STACK_NAME:-patient-management}" \
  --query 'Stacks[0].Outputs[?OutputKey==`PublicIp`].OutputValue | [0]' --output text)
ssh -i "$AWS_SSH_PRIVATE_KEY" -o StrictHostKeyChecking=accept-new "ec2-user@$host" \
  'cd ~/patient-management && docker compose ps && curl -fsS http://127.0.0.1:3000/actuator/health'
