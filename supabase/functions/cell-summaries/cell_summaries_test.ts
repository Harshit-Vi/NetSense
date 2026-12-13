import { assertEquals } from "jsr:@std/assert@1.0.10";
import {
  ConnectivityCellDto,
  handleCellSummariesRequest,
  resetCellSummariesRateLimitsForTest,
} from "./index.ts";

const SAMPLE_CELLS: ConnectivityCellDto[] = [
  {
    contract_version: "1.0",
    cell_id: "tv2nz4y",
    precision: 7,
    network_type: "4g",
    operator_class: "",
    level: "strong",
    level_reason: "strong_signal",
    evidence_strength: "high",
    observation_count: 60,
    window_count: 3,
    period_start: "2026-09-05T12:00:00Z",
    period_end: "2026-10-05T12:00:00Z",
    last_window_end: "2026-10-01T03:00:00Z",
    rsrp_median: -84,
    rsrq_median: null,
    sinr_median: 14,
    drop_ratio: 0.02,
    drop_ratio_lower_bound: 0.0035,
    rules_version: "conn-rules-v1",
    generated_at: "2026-10-05T12:00:00Z",
  },
  {
    // Sub-threshold non-unknown row must be stripped by server filter
    contract_version: "1.0",
    cell_id: "tv2nz4z",
    precision: 7,
    network_type: "4g",
    operator_class: "",
    level: "weak",
    level_reason: "weak_signal",
    evidence_strength: "low",
    observation_count: 10,
    window_count: 1,
    period_start: "2026-09-05T12:00:00Z",
    period_end: "2026-10-05T12:00:00Z",
    last_window_end: "2026-10-01T03:00:00Z",
    rsrp_median: -115,
    rsrq_median: null,
    sinr_median: -3,
    drop_ratio: 0.2,
    drop_ratio_lower_bound: 0.05,
    rules_version: "conn-rules-v1",
    generated_at: "2026-10-05T12:00:00Z",
  },
];

Deno.test("rejects invalid prefix and returns valid prefix envelope without sub-evidence rows", async () => {
  const badReq = new Request("https://netsense.local/functions/v1/cell-summaries?prefix=bad!");
  const badResp = await handleCellSummariesRequest(badReq);
  assertEquals(badResp.status, 400);

  const okReq = new Request("https://netsense.local/functions/v1/cell-summaries?prefix=tv2nz");
  const okResp = await handleCellSummariesRequest(
    okReq,
    () => Promise.resolve({
      cells: SAMPLE_CELLS,
      snapshotGeneratedAt: "2026-10-05T12:00:00Z",
      pipelineStatus: "healthy",
    }),
  );
  assertEquals(okResp.status, 200);
  const body = await okResp.json();
  assertEquals(body.contract_version, "1.0");
  assertEquals(body.prefix, "tv2nz");
  assertEquals(body.cells.length, 1);
  assertEquals(body.cells[0].cell_id, "tv2nz4y");
});

Deno.test("supports regions mode and enforces hard row cap", async () => {
  const regReq = new Request("https://netsense.local/functions/v1/cell-summaries?mode=regions");
  const regResp = await handleCellSummariesRequest(
    regReq,
    () => Promise.resolve({ cells: [], snapshotGeneratedAt: null, pipelineStatus: "unknown" }),
    () => Promise.resolve({
      regions: [{ prefix: "tv2n", cell_count: 1250, last_window_end: "2026-10-05T12:00:00Z" }],
      snapshotGeneratedAt: "2026-10-05T12:00:00Z",
    }),
  );
  assertEquals(regResp.status, 200);
  const regBody = await regResp.json();
  assertEquals(regBody.regions[0].prefix, "tv2n");
  assertEquals(regBody.regions[0].cell_count, 1250);
  assertEquals(regBody.data_as_of, "2026-10-05T12:00:00Z");

  const many = Array.from({ length: 250 }, (_, i) => ({
    ...SAMPLE_CELLS[0],
    cell_id: `tv2n${String(i).padStart(3, "0").replace(/[ailo]/g, "b")}`.slice(0, 7),
  }));
  const capReq = new Request("https://netsense.local/functions/v1/cell-summaries?prefix=tv2n&limit=999");
  const capResp = await handleCellSummariesRequest(capReq, ({ limit }) => Promise.resolve({
    cells: many.slice(0, limit),
    snapshotGeneratedAt: "2026-10-05T12:00:00Z",
    pipelineStatus: "healthy",
  }));
  const capBody = await capResp.json();
  assertEquals(capBody.cells.length, 200);
  assertEquals(typeof capBody.next_cursor, "string");
  assertEquals(capBody.next_after_cell_id, capBody.next_cursor);
});

Deno.test("enforces rate limiting with 429 and Retry-After", async () => {
  resetCellSummariesRateLimitsForTest();
  const req = new Request("https://netsense.local/functions/v1/cell-summaries?mode=regions", {
    headers: { "x-forwarded-for": "198.51.100.10" },
  });
  const okResp = await handleCellSummariesRequest(
    req,
    () => Promise.resolve({ cells: [], snapshotGeneratedAt: null, pipelineStatus: "unknown" }),
    () => Promise.resolve({ regions: [], snapshotGeneratedAt: null }),
    [],
    1,
  );
  assertEquals(okResp.status, 200);

  const limitedResp = await handleCellSummariesRequest(
    req,
    () => Promise.resolve({ cells: [], snapshotGeneratedAt: null, pipelineStatus: "unknown" }),
    () => Promise.resolve({ regions: [], snapshotGeneratedAt: null }),
    [],
    1,
  );
  assertEquals(limitedResp.status, 429);
  assertEquals(typeof limitedResp.headers.get("Retry-After"), "string");
  resetCellSummariesRateLimitsForTest();
});

Deno.test("test_trend_mode_contract validates params and filters sub-evidence history", async () => {
  resetCellSummariesRateLimitsForTest();
  const badDays = await handleCellSummariesRequest(
    new Request("https://netsense.local/functions/v1/cell-summaries?mode=trend&prefix=tv2n&days=14"),
  );
  assertEquals(badDays.status, 400);

  const okResp = await handleCellSummariesRequest(
    new Request("https://netsense.local/functions/v1/cell-summaries?mode=trend&prefix=tv2n&days=30"),
    () => Promise.resolve({ cells: [], snapshotGeneratedAt: null, pipelineStatus: "unknown" }),
    () => Promise.resolve({ regions: [], snapshotGeneratedAt: null }),
    [],
    120,
    () => Promise.resolve({
      snapshotGeneratedAt: "2026-12-07T00:00:00Z",
      trends: [
        {
          snapshot_date: "2026-12-06",
          cell_id: "tv2nz4y",
          precision: 7,
          network_type: "4g",
          operator_class: "",
          level: "strong",
          level_reason: "strong_signal",
          observation_count: 60,
          window_count: 3,
          rules_version: "conn-rules-v1",
        },
      ],
    }),
  );
  assertEquals(okResp.status, 200);
  const body = await okResp.json();
  assertEquals(body.mode, "trend");
  assertEquals(body.days, 30);
  assertEquals(body.trends.length, 1);
  assertEquals(body.trends[0].cell_id, "tv2nz4y");
});
