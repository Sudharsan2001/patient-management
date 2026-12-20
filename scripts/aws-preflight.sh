#!/usr/bin/env bash
set -euo pipefail
: "${AWS_REGION:?Set AWS_REGION to the approved deployment region}"
type=${INSTANCE_TYPE:-t3.medium}
aws sts get-caller-identity --region "$AWS_REGION"
aws ec2 describe-instance-types --region "$AWS_REGION" --instance-types "$type"   --query 'InstanceTypes[0].{Type:InstanceType,MiB:MemoryInfo.SizeInMiB,vCPUs:VCpuInfo.DefaultVCpus}' --output table
aws ec2 describe-instance-type-offerings --region "$AWS_REGION" --location-type availability-zone   --filters "Name=instance-type,Values=$type" --query 'InstanceTypeOfferings[].Location' --output text
aws service-quotas get-service-quota --region "$AWS_REGION" --service-code ec2 --quota-code L-1216C47A   --query 'Quota.{Name:QuotaName,Value:Value}' --output table
aws freetier get-free-tier-usage --region us-east-1 --query   'freeTierUsages[?service==`Amazon Elastic Compute Cloud` || service==`Amazon Virtual Private Cloud`]' --output json
printf '%s\n' "Read-only checks finished. Verify plan, remaining credits and all projected line items in the Billing console."
