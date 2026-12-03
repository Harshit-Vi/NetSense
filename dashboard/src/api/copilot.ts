import { ApiEnvConfig, isExplicitDemoMode, validateLiveEnvConfig } from "../config";
import { CopilotResponse, DiagnosticResult } from "../types";

export async function askEvidenceCopilot(
  question: string,
  localDiagnostics: DiagnosticResult[],
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<CopilotResponse> {
  if (!isExplicitDemoMode(env)) {
    const checked = validateLiveEnvConfig(env);
    if (!checked.ok) {
      throw new Error(`Configuration error: ${checked.error}`);
    }
    const res = await fetchFn(`${checked.supabaseUrl}/functions/v1/evidence-copilot`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        apikey: checked.supabaseAnonKey,
        Authorization: `Bearer ${checked.supabaseAnonKey}`,
      },
      body: JSON.stringify({ question }),
    });
    if (!res.ok) {
      throw new Error(`Evidence Copilot request failed (HTTP ${res.status})`);
    }
    return (await res.json()) as CopilotResponse;
  }

  const eligible = localDiagnostics.filter(
    (d) => d.privacy_threshold_met && d.distinct_session_count >= 10,
  );
  const q = question.toLowerCase();
  const matched = eligible.filter(
    (d) =>
      q.includes(d.classification.replaceAll("_", " ")) ||
      q.includes(d.coarse_cell_id) ||
      (q.includes("weak") && d.classification === "coverage_dead_zone") ||
      (q.includes("congestion") && d.classification === "congestion_like_degradation"),
  );
  const selected = (matched.length > 0 ? matched : eligible).slice(0, 4);

  return {
    service_type: "rule_based_summary",
    refused: false,
    answer: selected.length
      ? selected
          .map(
            (d) =>
              `Cell ${d.coarse_cell_id} (${d.analysis_window_start}): ${d.classification} [${d.evidence_source}, sessions=${d.distinct_session_count}, strength=${d.evidence_strength}]`,
          )
          .join("\n")
      : "No threshold-eligible diagnostics (distinct_session_count >= 10) matched.",
    cited_cells: selected.map((d) => d.coarse_cell_id),
    records: selected,
    privacy_guardrail:
      "Explicit demo mode: rule-based summary over local demo fixtures (distinct_session_count >= 10).",
  };
}
