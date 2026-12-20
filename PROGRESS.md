# Progress

## Phase 1 — Audit

- Baseline `77f384f` on `master`. GitHub reports write access. Cloud Docker and Java 21 are available.
- Patient Service contains four CRUD routes, JPA/validation and OpenAPI. Its Docker build runs a context test without a configured test database. DELETE currently requires a body despite its checked-in example. Preserve existing success statuses and payloads.
- Billing Service has a proto contract and a stub implementation. Auth, Analytics, Gateway, service orchestration, load tests and deployment infrastructure are absent.
- The root POM duplicates the Patient module. Convert it to an aggregator and share generated billing classes. Preserve existing Boot versions and billing RPC wire names.
- Use a PostgreSQL outbox for patient events, durable duplicate detection in Analytics, and separate credentials/databases for services with persistence.
- Baseline verification on Java 21.0.13.1 passed the existing Patient and Billing context tests (one each). Cloud needed a workspace-local JDK and Maven proxy settings.

## Phase 2 — Services and communication

- Added Auth, Analytics and Gateway, and connected the existing Patient and Billing services through the shared protobuf contract. Billing account creation is idempotent by patient ID.
- Added environment-driven PostgreSQL connections, a patient event outbox and Kafka publishing, and durable duplicate protection and dead-letter handling in Analytics.
- Maven reactor passed the Patient context test and the Billing network gRPC integration test.

## Phase 3 — Security, caching, pagination and resilience

- Auth issues RS256 bearer tokens. Gateway and Auth validate signatures, issuer, audience and expiration. Only Gateway-facing routes are published by the planned Compose stack.
- Added 20-record search pages, Redis read-through-on-miss with TTL and post-commit invalidation, and a Resilience4j breaker around deadline-bounded gRPC calls.
- Maven package passed eight tests, including pagination, database rollback, network gRPC, and valid, expired and invalid JWTs.

## Phase 4 — Compose and end-to-end testing

- Containerized all five applications with a shared Java 21 runtime, per-service memory limits, private backend networking and health checks. Added PostgreSQL database initialization, Kafka/PG volumes and generated local credentials.
- The complete smoke suite passed. It checked JWT routing and OpenAPI, patient CRUD, pagination, live gRPC, Redis hits and invalidation, Kafka delivery and dead-letter handling, and billing outage/rollback/recovery.
- The Cloud VFS driver exhausted its 8 GB disk with upstream layers. Verification used Cloud-only flattened images and a read-only shared mount of the same Temurin JRE, with the repository's Compose services, application JARs and network configuration.

## Phase 5 — Performance evidence

- Ran two 45-second k6 tests with 50 VUs and the same 120 synthetic patient records. Both passed with zero HTTP errors.
- Mean latency was 104.43 ms without cache and 57.88 ms with cache. The warm-cache hit rate was 100% within this workload.
- Captured throughputs, p95, counters and environment in docs/PERFORMANCE.md and benchmarks/evidence/. Included résumé wording grounded in the observed runs.

## Phase 6 — Infrastructure

- CDK synthesized bootstrap-free templates for a LocalStack VPC/subnet and a single-EC2 deployment. Assertions verified the real template's resource allowlist, IMDSv2, standard CPU credits and encrypted root volume deletion.
- LocalStack 3.8.1 created the synthesized CloudFormation stack, EC2 verified the subnet's VPC, and CloudFormation deleted the stack. The native emulator verified these operations while the Cloud Docker runtime's VFS disk ran out during the upstream image pull.
- Prepared real AWS read-only preflight, deployment, verification and teardown scripts. The Cloud workspace had no configured AWS credentials, so account plan, credits, quota, region eligibility and zero-cost exposure could not be verified. No real AWS resources were created.

## Phase 7 — Documentation and final regression

- Completed the root README, architecture diagram, design decisions, API reference, deployment guide, measured performance report, résumé evidence and interview guide. Published Swagger UI through Gateway and validated the Postman collection and documentation links.
- The final Maven package passed all eight tests. The final full-stack Compose smoke suite passed, including Swagger UI, Redis invalidation, Kafka deduplication/dead-letter handling and billing outage and recovery. The Cloud verification used shared read-only runtime mounts for large dependency binaries to accommodate Docker VFS.
- The LocalStack CloudFormation deploy command also passed against the native emulator. The Cloud VFS disk blocked the LocalStack Docker container. AWS STS verified the credential blocker before any AWS provisioning.
