#!/usr/bin/env python3
"""Run comparable, warm 50-VU tests against the local Compose gateway."""
import argparse
import json
import os
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tests"))
from smoke import BASE, api, compose, metric, token
from seed import seed

OUT = ROOT / "benchmarks" / "results"


def compose_patient(enabled):
    compose("rm", "-fs", "patient")
    subprocess.run(["docker", "compose", "up", "-d", "--no-deps", "--wait",
                    "--wait-timeout", "120", "patient"], cwd=ROOT,
                   env={**os.environ, "PATIENT_CACHE_ENABLED": str(enabled).lower()}, check=True)


def snapshot():
    return {key: metric(key) for key in ("hit", "miss", "bypass")}


def run_case(name, enabled, ids, duration, k6):
    compose_patient(enabled)
    bearer = token()
    for patient_id in ids:
        api(f"/patients/{patient_id}", token=bearer)
    before = snapshot()
    started = time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime())
    summary_path = OUT / f"{name}-k6.json"
    process = subprocess.run([k6, "run", "--quiet", "--summary-export", str(summary_path),
                              str(ROOT / "benchmarks" / "patient-read.js")], cwd=ROOT,
                             env={**os.environ, "TOKEN": bearer, "BASE_URL": BASE, "DURATION": duration,
                                  "PATIENT_IDS": str(OUT / "patient-ids.txt")})
    summary = json.loads(summary_path.read_text())
    after = snapshot()
    counters = {key: after[key] - before[key] for key in before}
    values = summary["metrics"]
    reads_with_cache = counters["hit"] + counters["miss"]
    recorded = {
        "started_utc": started, "duration": duration, "vus": 50, "dataset": len(ids),
        "k6_exit": process.returncode, "requests": values["http_reqs"]["count"],
        "throughput_rps": values["http_reqs"]["rate"], "mean_ms": values["http_req_duration"]["avg"],
        "p95_ms": values["http_req_duration"]["p(95)"], "error_rate": values["http_req_failed"]["value"],
        "cache_counters": counters,
        "cache_hit_rate": counters["hit"] / reads_with_cache if reads_with_cache else None,
    }
    (OUT / f"{name}.json").write_text(json.dumps(recorded, indent=2) + "\n")
    if process.returncode:
        raise SystemExit(process.returncode)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--k6", default="k6")
    parser.add_argument("--duration", default="45s")
    parser.add_argument("--rows", type=int, default=120)
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    ids = seed(token(), args.rows)
    (OUT / "patient-ids.txt").write_text("\n".join(ids) + "\n")
    try:
        run_case("cache-disabled", False, ids, args.duration, args.k6)
        run_case("cache-enabled", True, ids, args.duration, args.k6)
    except BaseException:
        compose_patient(True)
        raise


if __name__ == "__main__":
    main()
