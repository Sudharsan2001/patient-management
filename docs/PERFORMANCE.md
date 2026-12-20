# Performance

Two k6 v0.57.0 runs on 2026-12-20 used app revision `fd3c063` and targeted the same authenticated `GET /patients/{id}` endpoint through Gateway. Codex Cloud ran Docker 29.9.2 and Compose 2.40.3 on Linux x86-64 with a 2-vCPU cgroup quota and an 8 GiB memory limit. The app JVM was Temurin 21.0.13.1. PostgreSQL 16.16, Redis 7.4.12 and Kafka 3.9.1 ran on the same machine under the Compose limits. Cloud's VFS driver required repacking the same dependency root filesystems and mounting one copy of the Temurin JRE read-only. The app and load generator competed for the same CPU.

The dataset contained 120 synthetic records generated through the public API. Each 45-second run used 50 constant VUs, an identical rotating ID sequence, and one warm-up GET per ID. There was no request pacing or artificial delay. The benchmark recreated Patient before each run. The first run bypassed Redis. The second used the two-minute cache TTL. Counters were sampled around each measured run, excluding warm-up traffic.

| Mode | Requests | Mean | p95 | Throughput | Error rate | Redis hits / misses |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Cache disabled | 21,470 | 104.43 ms | 222.30 ms | 475.97 req/s | 0.00% | 0 / 0 |
| Cache enabled | 38,491 | 57.88 ms | 127.40 ms | 855.18 req/s | 0.00% | 38,491 / 0 |

The warm-cache hit rate was **100.00%** across successful cache lookups. The cache-disabled run recorded **21,470** bypasses. Mean latency was **44.6% lower** with caching in this run. Both k6 runs passed the HTTP failure and response checks. Throughput is observed closed-loop throughput. A faster path drives up the request arrival rate at the same VU count.

The 80% hit-rate target was exceeded for this fully warmed, read-only dataset. The measured pair was **104.43 ms and 57.88 ms**. The 180 ms to 110 ms figures were not observed. Cache working sets, TTL expiry, and write frequency affect the hit rate in other environments.

Suggested résumé wording

> Benchmarked a Redis cache-aside path at 50 k6 VUs across 120 synthetic patient records, measuring a 100.00% warm-cache hit rate and 44.6% lower mean latency (104.43 ms vs. 57.88 ms) in local Compose.

Reproduce from an idle Compose stack.

```bash
python3 benchmarks/run.py --k6 k6 --duration 45s --rows 120
```

Raw local summaries are written under `benchmarks/results/`. The captured aggregates are [cache disabled](../benchmarks/evidence/cache-disabled.json) and [cache enabled](../benchmarks/evidence/cache-enabled.json).
