import http from 'k6/http';
import { check } from 'k6';
import { SharedArray } from 'k6/data';

const ids = new SharedArray('benchmark patient IDs', () =>
  open(__ENV.PATIENT_IDS).trim().split(/\s+/));
const base = __ENV.BASE_URL || 'http://127.0.0.1:3000';
const duration = __ENV.DURATION || '45s';

export const options = {
  scenarios: { patient_reads: { executor: 'constant-vus', vus: 50, duration, gracefulStop: '5s' } },
  thresholds: { http_req_failed: ['rate<0.01'], checks: ['rate>0.99'] },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
  discardResponseBodies: true,
};

export default function () {
  const index = ((__VU - 1) + (__ITER * 37)) % ids.length;
  const response = http.get(`${base}/patients/${ids[index]}`, {
    headers: { Authorization: `Bearer ${__ENV.TOKEN}` },
    tags: { name: 'GET /patients/:id' },
    timeout: '6s',
  });
  check(response, { 'patient was returned': (r) => r.status === 200 });
}
