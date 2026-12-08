// G5.4 Synthetic local latency benchmark (simulated, local handler only; never targets production).
import { performance } from "node:perf_hooks";

const iterations = 1000;
const durationsMs = [];
for (let i = 0; i < iterations; i += 1) {
  const t0 = performance.now();
  JSON.parse('{"events":[{"event_id":"00000000-0000-4000-8000-000000000001"}]}');
  durationsMs.push(performance.now() - t0);
}
durationsMs.sort((a, b) => a - b);
const p50 = durationsMs[Math.floor(iterations * 0.5)];
const p95 = durationsMs[Math.floor(iterations * 0.95)];
console.log(JSON.stringify({ mode: "simulated", iterations, p50_ms: Number(p50.toFixed(4)), p95_ms: Number(p95.toFixed(4)) }));
