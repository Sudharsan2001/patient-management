#!/usr/bin/env bash
set -euo pipefail
: "${AWS_REGION:?Set the region of the deployment}"
: "${AWS_APPROVED_ACCOUNT_ID:?Set the approved AWS account ID}"
export AWS_DEFAULT_REGION="$AWS_REGION"
stack=${AWS_STACK_NAME:-patient-management}
account=$(aws sts get-caller-identity --query Account --output text)
[[ $account == "$AWS_APPROVED_ACCOUNT_ID" && ${1:-} == "$stack" ]] ||
  { echo "The account must match and the stack name must be passed explicitly." >&2; exit 1; }
aws cloudformation delete-stack --stack-name "$stack"
aws cloudformation wait stack-delete-complete --stack-name "$stack"
aws ec2 describe-volumes --filters 'Name=tag:Project,Values=patient-management' \
  --query 'Volumes[].{ID:VolumeId,State:State}' --output table
echo "Stack deletion complete. Check that no related volumes remain."
