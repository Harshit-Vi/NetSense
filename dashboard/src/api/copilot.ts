import { CopilotResponse, DiagnosticResult } from "../types";

const SUPABASE_URL = import.meta.env.VITE_SUPABASE_URL as string | undefined;
const SUPABASE_ANON_KEY = import.meta.env.VITE_SUPABASE_ANON_KEY as string | undefined;

export async function askEvidenceCopilot(
  question: string,
  localDiagnostics: DiagnosticResult[],
): Promise<CopilotResponse> {
  if (SUPABASE_URL && SUPABASE_ANON_KEY) {
    const res = await fetch(`${SUPABASE_URL}/functions/v1/evidence-copilot`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        apikey: SUPABASE_ANON_KEY,
        Authorization: `Bearer ${SUPABASE_ANON_KEY}`,
      },
      body: JSON.stringify({ question }),
    });
    if (res.ok) {
      return (await res.json()) as CopilotResponse;
    }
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
      "Local preview over threshold-eligible diagnostics only (distinct_session_count >= 10).",
  };
}
