import { DiagnosticResult } from "../types";

export function ForecastPanel({ diagnostics }: { diagnostics: DiagnosticResult[] }) {
  const inferred = diagnostics.filter((d) => d.evidence_source === "inferred_estimate");
  return (
    <section className="panel">
      <h3>Spatial Estimates ({inferred.length})</h3>
      {inferred.length === 0 ? (
        <p className="muted">No inferred spatial estimates in the current filter.</p>
      ) : (
        <ul className="evidence-list">
          {inferred.map((inf) => (
            <li key={inf.diagnostic_id}>
              <strong>{inf.coarse_cell_id}</strong>: {inf.classification} (inferred_estimate, requires field verification)
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
