import { ApiEnvConfig, isExplicitDemoMode, validateLiveEnvConfig } from "../config";
import { DiagnosticResult } from "../types";
import { isValidDiagnosticResult, selectLatestPerCell } from "./validators";

export const DEMO_DIAGNOSTICS: DiagnosticResult[] = [
  {
    diagnostic_id: "diag_demo_001",
    coarse_cell_id: "tv2nz4y",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T11:00:00Z",
    classification: "healthy_coverage",
    classification_method: "rules",
    evidence_strength: "medium",
    prediction_confidence: 0.8,
    supporting_evidence: [
      { metric: "rsrp_median", value: -85, unit: "dBm", observation: "Adequate median RSRP" },
      { metric: "signal_failure_ratio", value: 0.02, unit: "ratio", observation: "Low failure ratio" },
    ],
    alternative_explanations: ["Localized indoor dead spots not captured in aggregate"],
    observation_count: 35,
    distinct_session_count: 14,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "rules-v2",
    requires_verification: false,
    generated_at: "2026-10-03T11:05:00Z",
  },
  {
    diagnostic_id: "diag_demo_002",
    coarse_cell_id: "tv2nz4z",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T11:00:00Z",
    classification: "coverage_dead_zone",
    classification_method: "rules",
    evidence_strength: "medium",
    prediction_confidence: 0.76,
    supporting_evidence: [
      { metric: "rsrp_median", value: -116, unit: "dBm", observation: "Persistently weak median RSRP" },
      { metric: "no_service_ratio", value: 0.18, unit: "ratio", observation: "Recurring no-service observations" },
    ],
    alternative_explanations: ["Terrain shadowing", "Indoor attenuation"],
    observation_count: 36,
    distinct_session_count: 12,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "rules-v2",
    requires_verification: true,
    generated_at: "2026-10-03T11:05:00Z",
  },
  {
    diagnostic_id: "diag_demo_003",
    coarse_cell_id: "tv2nz5b",
    analysis_window_start: "2026-10-03T10:00:00Z",
    analysis_window_end: "2026-10-03T11:00:00Z",
    classification: "congestion_like_degradation",
    classification_method: "rules",
    evidence_strength: "medium",
    prediction_confidence: 0.75,
    supporting_evidence: [
      { metric: "rsrp_median", value: -86, unit: "dBm", observation: "Signal strength is adequate" },
      { metric: "download_speed_median_mbps", value: 1.4, unit: "Mbps", observation: "Low throughput despite adequate signal" },
      { metric: "latency_median_ms", value: 265, unit: "ms", observation: "Elevated median latency" },
    ],
    alternative_explanations: ["Backhaul bottleneck", "Unobserved interference"],
    observation_count: 42,
    distinct_session_count: 14,
    privacy_threshold_met: true,
    evidence_source: "observed_aggregate",
    model_version: "rules-v2",
    requires_verification: true,
    generated_at: "2026-10-03T11:05:00Z",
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
  dataFreshnessAt: string | null;
}> {
  const fetchedAt = new Date().toISOString();
  if (isExplicitDemoMode(env)) {
    const latest = selectLatestPerCell(DEMO_DIAGNOSTICS, (r) => r.analysis_window_end);
    const maxTime = latest.reduce<string | null>(
      (acc, r) => (!acc || r.generated_at > acc ? r.generated_at : acc),
      null,
    );
    return { data: latest, isDemoMode: true, fetchedAt, dataFreshnessAt: maxTime };
  }

  const checked = validateLiveEnvConfig(env);
  if (!checked.ok) {
    throw new Error(`Configuration error: ${checked.error}`);
  }

  const url = `${checked.supabaseUrl}/rest/v1/cell_diagnostics?privacy_threshold_met=eq.true&distinct_session_count=gte.10&order=analysis_window_end.desc&limit=500`;
  const res = await fetchFn(url, {
    headers: {
      apikey: checked.supabaseAnonKey,
      Authorization: `Bearer ${checked.supabaseAnonKey}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch cell_diagnostics (HTTP ${res.status})`);
  }
  const raw = (await res.json()) as unknown;
  if (!Array.isArray(raw) || !raw.every(isValidDiagnosticResult)) {
    throw new Error("Invalid cell_diagnostics payload received from API");
  }
  const latest = selectLatestPerCell(raw, (r) => r.analysis_window_end);
  const maxTime = latest.reduce<string | null>(
    (acc, r) => (!acc || r.generated_at > acc ? r.generated_at : acc),
    null,
  );
  return { data: latest, isDemoMode: false, fetchedAt, dataFreshnessAt: maxTime };
}
