import { DiagnosticResult } from "../types";
import { ApiEnvConfig, isExplicitDemoMode } from "./cells";

export const DEMO_DIAGNOSTICS: DiagnosticResult[] = [
  {
    diagnostic_id: "diag_demo_001",
    coarse_cell_id: "tv2nz4y",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "healthy_coverage",
    classification_method: "rules",
    evidence_strength: "medium",
    prediction_confidence: 0.85,
    supporting_evidence: [
      { metric: "rsrp_median", value: -85, unit: "dBm", observation: "Adequate median RSRP" },
      { metric: "signal_failure_ratio", value: 0.02, unit: "ratio", observation: "Low failure ratio" },
    ],
    alternative_explanations: ["Localized indoor dead spots not captured in aggregate"],
    observation_count: 70,
    distinct_session_count: 14,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "rules-v1",
    requires_verification: false,
    generated_at: "2026-10-03T12:15:00Z",
  },
  {
    diagnostic_id: "diag_demo_002",
    coarse_cell_id: "tv2nz4z",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "coverage_dead_zone",
    classification_method: "ml_model",
    evidence_strength: "medium",
    prediction_confidence: 0.88,
    supporting_evidence: [
      { metric: "rsrp_median", value: -116, unit: "dBm", observation: "SHAP attribution increased class score (+1.82)" },
      { metric: "no_service_ratio", value: 0.18, unit: "ratio", observation: "Recurring no-service observations" },
    ],
    alternative_explanations: ["Terrain shadowing", "Indoor attenuation"],
    observation_count: 72,
    distinct_session_count: 12,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "root-cause-xgb-v1",
    requires_verification: true,
    generated_at: "2026-10-03T12:15:00Z",
  },
  {
    diagnostic_id: "diag_demo_003",
    coarse_cell_id: "tv2nz5b",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "congestion_like_degradation",
    classification_method: "rules",
    evidence_strength: "medium",
    prediction_confidence: 0.78,
    supporting_evidence: [
      { metric: "rsrp_median", value: -86, unit: "dBm", observation: "Signal strength is adequate" },
      { metric: "download_speed_median_mbps", value: 1.4, unit: "Mbps", observation: "Low throughput despite adequate signal" },
    ],
    alternative_explanations: ["Backhaul bottleneck", "Unobserved interference"],
    observation_count: 84,
    distinct_session_count: 14,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "rules-v1",
    requires_verification: true,
    generated_at: "2026-10-03T12:15:00Z",
  },
  {
    diagnostic_id: "diag_demo_004",
    coarse_cell_id: "tv2nz4w",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T12:00:00Z",
    classification: "coverage_dead_zone",
    classification_method: "rules",
    evidence_strength: "low",
    prediction_confidence: 0.6,
    supporting_evidence: [
      { metric: "neighbor_votes", value: 2, unit: "count", observation: "Inferred from adjacent dead-zone cells" },
    ],
    alternative_explanations: ["Under-sampled cell; requires field verification"],
    observation_count: 0,
    distinct_session_count: 0,
    privacy_threshold_met: false,
    evidence_source: "inferred_estimate",
    model_version: "spatial-dbscan-v1",
    requires_verification: true,
    generated_at: "2026-10-03T12:15:00Z",
  },
];

export async function fetchDiagnostics(
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<{
  data: DiagnosticResult[];
  isDemoMode: boolean;
  fetchedAt: string;
}> {
  const fetchedAt = new Date().toISOString();
  if (isExplicitDemoMode(env)) {
    return { data: DEMO_DIAGNOSTICS, isDemoMode: true, fetchedAt };
  }

  const url = `${env.supabaseUrl}/rest/v1/cell_diagnostics?privacy_threshold_met=eq.true&distinct_session_count=gte.10&order=generated_at.desc&limit=100`;
  const res = await fetchFn(url, {
    headers: {
      apikey: env.supabaseAnonKey!,
      Authorization: `Bearer ${env.supabaseAnonKey!}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch cell_diagnostics (HTTP ${res.status})`);
  }
  const rows = (await res.json()) as DiagnosticResult[];
  return { data: rows, isDemoMode: false, fetchedAt };
}
