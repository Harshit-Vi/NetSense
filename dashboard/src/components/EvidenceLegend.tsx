export function EvidenceLegend() {
  return (
    <div className="legend">
      <div className="legend-item">
        <span className="swatch observed" /> Observed Aggregate (k &ge; 10 sessions)
      </div>
      <div className="legend-item">
        <span className="swatch inferred" /> Inferred Estimate (unverified spatial estimate)
      </div>
    </div>
  );
}
