export type DiagnosticClassification =
  | "healthy_coverage"
  | "coverage_dead_zone"
  | "congestion_like_degradation"
  | "handover_instability"
  | "service_outage"
  | "interference_suspected"
  | "unclassified_degradation";

export type EvidenceSource = "observed_aggregate" | "inferred_estimate";
export type EvidenceStrength = "low" | "medium" | "high";

export interface SupportingEvidenceItem {
  metric: string;
  value: number | null;
  unit: string;
  observation: string;
}

export interface PublicCellStat {
  coarse_cell_id: string;
  geohash_precision: 5 | 6 | 7;
  window_start: string;
  window_end: string;
  network_type: string;
  operator_class: string | null;
  observation_count: number;
  distinct_session_count: number;
  rsrp_median: number | null;
  sinr_median: number | null;
  signal_failure_ratio: number | null;
  download_speed_median_mbps: number | null;
  latency_median_ms: number | null;
}

export interface DiagnosticResult {
  diagnostic_id: string;
  coarse_cell_id: string;
  analysis_window_start: string;
  analysis_window_end: string;
  classification: DiagnosticClassification;
  classification_method: "rules" | "ml_model";
  evidence_strength: EvidenceStrength;
  prediction_confidence: number;
  supporting_evidence: SupportingEvidenceItem[];
  alternative_explanations: string[];
  observation_count: number;
  distinct_session_count: number;
  privacy_threshold_met: boolean;
  evidence_source: EvidenceSource;
  model_version: string | null;
  requires_verification: boolean;
  generated_at: string;
}

export interface CopilotResponse {
  service_type?: "rule_based_summary" | "rag_summary";
  refused?: boolean;
  answer: string;
  narrative?: string;
  cited_cells: string[];
  records: DiagnosticResult[];
  evidence?: DiagnosticResult[];
  citations?: string[];
  grounding?: {
    status: "validated" | "fallback";
    checks: string[];
    reason?: string;
  };
  model?: { provider: string; name: string } | null;
  retrieval?: { filters: Record<string, unknown>; retrieved_count: number };
  derived_facts?: Array<{ type: string; statement: string; diagnostic_ids: string[] }>;
  data_as_of?: string | null;
  stale_warning?: boolean;
  privacy_guardrail: string;
}

export type ConnectivityLevel = "weak" | "moderate" | "strong" | "unknown";

export interface ConnectivityCellSummary {
  contract_version: "1.0";
  cell_id: string;
  precision: 5 | 6 | 7;
  network_type: string;
  operator_class: string;
  level: ConnectivityLevel;
  level_reason: string;
  evidence_strength: EvidenceStrength;
  observation_count: number;
  window_count: number;
  period_start: string;
  period_end: string;
  last_window_end: string;
  rsrp_median: number | null;
  rsrq_median: number | null;
  sinr_median: number | null;
  drop_ratio: number | null;
  drop_ratio_lower_bound: number | null;
  rules_version: string;
  generated_at: string;
}
