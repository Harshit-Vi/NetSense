import { FormEvent, useState } from "react";
import { askEvidenceCopilot } from "../api/copilot";
import { CopilotResponse, DiagnosticResult } from "../types";

interface EvidenceCopilotProps {
  diagnostics: DiagnosticResult[];
}

export function EvidenceCopilot({ diagnostics }: EvidenceCopilotProps) {
  const [question, setQuestion] = useState(
    "Which geographical cells show weak coverage or congestion-like degradation?",
  );
  const [response, setResponse] = useState<CopilotResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (!question.trim()) return;
    setLoading(true);
    setError(null);
    try {
      const res = await askEvidenceCopilot(question.slice(0, 500), diagnostics);
      setResponse(res);
    } catch (err) {
      setResponse(null);
      setError(err instanceof Error ? err.message : "Evidence Copilot request failed");
    } finally {
      setLoading(false);
    }
  }

  const evidenceRows = response?.evidence ?? response?.records ?? [];
  const isRag =
    response?.service_type === "rag_summary" && response?.grounding?.status === "validated";

  return (
    <section className="panel">
      <h2>
        {isRag
          ? "Evidence Copilot — Grounded RAG Summary"
          : "Evidence Copilot — Rule-based summary (not an LLM)"}
      </h2>
      <p className="muted">
        Queries only threshold-gated aggregate diagnostics (k &ge; 10 sessions). Never accesses raw
        telemetry. Questions (max 500 chars) may be sent to an external AI provider when RAG mode
        is enabled; do not enter personal details.
      </p>
      <form onSubmit={handleSubmit} className="copilot-form">
        <input
          type="text"
          maxLength={500}
          aria-label="Evidence Copilot question"
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about coverage gaps, outages, or congestion-like degradation..."
        />
        <button type="submit" disabled={loading}>
          {loading ? "Analyzing..." : "Ask"}
        </button>
      </form>
      {error && (
        <div className="status-banner error" role="alert">
          {error}
        </div>
      )}
      {response && (
        <div className="copilot-output">
          {isRag && (
            <div className="status-banner" role="status">
              AI-generated explanation (model {response.model?.name ?? "unknown"}) &mdash; verify
              against the cited records
            </div>
          )}
          {response.grounding?.status === "fallback" && (
            <div className="status-banner warning" role="status">
              Fallback to deterministic rule-based summary (
              {response.grounding.reason ?? "guardrail"})
            </div>
          )}
          {response.stale_warning && (
            <div className="status-banner warning" role="status">
              Stale data notice: evidence is older than 24 hours (
              {response.data_as_of ?? "unknown"}).
            </div>
          )}
          {response.refused && (
            <div className="status-banner error" role="alert">
              Request refused by privacy boundary.
            </div>
          )}
          {response.cited_cells.length > 0 && (
            <p className="muted">
              Cited cells: <code>{response.cited_cells.join(", ")}</code>
            </p>
          )}
          <pre>{response.narrative ?? response.answer}</pre>
          {evidenceRows.length > 0 && (
            <table>
              <thead>
                <tr>
                  <th>Cell</th>
                  <th>Classification</th>
                  <th>Source</th>
                  <th>Strength</th>
                  <th>Sessions</th>
                </tr>
              </thead>
              <tbody>
                {evidenceRows.map((row) => (
                  <tr key={row.diagnostic_id}>
                    <td>{row.coarse_cell_id}</td>
                    <td>{row.classification}</td>
                    <td>{row.evidence_source}</td>
                    <td>{row.evidence_strength}</td>
                    <td>{row.distinct_session_count}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
          <small className="muted">{response.privacy_guardrail}</small>
        </div>
      )}
    </section>
  );
}
