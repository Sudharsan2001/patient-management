#!/usr/bin/env python3
"""Assert the real Compose HTTP, PostgreSQL, Kafka, Redis, and gRPC flows."""
import json
import os
import subprocess
import time
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import ProxyHandler, Request, build_opener

ROOT = Path(__file__).resolve().parents[1]
BASE = os.environ.get("BASE_URL", "http://127.0.0.1:3000").rstrip("/")
OPENER = build_opener(ProxyHandler({}))


def api(path, method="GET", payload=None, token=None, status=200):
    headers = {"Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = None
    if payload is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(payload).encode()
    req = Request(BASE + path, data, headers, method=method)
    try:
        response = OPENER.open(req, timeout=12)
    except HTTPError as error:
        response = error
    with response:
        body = response.read().decode()
        if status is not None:
            assert response.code == status, (method, path, response.code, body[:400])
        result = json.loads(body) if body else None
        return result if status is not None else (response.code, result)


def env():
    return dict(line.split("=", 1) for line in (ROOT / ".env").read_text().splitlines()
                if line and not line.startswith("#"))


def token():
    config = env()
    return api("/auth/login", "POST", {"email": config["AUTH_BOOTSTRAP_EMAIL"],
                                       "password": config["AUTH_BOOTSTRAP_PASSWORD"]})["token"]


def compose(*args, input_data=None):
    return subprocess.run(["docker", "compose", *args], cwd=ROOT, input=input_data,
                          capture_output=True, text=True, check=True, timeout=90).stdout.strip()


def metric(result):
    path = "http://localhost:4000/actuator/metrics/patient.cache.requests?tag=result:" + result
    return int(json.loads(compose("exec", "-T", "patient", "wget", "-Y", "off", "-qO-", path))["measurements"][0]["value"])


def sample(email, name="Synthetic Patient"):
    return {"name": name, "email": email, "address": "Synthetic address",
            "dateOfBirth": "1990-01-01", "registeredDate": "2025-01-01"}


def wait_until(check, timeout=30):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        result = check()
        if result:
            return result
        time.sleep(0.5)
    raise AssertionError("Timed out waiting for " + check.__name__)


def db(database, statement):
    return compose("exec", "-T", "postgres", "psql", "-qAt", "-U", "postgres", "-d", database,
                   "-v", "ON_ERROR_STOP=1", "-c", statement)


def send_to_kafka(payload):
    compose("exec", "-T", "kafka", "sh", "-ec",
            "KAFKA_HEAP_OPTS='-Xms16m -Xmx64m' /opt/kafka/bin/kafka-console-producer.sh "
            "--bootstrap-server kafka:9092 --topic patient.lifecycle.v1",
            input_data=payload + "\n")


def main():
    suffix = uuid.uuid4().hex[:10]
    api("/actuator/health")
    api("/patients", status=401)
    api("/patients", token="invalid.jwt.value", status=401)
    api("/auth/login", "POST", {"email": env()["AUTH_BOOTSTRAP_EMAIL"], "password": "deliberately wrong"}, status=401)
    bearer = token()
    assert api("/auth/me", token=bearer)["email"] == env()["AUTH_BOOTSTRAP_EMAIL"]
    assert api("/auth/validate", token=bearer)["email"] == env()["AUTH_BOOTSTRAP_EMAIL"]
    assert db("auth", "SELECT COUNT(*) FROM auth_user WHERE password_hash LIKE '$2a$12$%'") == "1"
    for service in ("patients", "auth", "analytics"):
        assert api("/openapi/" + service)["openapi"].startswith("3.")
    config = api("/openapi/swagger-config")
    assert {entry["url"] for entry in config["urls"]} == {
        "/openapi/patients", "/openapi/auth", "/openapi/analytics"
    }
    with OPENER.open(BASE + "/swagger-ui/index.html", timeout=12) as swagger:
        assert swagger.status == 200 and "Swagger UI" in swagger.read().decode()
    api("/actuator/metrics", token=bearer, status=403)
    print("PASS Auth, Gateway, protected routes and OpenAPI", flush=True)

    before = api("/analytics/summary", token=bearer)
    email = f"smoke-{suffix}@example.test"
    request = sample(email)
    patient = api("/patients", "POST", request, bearer)
    patient_id = patient["id"]
    path = "/patients/" + patient_id
    api("/patients", "POST", request, bearer, status=400)
    assert db("billing", f"SELECT COUNT(*) FROM billing_account WHERE patient_id='{patient_id}'") == "1"
    misses, hits = metric("miss"), metric("hit")
    assert api(path, token=bearer)["email"] == email
    assert api(path, token=bearer)["email"] == email
    assert metric("miss") == misses + 1 and metric("hit") == hits + 1

    request["name"] = "Updated Synthetic Patient"
    api(path, "PUT", request, bearer)
    assert api(path, token=bearer)["name"] == request["name"]
    assert metric("miss") == misses + 2
    page = api("/patients/search?" + urlencode({"q": email, "page": 0}), token=bearer)
    assert page["size"] == 20 and page["totalElements"] == 1 and page["content"][0]["id"] == patient_id
    api("/patients/search?page=-1", token=bearer, status=400)
    assert any(row["id"] == patient_id for row in api("/patients", token=bearer))
    api(path, "DELETE", token=bearer, status=204)
    api(path, token=bearer, status=404)
    print("PASS CRUD, billing RPC, fixed-size search and Redis hits/update/delete invalidation", flush=True)

    def lifecycle_seen():
        current = api("/analytics/summary", token=bearer)
        return current if all(current[key] == before[key] + 1 for key in before) else None

    summary = wait_until(lifecycle_seen)
    assert api("/analytics/activity?days=7", token=bearer)
    payload = db("analytics", f"""
        SELECT json_build_object('eventId', event_id, 'patientId', patient_id, 'type', event_type,
                                 'occurredAt', occurred_at)
        FROM processed_patient_event WHERE patient_id = '{patient_id}' AND event_type = 'CREATED'
        """)
    send_to_kafka(payload)
    # A poison record sent after the duplicate reaches the DLT only after the consumer handles both.
    poison = f"invalid-patient-event-{suffix}"
    send_to_kafka(poison)
    dlt = compose("exec", "-T", "kafka", "sh", "-ec",
                  "KAFKA_HEAP_OPTS='-Xms16m -Xmx64m' /opt/kafka/bin/kafka-console-consumer.sh "
                  "--bootstrap-server kafka:9092 --topic patient.lifecycle.v1.DLT --from-beginning "
                  "--timeout-ms 12000 2>/dev/null || true")
    assert poison in dlt and api("/analytics/summary", token=bearer) == summary
    print("PASS Kafka outbox delivery, duplicate-event protection and dead-letter topic", flush=True)

    compose("stop", "billing")
    try:
        codes = set()
        for i in range(7):
            status, body = api("/patients", "POST", sample(f"outage-{suffix}-{i}@example.test"), bearer, status=None)
            assert status == 503, (status, body)
            codes.add(body["code"])
            if "billing_circuit_open" in codes:
                break
        assert codes == {"billing_unavailable", "billing_circuit_open"}, codes
        assert db("patient", f"SELECT COUNT(*) FROM patient WHERE email LIKE 'outage-{suffix}-%'") == "0"
    finally:
        compose("start", "billing")

    def recovered():
        status, body = api("/patients", "POST", sample(f"recovery-{suffix}@example.test"), bearer, status=None)
        assert status in (200, 503), (status, body)
        return body if status == 200 else None

    restored = wait_until(recovered, 45)
    api("/patients/" + restored["id"], "DELETE", token=bearer, status=204)
    print("PASS billing outage, transaction rollback, open circuit and recovery", flush=True)


if __name__ == "__main__":
    main()
