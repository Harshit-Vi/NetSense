import { assertEquals } from "jsr:@std/assert@1.0.10";
import { handleIngestRequest } from "./index.ts";
import { MAX_PAYLOAD_BYTES } from "./validate.ts";

const EXAMPLES_DIR = new URL("../../../schemas/examples/", import.meta.url);
const FIXED_NOW = new Date("2026-10-03T11:00:00Z");

async function loadFixture(filename: string): Promise<Record<string, unknown>> {
  const fileUrl = new URL(filename, EXAMPLES_DIR);
  return JSON.parse(await Deno.readTextFile(fileUrl)) as Record<string, unknown>;
}

Deno.test("HTTP ingest-events handler integration checks", async () => {
  const seenEventIds = new Set<string>();
  const mockPersist = (events: Record<string, unknown>[]) => {
    let inserted = 0;
    for (const e of events) {
      const id = e.event_id as string;
      if (!seenEventIds.has(id)) {
        seenEventIds.add(id);
        inserted += 1;
      }
    }
    return Promise.resolve({ insertedCount: inserted });
  };

  const call = (init: RequestInit, persist = mockPersist) =>
    handleIngestRequest(
      new Request("https://netsense.local/functions/v1/ingest-events", init),
      persist,
      FIXED_NOW,
    );

  // 1. Reject GET and allow OPTIONS
  const getResp = await call({ method: "GET" });
  assertEquals(getResp.status, 405);
  const optResp = await call({ method: "OPTIONS" });
  assertEquals(optResp.status, 204);

  // 2. Reject malformed JSON
  const badJsonResp = await call({
    method: "POST",
    headers: { "content-type": "application/json" },
    body: "{not-json",
  });
  assertEquals(badJsonResp.status, 400);

  // 3. Reject oversized Content-Length before buffering
  const bigHeaderResp = await call({
    method: "POST",
    headers: {
      "content-type": "application/json",
      "content-length": String(MAX_PAYLOAD_BYTES + 1),
    },
    body: "{}",
  });
  assertEquals(bigHeaderResp.status, 413);

  // 4. Reject oversized streamed body
  const bigBody = JSON.stringify({ events: [{ pad: "x".repeat(MAX_PAYLOAD_BYTES + 100) }] });
  const bigResp = await call({
    method: "POST",
    headers: { "content-type": "application/json" },
    body: bigBody,
  });
  assertEquals(bigResp.status, 413);

  // 5. DB transient failure returns 503 with Retry-After
  const valid = await loadFixture("valid_signal_sample.json");
  const dbFailResp = await call(
    {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ events: [valid] }),
    },
    () => Promise.resolve({ insertedCount: 0, error: "db_transient_error" }),
  );
  assertEquals(dbFailResp.status, 503);
  assertEquals(dbFailResp.headers.get("Retry-After"), "30");

  // 6. Mixed batch: valid + duplicate + invalid raw coords + invalid exact timestamp
  const badCoords = await loadFixture("invalid_raw_coordinates.json");
  const badTime = await loadFixture("invalid_exact_timestamp.json");

  const batchResp = await call({
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ events: [valid, { ...valid }, badCoords, badTime] }),
  });
  assertEquals(batchResp.status, 200);
  const body = await batchResp.json();
  assertEquals(body.accepted_count, 1);
  assertEquals(body.duplicate_count, 1);
  assertEquals(body.rejected_count, 2);
});
