import { DiagnosticResult } from "../types";

export function AnomalyAlerts({ diagnostics }: { diagnostics: DiagnosticResult[] }) {
  const alerts = diagnostics.filter(
    (d) => d.classification !== "healthy_coverage" && d.requires_verification,
  );
  return (
    <section className="panel">
      <h3>Verification Alerts ({alerts.length})</h3>
      <ul className="evidence-list">
        {alerts.map((a) => (
          <li key={a.diagnostic_id}>
            <strong>{a.coarse_cell_id}</strong>: {a.classification} (conf:{" "}
            {Math.round(a.prediction_confidence * 100)}%)
          </li>
        ))}
      </ul>
    </section>
  );
}
