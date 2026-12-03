import { DiagnosticResult } from "../types";

interface CellMapProps {
  diagnostics: DiagnosticResult[];
  selectedCellId: string | null;
  onSelectCell: (cellId: string) => void;
}

const COLOR_MAP: Record<string, string> = {
  healthy_coverage: "#16a34a",
  coverage_dead_zone: "#dc2626",
  congestion_like_degradation: "#d97706",
  handover_instability: "#7c3aed",
  service_outage: "#991b1b",
  interference_suspected: "#0284c7",
  unclassified_degradation: "#64748b",
};

export function CellMap({ diagnostics, selectedCellId, onSelectCell }: CellMapProps) {
  return (
    <section className="panel">
      <h2>Geohash Cell Grid (coarse cells, not GPS routes)</h2>
      <div className="cell-grid">
        {diagnostics.map((d) => {
          const isInferred = d.evidence_source === "inferred_estimate";
          const color = COLOR_MAP[d.classification] ?? "#64748b";
          return (
            <button
              key={d.diagnostic_id}
              type="button"
              onClick={() => onSelectCell(d.coarse_cell_id)}
              className={`cell-tile ${isInferred ? "inferred" : "observed"} ${
                selectedCellId === d.coarse_cell_id ? "active" : ""
              }`}
              style={{ borderColor: color }}
            >
              <span className="cell-id">{d.coarse_cell_id}</span>
              <span className="cell-class" style={{ color }}>
                {d.classification.replaceAll("_", " ")}
              </span>
              <span className="cell-source">
                {isInferred ? "Inferred Estimate" : `Observed (${d.distinct_session_count} sess)`}
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
