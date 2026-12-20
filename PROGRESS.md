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
