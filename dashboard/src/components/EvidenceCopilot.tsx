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
  const [loading, setLoading] = useState(false);

  async function handleSubmit(e: FormEvent) {
    e.preventDefault();
    if (!question.trim()) return;
    setLoading(true);
    try {
      const res = await askEvidenceCopilot(question, diagnostics);
      setResponse(res);
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="panel">
      <h2>Evidence Copilot</h2>
      <p className="muted">
        Queries only threshold-gated aggregate diagnostics (k &ge; 10). Never accesses raw telemetry.
      </p>
      <form onSubmit={handleSubmit} className="copilot-form">
        <input
          type="text"
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about coverage gaps, outages, or evening degradation..."
        />
        <button type="submit" disabled={loading}>
          {loading ? "Analyzing..." : "Ask"}
        </button>
      </form>
      {response && (
        <div className="copilot-output">
          <pre>{response.answer}</pre>
          <small className="muted">{response.privacy_guardrail}</small>
        </div>
      )}
    </section>
  );
}
