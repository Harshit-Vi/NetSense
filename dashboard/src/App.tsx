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

type LoadStatus = "loading" | "ready" | "error" | "config_error";
const STALE_DATA_AGE_MS = 24 * 60 * 60 * 1000;

export function App() {
  const [stats, setStats] = useState<PublicCellStat[]>([]);
  const [diagnostics, setDiagnostics] = useState<DiagnosticResult[]>([]);
  const [status, setStatus] = useState<LoadStatus>("loading");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(false);
  const [fetchedAt, setFetchedAt] = useState<string | null>(null);
  const [dataFreshnessAt, setDataFreshnessAt] = useState<string | null>(null);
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
      setFetchedAt(diagRes.fetchedAt);
      setDataFreshnessAt(diagRes.dataFreshnessAt ?? statsRes.dataFreshnessAt);
      setSelectedCellId((prev) => prev ?? diagRes.data[0]?.coarse_cell_id ?? null);
      setStatus("ready");
    } catch (err) {
      setStats([]);
      setDiagnostics([]);
      setIsDemoMode(false);
      const msg = err instanceof Error ? err.message : "Failed to load connectivity data";
      setErrorMessage(msg);
      setStatus(msg.startsWith("Configuration error:") ? "config_error" : "error");
    }
  }, []);

  useEffect(() => {
    void loadData();
  }, [loadData]);

  const isDataStale = useMemo(() => {
    if (!dataFreshnessAt || isDemoMode) return false;
    const ms = Date.parse(dataFreshnessAt);
    return !Number.isNaN(ms) && Date.now() - ms > STALE_DATA_AGE_MS;
  }, [dataFreshnessAt, isDemoMode]);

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
            Privacy-preserving rural mobile diagnostics (k &ge; 10 rotating sessions, not unique
            people)
            {dataFreshnessAt ? ` · Data freshness: ${dataFreshnessAt}` : ""}
            {fetchedAt ? ` · Fetched: ${fetchedAt}` : ""}
          </p>
        </div>
        <span
          className={`mode-pill ${
            status === "error" || status === "config_error"
              ? "error"
              : isDemoMode
                ? "demo"
                : "live"
          }`}
        >
          {status === "config_error"
            ? "Configuration Error"
            : status === "error"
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

      {(status === "error" || status === "config_error") && (
        <div className="status-banner error" role="alert">
          <span>
            {errorMessage}. Demo fixtures are intentionally not shown when live mode fails or is
            unconfigured.
          </span>
          {status === "error" && (
            <button type="button" onClick={() => void loadData()}>
              Retry
            </button>
          )}
        </div>
      )}

      {status === "ready" && isDataStale && (
        <div className="status-banner" role="status">
          Stale data warning: newest diagnostic record is older than 24 hours.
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
