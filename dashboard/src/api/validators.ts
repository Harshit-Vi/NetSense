import { DiagnosticResult, PublicCellStat } from "../types";

const ALLOWED_CLASSIFICATIONS = new Set([
  "healthy_coverage",
  "coverage_dead_zone",
  "congestion_like_degradation",
  "handover_instability",
  "service_outage",
  "interference_suspected",
  "unclassified_degradation",
]);

const CELL_ID_REGEX = /^[0-9b-hjkmnp-z]{5,7}$/;

export function isValidPublicCellStat(raw: unknown): raw is PublicCellStat {
  if (typeof raw !== "object" || raw === null) return false;
  const r = raw as Record<string, unknown>;
  return (
    typeof r.coarse_cell_id === "string" &&
    CELL_ID_REGEX.test(r.coarse_cell_id) &&
    typeof r.window_start === "string" &&
    typeof r.window_end === "string" &&
    typeof r.network_type === "string" &&
    typeof r.observation_count === "number" &&
    r.observation_count >= 15 &&
    typeof r.distinct_session_count === "number" &&
    r.distinct_session_count >= 10
  );
}

export function isValidDiagnosticResult(raw: unknown): raw is DiagnosticResult {
  if (typeof raw !== "object" || raw === null) return false;
  const r = raw as Record<string, unknown>;
  return (
    typeof r.diagnostic_id === "string" &&
    typeof r.coarse_cell_id === "string" &&
    CELL_ID_REGEX.test(r.coarse_cell_id) &&
    typeof r.analysis_window_start === "string" &&
    typeof r.analysis_window_end === "string" &&
    typeof r.classification === "string" &&
    ALLOWED_CLASSIFICATIONS.has(r.classification) &&
    (r.classification_method === "rules" || r.classification_method === "ml_model") &&
    (r.evidence_strength === "low" ||
      r.evidence_strength === "medium" ||
      r.evidence_strength === "high") &&
    typeof r.prediction_confidence === "number" &&
    Array.isArray(r.supporting_evidence) &&
    Array.isArray(r.alternative_explanations) &&
    typeof r.observation_count === "number" &&
    typeof r.distinct_session_count === "number" &&
    r.distinct_session_count >= 10 &&
    r.privacy_threshold_met === true &&
    (r.evidence_source === "observed_aggregate" || r.evidence_source === "inferred_estimate") &&
    typeof r.requires_verification === "boolean" &&
    typeof r.generated_at === "string"
  );
}

export function selectLatestPerCell<T extends { coarse_cell_id: string }>(
  rows: T[],
  timeSelector: (row: T) => string,
): T[] {
  const latest = new Map<string, T>();
  for (const row of rows) {
    const existing = latest.get(row.coarse_cell_id);
    if (!existing || timeSelector(row) > timeSelector(existing)) {
      latest.set(row.coarse_cell_id, row);
    }
  }
  return Array.from(latest.values());
}
