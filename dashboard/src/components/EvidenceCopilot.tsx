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
      const res = await askEvidenceCopilot(question, diagnostics);
      setResponse(res);
    } catch (err) {
      setResponse(null);
      setError(err instanceof Error ? err.message : "Evidence Copilot request failed");
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="panel">
      <h2>Evidence Copilot — Rule-based summary (not an LLM)</h2>
      <p className="muted">
        Queries only threshold-gated aggregate diagnostics (k &ge; 10 sessions). Never accesses raw
        telemetry.
      </p>
      <form onSubmit={handleSubmit} className="copilot-form">
        <input
          type="text"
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
          <pre>{response.answer}</pre>
          <small className="muted">{response.privacy_guardrail}</small>
        </div>
      )}
    </section>
  );
}
