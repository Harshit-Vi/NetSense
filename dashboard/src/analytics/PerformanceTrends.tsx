import { PublicCellStat } from "../types";

export function PerformanceTrends({ stats }: { stats: PublicCellStat[] }) {
  return (
    <section className="panel">
      <h3>Observed Aggregate Metrics</h3>
      <table className="metrics-table">
        <thead>
          <tr>
            <th>Cell</th>
            <th>RSRP (dBm)</th>
            <th>Download (Mbps)</th>
            <th>Latency (ms)</th>
            <th>Failure Ratio</th>
          </tr>
        </thead>
        <tbody>
          {stats.map((s) => (
            <tr key={`${s.coarse_cell_id}-${s.window_start}`}>
              <td>{s.coarse_cell_id}</td>
              <td>{s.rsrp_median ?? "null"}</td>
              <td>{s.download_speed_median_mbps ?? "null"}</td>
              <td>{s.latency_median_ms ?? "null"}</td>
              <td>{s.signal_failure_ratio ?? "null"}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}
