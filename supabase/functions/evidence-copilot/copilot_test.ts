import { assertEquals, assertStringIncludes } from "jsr:@std/assert@1.0.10";
import { DiagnosticSummaryRecord, handleCopilotRequest } from "./index.ts";

const SAMPLE_RECORDS: DiagnosticSummaryRecord[] = [
  {
    diagnostic_id: "diag_suppressed_001",
    coarse_cell_id: "tv2nz4a",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "coverage_dead_zone",
    classification_method: "rules",
    evidence_strength: "low",
    prediction_confidence: 0.6,
    supporting_evidence: [],
    observation_count: 8,
    distinct_session_count: 4,
    privacy_threshold_met: false,
    evidence_source: "observed_aggregate",
    requires_verification: true,
  },
  {
    diagnostic_id: "diag_public_001",
    coarse_cell_id: "tv2nz4z",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "coverage_dead_zone",
    classification_method: "ml_model",
    evidence_strength: "medium",
    prediction_confidence: 0.84,
    supporting_evidence: [
      { metric: "rsrp_median", value: -115, unit: "dBm", observation: "Weak median RSRP" },
    ],
    observation_count: 48,
    distinct_session_count: 12,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    requires_verification: true,
  },
];

Deno.test("evidence-copilot suppresses under-threshold records and cites eligible cells", async () => {
  const req = new Request("https://netsense.local/functions/v1/evidence-copilot", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ question: "Which cells show weak coverage or dead zones?" }),
  });

  const resp = await handleCopilotRequest(req, async () => SAMPLE_RECORDS);
  assertEquals(resp.status, 200);
  const body = await resp.json();
  assertEquals(body.cited_cells, ["tv2nz4z"]);
  assertStringIncludes(body.answer, "tv2nz4z");
  assertStringIncludes(body.answer, "Observed aggregate");
  assertEquals(body.answer.includes("tv2nz4a"), false);
});

Deno.test("evidence-copilot rejects empty question", async () => {
  const req = new Request("https://netsense.local/functions/v1/evidence-copilot", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ question: "   " }),
  });

  const resp = await handleCopilotRequest(req, async () => SAMPLE_RECORDS);
  assertEquals(resp.status, 400);
});
