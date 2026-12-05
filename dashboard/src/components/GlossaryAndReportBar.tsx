import { useState } from "react";
import { UI_DICTIONARY, UiLocale } from "../i18n/dictionary";
import { DiagnosticResult, PublicCellStat } from "../types";

export function buildPublicAggregatesCsv(
  stats: PublicCellStat[],
  diagnostics: DiagnosticResult[],
  periodDays: number,
): string {
  const diagByCell = new Map(diagnostics.map((d) => [d.coarse_cell_id, d]));
  const header = [
    "coarse_cell_id",
    "period_days",
    "observation_count",
    "rsrp_median",
    "signal_failure_ratio",
    "classification",
    "evidence_source",
    "window_end",
  ].join(",");

  const rows = stats.map((s) => {
    const diag = diagByCell.get(s.coarse_cell_id);
    return [
      s.coarse_cell_id,
      String(periodDays),
      String(s.observation_count),
      s.rsrp_median == null ? "" : String(s.rsrp_median),
      s.signal_failure_ratio == null ? "" : String(s.signal_failure_ratio),
      diag?.classification ?? "unknown",
      diag?.evidence_source ?? "observed_aggregate",
      s.window_end ?? "",
    ].join(",");
  });

  return [header, ...rows].join("\n");
}

interface GlossaryAndReportBarProps {
  locale: UiLocale;
  stats: PublicCellStat[];
  diagnostics: DiagnosticResult[];
  periodDays: number;
  dataFreshnessAt: string | null;
}

export function GlossaryAndReportBar({
  locale,
  stats,
  diagnostics,
  periodDays,
  dataFreshnessAt,
}: GlossaryAndReportBarProps) {
  const [glossaryOpen, setGlossaryOpen] = useState(false);
  const dict = UI_DICTIONARY[locale];

  const handleExportCsv = () => {
    const csv = buildPublicAggregatesCsv(stats, diagnostics, periodDays);
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `netsense-community-report-${periodDays}d.csv`;
    a.click();
    URL.revokeObjectURL(url);
  };

  const handlePrint = () => {
    if (typeof window !== "undefined" && typeof window.print === "function") {
      window.print();
    }
  };

  return (
    <section className="glossary-report-bar">
      <div className="glossary-actions">
        <button type="button" onClick={() => setGlossaryOpen((v) => !v)}>
          {dict.glossaryHeading}
        </button>
        <button type="button" onClick={handleExportCsv}>
          {dict.exportCsv}
        </button>
        <button type="button" onClick={handlePrint}>
          {dict.printReport}
        </button>
      </div>
      {glossaryOpen && (
        <div className="glossary-panel">
          <p>{dict.glossaryBody}</p>
          <p>
            Summary scope: {stats.length} cells • Period: {periodDays}d • Data as of:{" "}
            {dataFreshnessAt ?? "unknown"} • Minimum contributor threshold: k ≥ 10
          </p>
        </div>
      )}
    </section>
  );
}
