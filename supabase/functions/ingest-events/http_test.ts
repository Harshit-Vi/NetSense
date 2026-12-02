import { assertEquals } from "jsr:@std/assert@1.0.10";
import { handleIngestRequest } from "./index.ts";
import { MAX_PAYLOAD_BYTES } from "./validate.ts";

const EXAMPLES_DIR = new URL("../../../schemas/examples/", import.meta.url);
const FIXED_NOW = new Date("2026-10-03T11:00:00Z");

async function loadFixture(filename: string): Promise<Record<string, unknown>> {
  const fileUrl = new URL(filename, EXAMPLES_DIR);
  return JSON.parse(await Deno.readTextFile(fileUrl)) as Record<string, unknown>;
}

Deno.test("live HTTP ingest-events integration checks", async () => {
  const seenEventIds = new Set<string>();
  const mockPersist = async (events: Record<string, unknown>[]) => {
    let inserted = 0;
    for (const e of events) {
      const id = e.event_id as string;
      if (!seenEventIds.has(id)) {
        seenEventIds.add(id);
        inserted += 1;
      }
    }
    return { insertedCount: inserted };
  };

  const server = Deno.serve(
    { port: 0, hostname: "127.0.0.1", onListen: () => {} },
    (req) => handleIngestRequest(req, mockPersist, FIXED_NOW),
  );

  const addr = server.addr as Deno.NetAddr;
  const baseUrl = `http://127.0.0.1:${addr.port}/`;

  try {
    // 1. Reject GET
    const getResp = await fetch(baseUrl, { method: "GET" });
    assertEquals(getResp.status, 405);
    await getResp.body?.cancel();

    // 2. Reject malformed JSON
    const badJsonResp = await fetch(baseUrl, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: "{not-json",
    });
    assertEquals(badJsonResp.status, 400);
    await badJsonResp.body?.cancel();

    // 3. Reject oversized payload
    const bigBody = JSON.stringify({ events: [{ pad: "x".repeat(MAX_PAYLOAD_BYTES + 100) }] });
    const bigResp = await fetch(baseUrl, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: bigBody,
    });
    assertEquals(bigResp.status, 413);
    await bigResp.body?.cancel();

    // 4. Mixed batch: valid + duplicate + invalid raw coords + invalid exact timestamp
    const valid = await loadFixture("valid_signal_sample.json");
    const badCoords = await loadFixture("invalid_raw_coordinates.json");
    const badTime = await loadFixture("invalid_exact_timestamp.json");

    const batchResp = await fetch(baseUrl, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ events: [valid, { ...valid }, badCoords, badTime] }),
    });
    assertEquals(batchResp.status, 200);
    const body = await batchResp.json();
    assertEquals(body.accepted_count, 1);
    assertEquals(body.duplicate_count, 1);
    assertEquals(body.rejected_count, 2);
  } finally {
    await server.shutdown();
  }
});
