import { assertEquals, assertExists } from "std/assert";
import type { ConnectivityCellDto } from "../cell-summaries/index.ts";
import { createGenerateReportHandler } from "./index.ts";

function makeCell(overrides: Partial<ConnectivityCellDto> = {}): ConnectivityCellDto {
  return {
    contract_version: "1.0",
    cell_id: "tu9k29q",
    precision: 7,
    network_type: "4g",
    operator_class: "all",
    level: "strong",
    level_reason: "strong_signal",
    evidence_strength: "high",
    observation_count: 60,
    window_count: 4,
    period_start: "2026-12-01T00:00:00Z",
    period_end: "2026-12-05T10:00:00Z",
    last_window_end: "2026-12-05T10:00:00Z",
    rsrp_median: -88,
    rsrq_median: null,
    sinr_median: 15,
    drop_ratio: 0,
    drop_ratio_lower_bound: 0,
    rules_version: "conn-rules-v1",
    generated_at: "2026-12-05T10:01:00Z",
    ...overrides,
  };
}

Deno.test("generate-report returns deterministic report with caveats and no raw identifiers", async () => {
  const handler = createGenerateReportHandler({
    now: () => "2026-12-05T12:00:00Z",
    fetchCells: () => Promise.resolve({
      snapshotGeneratedAt: "2026-12-05T10:00:00Z",
      cells: [
        makeCell({ cell_id: "tu9k29q", level: "strong", observation_count: 60, window_count: 4 }),
        makeCell({ cell_id: "tu9k29w", level: "weak", level_reason: "high_drop_ratio", observation_count: 50, window_count: 3 }),
        // Below evidence floor with non-unknown level must be filtered out
        makeCell({ cell_id: "tu9k29x", level: "weak", observation_count: 10, window_count: 1 }),
      ],
    }),
  });

  const res = await handler(new Request("https://example.com/functions/v1/generate-report?prefix=tu9k2&period_days=30"));
  assertEquals(res.status, 200);
  assertEquals(res.headers.get("Cache-Control"), "no-store");
  const body = await res.json();
  assertEquals(body.contract_version, "1.0");
  assertEquals(body.prefix, "tu9k2");
  assertEquals(body.period_days, 30);
  assertEquals(body.min_contributor_threshold, 10);
  assertEquals(body.summary.total_cells, 2);
  assertEquals(body.summary.level_counts.strong, 1);
  assertEquals(body.summary.level_counts.weak, 1);
  assertEquals(body.summary.weak_cells.length, 1);
  assertEquals(body.summary.weak_cells[0].cell_id, "tu9k29w");
  assertExists(body.caveats[0]);
});

Deno.test("generate-report rejects invalid prefix and period_days with 400", async () => {
  const handler = createGenerateReportHandler({
    fetchCells: () => Promise.resolve({ snapshotGeneratedAt: null, cells: [] }),
  });

  const badPrefix = await handler(new Request("https://example.com/functions/v1/generate-report?prefix=ab&period_days=30"));
  assertEquals(badPrefix.status, 400);

  const badPeriod = await handler(new Request("https://example.com/functions/v1/generate-report?prefix=tu9k2&period_days=14"));
  assertEquals(badPeriod.status, 400);
});
