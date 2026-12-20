# Design decisions

| Choice | Trade-off and alternative |
| --- | --- |
| Spring Boot 3.5.7, Java 21, Maven | Matches the Patient baseline. Billing retains Boot 3.3.4 and gRPC 1.69.0. The reactor makes contract changes build both gRPC peers. Align service versions during a dedicated upgrade. |
| PostgreSQL with one database and login per writer | Enforces ownership within a single EC2 memory budget. Independent PostgreSQL instances add isolation and operations overhead. |
| gRPC for billing account provisioning | The existing protobuf contract supplies typed requests and explicit deadlines. The same request could use HTTP/JSON. The synchronous dependency makes billing availability part of successful patient creation. |
| Kafka and a transactional outbox | Kafka is replayable and supports independent consumers. The outbox couples event creation to the patient write. A database queue would be simpler for one consumer and would require building the replay and fan-out interfaces. |
| Redis cache-aside | Time-bounded, shared cache across service restarts. In-memory caching has lower overhead on one process. Shared Redis supports invalidation across replicas and enables direct comparison with the uncached path. |
| BCrypt and signed RS256 JWTs | BCrypt protects persisted password hashes. A public verification key lets Gateway validate without reaching Auth. Opaque sessions would enable centralized revocation at the cost of a lookup. |
| Compose on one EC2 instance | Keeps the deployment small and avoids managed-service hourly charges. It provides no multi-host failover. CDK synthesizes asset-free templates so deploying the infrastructure itself requires no CDK bootstrap resources. |

## Failure handling

- Billing calls have a 750 ms default deadline. The breaker opens at 50% failures in a five-call window and allows one trial after five seconds by default. While open, requests fail fast with 503. An ambiguous gRPC outcome can leave a billing account without a patient. Production should add an explicit provisioning state and reconciliation or a compensating workflow.
- During Kafka downtime, pending outbox records stay in PostgreSQL. A broker acknowledgement followed by a publisher crash can produce duplicates. Analytics deduplicates on durable event IDs. Monitor outbox depth, consumer lag, and dead-letter records and establish replay procedures before production use.
- Redis read failures fall back to PostgreSQL. Failed invalidation can leave a cached value readable until TTL. Expiration or eviction of an invalidation marker can also reduce its protection against unusually long in-flight reads. Monitor bypasses and failures.
- The portfolio deployment assumes a trusted internal Docker network and synthetic data. A production deployment needs private network controls, TLS for service links, credential rotation, role-based access, an audit trail, managed schema migrations, backup/restore tests, and sizing under representative demand.
