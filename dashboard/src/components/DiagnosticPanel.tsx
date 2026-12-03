import { DiagnosticResult } from "../types";

interface DiagnosticPanelProps {
  diagnostics: DiagnosticResult[];
  selectedCellId: string | null;
  onSelectCell: (cellId: string) => void;
}

export function DiagnosticPanel({
  diagnostics,
  selectedCellId,
  onSelectCell,
}: DiagnosticPanelProps) {
  return (
    <section className="panel">
      <h2>Cell Diagnostics ({diagnostics.length})</h2>
      <div className="diag-list">
        {diagnostics.map((d) => (
          <button
            key={d.diagnostic_id}
            type="button"
            className={`diag-card ${selectedCellId === d.coarse_cell_id ? "selected" : ""}`}
            onClick={() => onSelectCell(d.coarse_cell_id)}
          >
            <div className="diag-header">
              <strong>{d.coarse_cell_id}</strong>
              <span className={`badge ${d.evidence_source}`}>
                {d.evidence_source === "observed_aggregate" ? "Observed" : "Inferred Estimate"}
              </span>
            </div>
            <div className="diag-meta">
              <span>{d.classification}</span>
              <span>
                {d.distinct_session_count} sessions &middot; strength: {d.evidence_strength}
              </span>
            </div>
          </button>
        ))}
      </div>
    </section>
  );
}
