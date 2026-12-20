# Patient Management

Five Spring Boot services manage synthetic patient records, provision billing accounts over gRPC, and aggregate patient lifecycle events through Kafka.

## Start locally

Install Java 21 **JDK**, Docker with Compose v2, Bash, and OpenSSL. The curl login example uses jq. Add Python 3 for smoke tests and k6 for load tests.

```bash
./scripts/start-local.sh
python3 tests/smoke.py
```

Gateway listens on `http://127.0.0.1:3000`. Startup generates the local operator credentials in the untracked `.env` file and RS256 keys under `secrets/`. Run the smoke suite against an idle local stack because it stops Billing briefly.

```bash
set -a
source .env
set +a
jq -n --arg email "$AUTH_BOOTSTRAP_EMAIL" --arg password "$AUTH_BOOTSTRAP_PASSWORD" \
  '{email:$email,password:$password}' |
  curl -fsS http://127.0.0.1:3000/auth/login -H 'Content-Type: application/json' -d @-
```

Use the returned `token` in the `Authorization: Bearer <token>` header. Import [the Postman collection](docs/patient-management.postman_collection.json), then set its `email` and `password` variables. Open [Swagger UI](http://127.0.0.1:3000/swagger-ui/index.html) to explore the APIs. OpenAPI JSON is available at `/openapi/patients`, `/openapi/auth`, and `/openapi/analytics`.

## Architecture

| Service | Responsibility |
| --- | --- |
| Gateway | Route requests and validate JWT signatures and claims |
| Auth | Verify BCrypt passwords and issue short-lived RS256 JWTs |
| Patient | Store and search patients, cache reads in Redis, call Billing, and enqueue lifecycle events |
| Billing | Provision and look up persisted accounts via gRPC |
| Analytics | Consume Kafka events and expose lifecycle summaries |

PostgreSQL hosts four independently credentialed databases. Compose keeps PostgreSQL and Kafka data in volumes and exposes only the Gateway. See [Architecture](docs/ARCHITECTURE.md), [Design decisions](docs/DESIGN_DECISIONS.md), and [API reference](docs/API.md).

## Verify and deploy

```bash
bash mvnw -B -ntp test
python3 benchmarks/run.py --k6 k6
./scripts/deploy-localstack.sh
docker compose down
```

The [deployment guide](docs/DEPLOYMENT.md) covers LocalStack, the EC2 deployment gate and teardown. See [measured performance](docs/PERFORMANCE.md), [resume evidence](docs/RESUME_EVIDENCE.md), and the [interview guide](docs/INTERVIEW_GUIDE.md).
