# API

Base URL is `http://127.0.0.1:3000`. Send `Authorization: Bearer <token>` on protected routes. All request bodies use `application/json`.

| Method | Path | Result |
| --- | --- | --- |
| POST | `/auth/login` | 200 with a JWT, or 401 for bad credentials |
| GET | `/auth/me` | 200 with the authenticated email |
| GET | `/auth/validate` | 200 with the authenticated email |
| GET | `/patients` | 200 with the original list response |
| GET | `/patients/{id}` | 200 with the patient, or 404 |
| GET | `/patients/search?q=synthetic&page=0` | 200 with a filtered page of at most 20 |
| POST | `/patients` | 200 with the created patient, or 400 for an invalid request or duplicate email |
| PUT | `/patients/{id}` | 200 with the updated patient, or 404 |
| DELETE | `/patients/{id}` | 204, including repeated deletes |
| GET | `/analytics/summary` | 200 with lifecycle counts |
| GET | `/analytics/activity?days=7` | 200 with counts by date and event type |

Login accepts `{"email":"operator@example.test","password":"<value from .env>"}` and returns `{"token":"<JWT>","tokenType":"Bearer","expiresIn":900}` by default. Missing, invalid and expired bearer credentials result in 401. A route denied by Gateway can return 403.

Patient create accepts this body. Patient update accepts the same fields with `registeredDate` optional and preserves the original registration date. DELETE needs no body.

```json
{
  "name": "Synthetic Patient",
  "email": "synthetic@example.test",
  "address": "Synthetic Address",
  "dateOfBirth": "1990-01-01",
  "registeredDate": "2025-01-01"
}
```

The response contains `id` (UUID), `name`, `address`, `email`, and `dateOfBirth`. Search matches name or email case-insensitively and returns `content`, `page`, `size`, `totalElements`, and `totalPages`. Page numbering starts at zero. Validation failures use field errors or a `message` field. Billing failures return 503 with `message` and a `code` of `billing_unavailable` or `billing_circuit_open`.

Analytics summary returns `{"created":1,"updated":1,"deleted":0}` for two processed events. Daily activity returns records such as `{"day":"2026-01-01","type":"CREATED","count":1}` and accepts a 1–90 day UTC window. Both routes reflect eventual Kafka delivery and the deduplicated events visible to the consumer.

OpenAPI JSON is exposed on `/openapi/patients`, `/openapi/auth`, and `/openapi/analytics`. Open Swagger UI on Gateway at `/swagger-ui/index.html` and select a service from the menu. Enter the JWT under **Authorize** to call protected routes. The [Postman collection](patient-management.postman_collection.json) saves a token on a successful login and a patient ID after creation.
