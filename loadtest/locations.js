// Location ingest: each VU is a phone sending a batch of 20 fixes every iteration (what the app does every ~20 fixes).
import http from "k6/http";
import { check } from "k6";

const BASE = __ENV.BASE || "http://localhost:8080";
export const options = {
  scenarios: { phones: { executor: "constant-arrival-rate", rate: Number(__ENV.RATE || 50), timeUnit: "1s", duration: __ENV.DURATION || "60s", preAllocatedVUs: 50, maxVUs: 300 } },
  thresholds: { http_req_failed: ["rate<0.01"], "http_req_duration{name:locations}": ["p(95)<300"] },
};

export function setup() {
  const r = http.post(`${BASE}/auth/login`, JSON.stringify({ driverId: "drv-amir", pin: "1234" }), { headers: { "content-type": "application/json" } });
  return { token: r.json("token") };
}

export default function (data) {
  const t0 = Date.now() - 200000 + Math.floor(Math.random() * 100000) * 1000;   // spread timestamps so batches are mostly new rows
  const batch = Array.from({ length: 20 }, (_, i) => ({ at: new Date(t0 + i * 5000 + __VU * 7 + __ITER).toISOString(), lat: 53.48 + Math.random() * 0.02, lon: -2.25 + Math.random() * 0.02, accuracyM: 8, speedMps: 7 }));
  const r = http.post(`${BASE}/driver/locations`, JSON.stringify(batch), { headers: { "content-type": "application/json", authorization: `Bearer ${data.token}` }, tags: { name: "locations" } });
  check(r, { "200": (x) => x.status === 200 });
}
