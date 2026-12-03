import { useCallback, useEffect, useMemo, useState } from "react";
import { AnomalyAlerts } from "./analytics/AnomalyAlerts";
import { CoverageGaps } from "./analytics/CoverageGaps";
import { ForecastPanel } from "./analytics/ForecastPanel";
import { PerformanceTrends } from "./analytics/PerformanceTrends";
import { fetchPublicCellStats } from "./api/cells";
import { fetchDiagnostics } from "./api/diagnostics";
import { CellDetailDrawer } from "./components/CellDetailDrawer";
import { DiagnosticPanel } from "./components/DiagnosticPanel";
import { EvidenceCopilot } from "./components/EvidenceCopilot";
import { EvidenceLegend } from "./components/EvidenceLegend";
import { FilterBar } from "./components/FilterBar";
import { CellMap } from "./map/CellMap";
import { DiagnosticResult, EvidenceSource, PublicCellStat } from "./types";

type LoadStatus = "loading" | "ready" | "error";

export function App() {
  const [stats, setStats] = useState<PublicCellStat[]>([]);
  const [diagnostics, setDiagnostics] = useState<DiagnosticResult[]>([]);
  const [status, setStatus] = useState<LoadStatus>("loading");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(false);
  const [lastUpdatedAt, setLastUpdatedAt] = useState<string | null>(null);
  const [selectedCellId, setSelectedCellId] = useState<string | null>(null);
  const [classificationFilter, setClassificationFilter] = useState<string>("all");
  const [evidenceFilter, setEvidenceFilter] = useState<EvidenceSource | "all">("all");

  const loadData = useCallback(async () => {
    setStatus("loading");
    setErrorMessage(null);
    try {
      const [statsRes, diagRes] = await Promise.all([
        fetchPublicCellStats(),
        fetchDiagnostics(),
      ]);
      setStats(statsRes.data);
      setDiagnostics(diagRes.data);
      setIsDemoMode(statsRes.isDemoMode || diagRes.isDemoMode);
      setLastUpdatedAt(diagRes.fetchedAt);
      setSelectedCellId((prev) => prev ?? diagRes.data[0]?.coarse_cell_id ?? null);
      setStatus("ready");
    } catch (err) {
      setStats([]);
      setDiagnostics([]);
      setIsDemoMode(false);
      setErrorMessage(err instanceof Error ? err.message : "Failed to load connectivity data");
      setStatus("error");
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const filteredDiagnostics = useMemo(() => {
    return diagnostics.filter((d) => {
      if (classificationFilter !== "all" && d.classification !== classificationFilter) {
        return false;
      }
      if (evidenceFilter !== "all" && d.evidence_source !== evidenceFilter) {
        return false;
      }
      return true;
    });
  }, [diagnostics, classificationFilter, evidenceFilter]);

  const selectedDiag =
    filteredDiagnostics.find((d) => d.coarse_cell_id === selectedCellId) ??
    filteredDiagnostics[0] ??
    null;

  const selectedStat =
    stats.find((s) => s.coarse_cell_id === selectedDiag?.coarse_cell_id) ?? null;

  return (
    <div className="app-shell">
      <header className="top-bar">
        <div>
          <h1>NetSense Connectivity Intelligence</h1>
          <p className="muted">
            Privacy-preserving rural mobile diagnostics (k &ge; 10 contributor threshold)
            {lastUpdatedAt ? ` · Last updated: ${lastUpdatedAt}` : ""}
          </p>
        </div>
        <span className={`mode-pill ${status === "error" ? "error" : isDemoMode ? "demo" : "live"}`}>
          {status === "error"
            ? "Live API Error"
            : isDemoMode
              ? "Explicit Demo Mode"
              : "Live Supabase Aggregates"}
        </span>
      </header>

      {status === "loading" && (
        <div className="status-banner" role="status">
          Loading privacy-filtered aggregates and diagnostics...
        </div>
      )}

      {status === "error" && (
        <div className="status-banner error" role="alert">
          <span>
            Live data unavailable: {errorMessage}. Demo fixtures are intentionally not shown on live
            failure.
          </span>
          <button type="button" onClick={() => void loadData()}>
            Retry
          </button>
        </div>
      )}

      {status === "ready" && diagnostics.length === 0 && (
        <div className="status-banner" role="status">
          No threshold-eligible cells (k &ge; 10 distinct sessions) are available yet. Absence of
          data is not evidence of good coverage.
        </div>
      )}

      <FilterBar
        selectedClassification={classificationFilter}
        onClassificationChange={setClassificationFilter}
        selectedEvidenceSource={evidenceFilter}
        onEvidenceSourceChange={setEvidenceFilter}
      />
      <EvidenceLegend />

      <main className="grid-layout">
        <div className="col-main">
          <CellMap
            diagnostics={filteredDiagnostics}
            selectedCellId={selectedDiag?.coarse_cell_id ?? null}
            onSelectCell={setSelectedCellId}
          />
          <PerformanceTrends stats={stats} />
          <EvidenceCopilot diagnostics={diagnostics} />
        </div>

        <aside className="col-side">
          <CellDetailDrawer diagnostic={selectedDiag} stat={selectedStat} />
          <DiagnosticPanel
            diagnostics={filteredDiagnostics}
            selectedCellId={selectedDiag?.coarse_cell_id ?? null}
            onSelectCell={setSelectedCellId}
          />
          <CoverageGaps diagnostics={filteredDiagnostics} />
          <AnomalyAlerts diagnostics={filteredDiagnostics} />
          <ForecastPanel diagnostics={filteredDiagnostics} />
        </aside>
      </main>
    </div>
  );
}

export default App;
