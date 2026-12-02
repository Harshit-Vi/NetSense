import { assertEquals } from "jsr:@std/assert@1.0.10";
import { MAX_BATCH_SIZE, validateBatch } from "./validate.ts";

const SCHEMA_URL = new URL("../../../schemas/telemetry_event.schema.json", import.meta.url);
const EXAMPLES_DIR = new URL("../../../schemas/examples/", import.meta.url);

const schema = JSON.parse(await Deno.readTextFile(SCHEMA_URL)) as Record<string, unknown>;
const FIXED_NOW = new Date("2026-10-03T11:00:00Z");

async function loadFixture(filename: string): Promise<Record<string, unknown>> {
  const fileUrl = new URL(filename, EXAMPLES_DIR);
  return JSON.parse(await Deno.readTextFile(fileUrl)) as Record<string, unknown>;
}

Deno.test("accepts all valid shared telemetry fixtures", async () => {
  const validFiles: string[] = [];
  for await (const entry of Deno.readDir(EXAMPLES_DIR)) {
    if (
      entry.isFile &&
      entry.name.startsWith("valid_") &&
      entry.name.endsWith(".json") &&
      entry.name !== "valid_diagnostic_result.json"
    ) {
      validFiles.push(entry.name);
    }
  }
  assertEquals(validFiles.length >= 3, true);

  const events = await Promise.all(validFiles.sort().map(loadFixture));
  const out = validateBatch({ events }, schema, { now: FIXED_NOW });
  assertEquals(out.error, undefined);
  assertEquals(out.result?.validEvents.length, events.length);
  assertEquals(out.result?.rejected.length, 0);
});

Deno.test("rejects all invalid shared telemetry fixtures", async () => {
  const invalidFiles: string[] = [];
  for await (const entry of Deno.readDir(EXAMPLES_DIR)) {
    if (entry.isFile && entry.name.startsWith("invalid_") && entry.name.endsWith(".json")) {
      invalidFiles.push(entry.name);
    }
  }
  assertEquals(invalidFiles.length >= 3, true);

  const events = await Promise.all(invalidFiles.sort().map(loadFixture));
  const out = validateBatch({ events }, schema, { now: FIXED_NOW });
  assertEquals(out.error, undefined);
  assertEquals(out.result?.validEvents.length, 0);
  assertEquals(out.result?.rejected.length, events.length);
});

Deno.test("deduplicates repeated event_id within a batch", async () => {
  const sample = await loadFixture("valid_signal_sample.json");
  const out = validateBatch({ events: [sample, { ...sample }] }, schema, { now: FIXED_NOW });
  assertEquals(out.result?.validEvents.length, 1);
  assertEquals(out.result?.duplicateCount, 1);
  assertEquals(out.result?.rejected.length, 0);
});

Deno.test("rejects oversized batches above MAX_BATCH_SIZE", async () => {
  const sample = await loadFixture("valid_signal_sample.json");
  const events = Array.from({ length: MAX_BATCH_SIZE + 1 }, () => ({ ...sample }));
  const out = validateBatch({ events }, schema, { now: FIXED_NOW });
  assertEquals(out.error?.status, 413);
});

Deno.test("rejects future and stale time buckets", async () => {
  const sample = await loadFixture("valid_signal_sample.json");
  const futureEvent = {
    ...sample,
    event_id: "7a8b9c0d-7777-4888-8999-000011112222",
    event_time_bucket: "2026-10-03T12:00:00Z",
  };
  const staleEvent = {
    ...sample,
    event_id: "8b9c0d1e-8888-4999-8000-111122223333",
    event_time_bucket: "2026-09-01T10:00:00Z",
  };
  const out = validateBatch({ events: [futureEvent, staleEvent] }, schema, { now: FIXED_NOW });
  assertEquals(out.result?.validEvents.length, 0);
  assertEquals(out.result?.rejected.map((r) => r.reason), [
    "future_time_bucket_rejected",
    "stale_time_bucket_rejected",
  ]);
});

Deno.test("rejects wifi events carrying cellular radio metrics", async () => {
  const sample = await loadFixture("valid_signal_sample.json");
  const wifiWithRsrp = {
    ...sample,
    event_id: "9c0d1e2f-9999-4000-8111-222233334444",
    network_type: "wifi",
    rsrp: -95,
  };
  const out = validateBatch({ events: [wifiWithRsrp] }, schema, { now: FIXED_NOW });
  assertEquals(out.result?.validEvents.length, 0);
  assertEquals(out.result?.rejected.length, 1);
});
