# Interview guide

**How does the system work?** Gateway validates JWTs and routes to Auth, Patient and Analytics. Patient owns its PostgreSQL data, provisions billing synchronously over gRPC and publishes lifecycle changes asynchronously through a transactional outbox. Analytics consumes those events and exposes summaries. Redis caches individual patient reads.

**Why gRPC for billing?** The protobuf contract makes the boundary explicit. A deadline and Resilience4j breaker bound how long patient writes can spend on an unhealthy dependency. The trade-off is that patient creation depends on Billing.

**What happens if Billing succeeds and Patient rolls back?** Billing can retain an orphan account because it commits separately. A production evolution would persist a provisioning state, retry by a stable workflow ID and reconcile or compensate on failure.

**How do you avoid losing or double-counting Kafka events?** The patient change and outbox entry share a transaction. The publisher deletes entries after Kafka acknowledges them. The consumer atomically inserts each event UUID into a unique key, so replay does not double-count it.

**How do cache updates work?** A read tries Redis, loads the database on a miss, and writes a TTL entry. A committed update or delete replaces the entry with an invalidation marker. A compare-and-set prevents a reader from overwriting that marker with an older result.

**Where are the security boundaries?** Auth owns passwords and the private key. Gateway verifies JWT signatures and claims using the public key. Compose only publishes Gateway. Direct access to Docker's internal network trusts the operator and the other containers.

**How did you benchmark the cache?** I used an identical synthetic ID set, endpoint, data distribution, fixed concurrency and duration, warmed both modes, and used app metrics for cache hits and misses. I report mean, p95, throughput and failures together because fixed-concurrency clients apply more arrivals when responses get faster. See [Performance](PERFORMANCE.md).

**What would you change for production?** I would prioritize authorization and audit logs, migrations, backups and recovery, explicit billing reconciliation, Kafka monitoring and automated replay, and load tests from a separate runner against a realistic dataset.
