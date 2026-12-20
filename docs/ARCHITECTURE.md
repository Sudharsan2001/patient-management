# Architecture

```mermaid
flowchart LR
    Client -->|HTTP| Gateway[API Gateway]
    Gateway -->|Login and identity| Auth[Auth Service]
    Gateway -->|Patient API| Patient[Patient Service]
    Gateway -->|Summary and activity| Analytics[Analytics Service]
    Auth --> AuthDB[(auth DB)]
    Patient --> PatientDB[(patient DB and outbox)]
    Patient -->|Cache-aside| Redis[(Redis)]
    Patient -->|Deadline and circuit breaker| Billing[Billing gRPC Service]
    Billing --> BillingDB[(billing DB)]
    Patient -->|Acknowledged outbox delivery| Kafka[Kafka]
    Kafka --> Analytics
    Analytics --> AnalyticsDB[(analytics DB)]
    Analytics -.->|Invalid or exhausted retry| DLQ[Kafka dead-letter topic]
```

1. The client sends credentials to `POST /auth/login` through Gateway. Auth compares the stored BCrypt hash and signs a 15-minute RS256 JWT. Gateway independently verifies its signature, issuer, audience and expiration on protected routes. Auth also validates the token on its identity routes. Only Auth receives the signing key.
2. Patient creates and flushes a patient row, inserts its outbox row, then invokes Billing with the patient UUID before committing. Billing uses the patient UUID as its idempotency key. Billing errors return 503 and roll back the patient and outbox transaction. The independent Billing commit may leave an orphan after an ambiguous network failure or a patient transaction commit failure.
3. A scheduled publisher locks dispatch in PostgreSQL, sends ordered records with the patient UUID as the Kafka key, and deletes outbox records after Kafka acknowledgement. A crash before committing the delete can replay an acknowledged event. Analytics deduplicates by event UUID in a database unique key.
4. A patient-by-ID read checks Redis and queries PostgreSQL on a miss. Writes publish a post-commit invalidation. A Redis marker fences writes from readers that loaded against an older cache value. Search queries PostgreSQL and returns 20 results per zero-based page, ordered by name and UUID.

## Event contract

Topic `patient.lifecycle.v1` receives `CREATED`, `UPDATED`, and `DELETED` records. The JSON fields are `eventId`, `patientId`, `type` and `occurredAt` (ISO timestamp with offset). The payload carries UUIDs and event metadata. Analytics persists that projection independently and counts the events it has processed. Invalid payloads and records that exhaust redelivery go to `patient.lifecycle.v1.DLT`.

The four databases share one PostgreSQL process for this deployment. Each service owns its schema and credentials. Analytics builds its read model from Kafka and makes no cross-database queries. Redis is disposable and Kafka is single-node KRaft with a persistent volume.
