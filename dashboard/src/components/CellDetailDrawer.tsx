import { DiagnosticResult, PublicCellStat } from "../types";

interface CellDetailDrawerProps {
  diagnostic: DiagnosticResult | null;
  stat: PublicCellStat | null;
}

export function CellDetailDrawer({ diagnostic, stat }: CellDetailDrawerProps) {
  if (!diagnostic) {
    return (
      <section className="panel">
        <h2>Cell Detail</h2>
        <p className="muted">Select a geohash cell on the map or diagnostics list to inspect evidence.</p>
      </section>
    );
  }

  return (
    <section className="panel">
      <div className="diag-header">
        <h2>Cell {diagnostic.coarse_cell_id}</h2>
        <span className={`badge ${diagnostic.evidence_source}`}>
          {diagnostic.evidence_source}
        </span>
      </div>

      <p className="muted">
        Window: {diagnostic.analysis_window_start} &rarr; {diagnostic.analysis_window_end}
      </p>

      <div className="kv-grid">
        <div><span>Classification</span><strong>{diagnostic.classification}</strong></div>
        <div><span>Method</span><strong>{diagnostic.classification_method} ({diagnostic.model_version ?? "n/a"})</strong></div>
        <div><span>Confidence</span><strong>{Math.round(diagnostic.prediction_confidence * 100)}%</strong></div>
        <div><span>Sessions / Obs</span><strong>{diagnostic.distinct_session_count} / {diagnostic.observation_count}</strong></div>
        {stat && (
          <>
            <div><span>Median RSRP</span><strong>{stat.rsrp_median ?? "null"} dBm</strong></div>
            <div><span>Median Download</span><strong>{stat.download_speed_median_mbps ?? "null"} Mbps</strong></div>
          </>
        )}
      </div>

      <h3>Supporting Evidence</h3>
      <ul className="evidence-list">
        {diagnostic.supporting_evidence.map((ev, idx) => (
          <li key={`${ev.metric}-${idx}`}>
            <code>{ev.metric}</code>: <strong>{ev.value ?? "null"} {ev.unit}</strong> &mdash; {ev.observation}
          </li>
        ))}
      </ul>

      <h3>Alternative Explanations</h3>
      <ul className="evidence-list">
        {diagnostic.alternative_explanations.map((alt) => (
          <li key={alt}>{alt}</li>
        ))}
      </ul>

      {diagnostic.requires_verification && (
        <p className="notice">Requires independent field verification before infrastructure action.</p>
      )}
    </section>
  );
}
