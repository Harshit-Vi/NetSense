import { ConnectivityTrendPoint } from "../api/cellSummaries";
import { ConnectivityCellSummary } from "../types";

interface ConnectivityLevelsPanelProps {
  cells: ConnectivityCellSummary[];
  trends?: ConnectivityTrendPoint[];
  dataAsOf: string | null;
  pipelineStatus: "healthy" | "stale" | "unknown";
}

export function ConnectivityLevelsPanel({
  cells,
  trends = [],
  dataAsOf,
  pipelineStatus,
}: ConnectivityLevelsPanelProps) {
  return (
    <section className="panel" aria-label="Published Connectivity Levels">
      <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <h2>30-Day Connectivity Levels ({cells.length})</h2>
        <span className="muted">
          Pipeline: {pipelineStatus}
          {dataAsOf ? ` · Snapshot: ${dataAsOf}` : ""}
        </span>
      </div>
      {cells.length === 0 ? (
        <p className="muted">
          No 30-day connectivity level summaries published for this prefix yet (requires k ≥ 10
          across ≥ 3 windows and ≥ 45 observations).
        </p>
      ) : (
        <ul className="diag-list">
          {cells.map((c) => (
            <li key={`${c.cell_id}-${c.network_type}-${c.operator_class}`}>
              <strong>{c.cell_id}</strong> ({c.network_type.toUpperCase()}) —{" "}
              <span className={`level-badge level-${c.level}`}>{c.level.toUpperCase()}</span>{" "}
              <span>
                ({c.level_reason}, {c.observation_count} obs / {c.window_count} windows,{" "}
                {c.rules_version})
              </span>
            </li>
          ))}
        </ul>
      )}
      {trends.length > 0 && (
        <div style={{ marginTop: "0.75rem" }}>
          <h3>Historical Level Snapshots ({trends.length})</h3>
          <table className="metrics-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Cell</th>
                <th>Level</th>
                <th>Observations / Windows</th>
              </tr>
            </thead>
            <tbody>
              {trends.slice(0, 10).map((t) => (
                <tr key={`${t.snapshot_date}-${t.cell_id}-${t.network_type}`}>
                  <td>{t.snapshot_date}</td>
                  <td>{t.cell_id}</td>
                  <td>{t.level.toUpperCase()}</td>
                  <td>
                    {t.observation_count} / {t.window_count}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
