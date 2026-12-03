// Load test for payment initiation through the gateway.
//   k6 run -e GATEWAY=http://localhost:8080 -e DEBTOR=<funded iban> -e CREDITOR=<iban> tests/load/payments.k6.js
// Use one DEBTOR per run and expect fraud VELOCITY rejections beyond 5 payments/min per debtor (that is the rule working).
// To load-test the settlement path instead, raise fraud.rules.velocity-max-payments for the test environment.
import http from 'k6/http';
import { check, sleep } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

const GATEWAY = __ENV.GATEWAY || 'http://localhost:8080';

export const options = {
  scenarios: {
    initiate: { executor: 'ramping-arrival-rate', startRate: 1, timeUnit: '1s', preAllocatedVUs: 20, maxVUs: 100,
      stages: [{ target: 10, duration: '30s' }, { target: 10, duration: '1m' }, { target: 0, duration: '10s' }] },
  },
  thresholds: {
    'http_req_failed{expected_response:true}': ['rate<0.01'],
    'http_req_duration{name:initiate}': ['p(95)<500'],   // accepting a payment is one DB transaction, no downstream calls
  },
};

export function setup() {
  const res = http.get(`${GATEWAY}/dev/token`);       // local profile only; use a real Entra token elsewhere
  return { token: res.json('access_token') };
}

export default function (data) {
  const body = JSON.stringify({
    debtorIban: __ENV.DEBTOR, creditorIban: __ENV.CREDITOR, amount: '1.00', reference: 'k6',
  });
  const res = http.post(`${GATEWAY}/api/v1/payments`, body, {
    headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${data.token}`, 'Idempotency-Key': uuidv4() },
    tags: { name: 'initiate' },
  });
  // 202 accepted; 429 means the gateway rate limiter is doing its job
  check(res, { 'accepted or throttled': (r) => r.status === 202 || r.status === 429 });
  sleep(0.1);
}
