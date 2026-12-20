#!/usr/bin/env python3
"""Create or reuse a deterministic dataset through the public API."""
import argparse
from urllib.parse import urlencode
from smoke import api, sample, token


def seed(bearer, rows):
    ids = []
    for i in range(rows):
        email = f"benchmark-{i:04d}@example.test"
        query = urlencode({"q": email})
        matches = api(f"/patients/search?{query}", token=bearer)["content"]
        existing = next((record for record in matches if record["email"] == email), None)
        record = existing or api("/patients", "POST", sample(email, f"Benchmark Patient {i:04d}"), bearer)
        ids.append(record["id"])
    return ids


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--rows", type=int, default=120)
    for patient_id in seed(token(), parser.parse_args().rows):
        print(patient_id)
