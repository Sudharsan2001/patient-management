# Deployment

## Local Docker

Use a Java 21 JDK, Docker Compose v2, Bash and OpenSSL.

```bash
./scripts/start-local.sh
docker compose ps
curl -fsS http://127.0.0.1:3000/actuator/health
python3 tests/smoke.py
python3 tests/seed.py --rows 120
docker compose down
```

The runtime uses one Java 21 image for the five app containers and mounts each application JAR read-only. The root Dockerfile can also package an individual artifact after the Maven build with `docker build --build-arg SERVICE=patient-service -t patient-service:local .`. Compose holds the application dependencies on the backend network and keeps PostgreSQL and Kafka in volumes. Redis is an expendable cache. `docker compose down --volumes` discards the local database and broker volumes. Keep `.env` with the initialized databases so their credentials stay in sync.

## LocalStack

Install Node.js 20 or later and npm in addition to the local prerequisites. Run `./scripts/deploy-localstack.sh`. The script synthesizes the CDK templates, deploys a VPC and subnet through LocalStack CloudFormation, shows the result, then starts the actual services with Compose. Use `--infra-only` to exercise emulated infrastructure alone. The app runs in Docker, where PostgreSQL, Redis, Kafka and the JVMs are available.

Verify with `docker compose -f infra/compose.localstack.yaml exec -T localstack awslocal cloudformation describe-stacks --stack-name patient-management-local`. Tear down the emulator with `./scripts/teardown-localstack.sh` and the app with `docker compose down`.

## AWS EC2 approval and cost gate

The unprovisioned design uses a single 4 GiB `t3.medium` or `t3a.medium` in standard CPU-credit mode, 16 GiB encrypted gp3 EBS, and one auto-assigned public IPv4 address. A launch template enforces IMDSv2. The stack also creates a VPC, subnet, internet gateway, route table and an SSH security group restricted to the approved /32. CloudFormation receives the synthesized template directly. Container images come from public Docker Hub and app artifacts are copied over SSH.

1. Run `AWS_REGION=<target-region> ./scripts/aws-preflight.sh` with AWS CLI credentials for the proposed account. Confirm account identity, instance offering, running EC2 usage against quotas, and AWS Free Tier usage. Check the Billing console for current plan, remaining allowances, applicable credit balance and expiration.
2. For the full approved window, estimate EC2 runtime and stop/start behavior, gp3 storage while stopped, public IPv4, image pulls and network transfer, and local log growth. The template creates no paid logging sink, private container registry, NAT gateway, managed database, load balancer, MSK or ElastiCache. Use regional prices and applicable plan allowances. An instance with insufficient RAM, expired or inapplicable credits, insufficient quota, or a projected positive out-of-pocket bill blocks deployment.
3. Record the account, region, plan, credit/allowance assumptions, resources, duration and worst-case cost in the approval. The deployment requires an explicitly approved zero-cost window. Keep the account on its existing plan.
4. Set `AWS_REGION`, `AWS_APPROVED_ACCOUNT_ID`, `AWS_ZERO_COST_APPROVED_UNTIL` (UTC timestamp), `AWS_SSH_KEY_NAME`, `AWS_SSH_PRIVATE_KEY`, `AWS_ADMIN_CIDR`, and `AWS_CONFIRM_CREATE=<account>/<region>/patient-management`. Optional `INSTANCE_TYPE` selects the eligible 4 GiB type and `AWS_STACK_NAME` overrides the stack name. Run `./scripts/deploy-aws.sh` only after approval. It builds the JARs locally, provisions the stack, transfers artifacts, starts Compose and verifies health.
5. Run `./scripts/verify-aws.sh` as needed. Open a tunnel with `ssh -i <key> -L 3000:127.0.0.1:3000 ec2-user@<instance-ip>` for API access. Inspect the local operator credentials on the instance only. The instance publishes SSH alone in its security group.
6. Before the approved window ends, run `./scripts/teardown-aws.sh patient-management`. It waits for CloudFormation deletion and reports matching EBS volumes. Confirm the instance has terminated, EBS is deleted, the IPv4 address is released and billing exposure has ended.

Five app cgroups are capped at 288 MiB each, Kafka at 512 MiB, Postgres at 224 MiB, and Redis at 72 MiB. The 4 GiB selection leaves headroom for Docker, the OS and spikes. Gateway, Billing and Auth use a 96 MiB Java heap cap, Analytics 112 MiB, and Patient 128 MiB. Validate application RSS, disk and health on the actual instance during the approved run.

## Verification record

- The CloudFormation deploy command passed against native LocalStack 3.8.1. EC2 emulation confirmed the subnet belonged to the newly created VPC, and CloudFormation deleted the stack. The Cloud workspace’s Docker VFS disk filled before the LocalStack container could start.
- An AWS STS identity check in the Cloud workspace returned “Unable to locate credentials.” Account plan, applicable credits, regional eligibility and remaining quotas could not be verified. The real deployment was therefore blocked before provisioning.
