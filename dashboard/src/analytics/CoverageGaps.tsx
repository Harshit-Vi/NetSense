import { DiagnosticResult } from "../types";

export function CoverageGaps({ diagnostics }: { diagnostics: DiagnosticResult[] }) {
  const gaps = diagnostics.filter(
    (d) =>
      d.classification === "coverage_dead_zone" || d.classification === "service_outage",
  );
  return (
    <section className="panel">
      <h3>Coverage Gaps &amp; Outages ({gaps.length})</h3>
      <ul className="evidence-list">
        {gaps.map((g) => (
          <li key={g.diagnostic_id}>
            <strong>{g.coarse_cell_id}</strong> &mdash; {g.classification} ({g.evidence_source})
          </li>
        ))}
      </ul>
    </section>
  );
}
