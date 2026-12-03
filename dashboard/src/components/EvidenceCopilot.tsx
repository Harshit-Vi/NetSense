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
      <h2>Evidence Copilot (Rule-Based Summary)</h2>
      <p className="muted">
        Queries only threshold-gated aggregate diagnostics (k &ge; 10). Never accesses raw telemetry.
      </p>
      <form onSubmit={handleSubmit} className="copilot-form">
        <input
          type="text"
          aria-label="Evidence Copilot question"
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about coverage gaps, outages, or evening degradation..."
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
          <pre>{response.answer}</pre>
          <small className="muted">{response.privacy_guardrail}</small>
        </div>
      )}
    </section>
  );
}
