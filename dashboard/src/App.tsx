import { lazy, Suspense, useCallback, useEffect, useMemo, useState } from "react";
import { AnomalyAlerts } from "./analytics/AnomalyAlerts";
import { CoverageGaps } from "./analytics/CoverageGaps";
import { ForecastPanel } from "./analytics/ForecastPanel";
import { PerformanceTrends } from "./analytics/PerformanceTrends";
import { fetchPublicCellStats } from "./api/cells";
import { fetchConnectivityCellSummaries, fetchConnectivityTrends, ConnectivityTrendPoint } from "./api/cellSummaries";
import { fetchDiagnostics } from "./api/diagnostics";
import { loadPrefixSnapshot, savePrefixSnapshot } from "./api/snapshotCache";
import { CellDetailDrawer } from "./components/CellDetailDrawer";
import { ConnectivityLevelsPanel } from "./components/ConnectivityLevelsPanel";
import { DiagnosticPanel } from "./components/DiagnosticPanel";
import { ErrorBoundary } from "./components/ErrorBoundary";
import { EvidenceLegend } from "./components/EvidenceLegend";
import { FilterBar } from "./components/FilterBar";
import { GlossaryAndReportBar } from "./components/GlossaryAndReportBar";
import { UI_DICTIONARY, UiLocale } from "./i18n/dictionary";
import { CellMap } from "./map/CellMap";
import { ConnectivityCellSummary, DiagnosticResult, EvidenceSource, PublicCellStat } from "./types";

const EvidenceCopilot = lazy(() =>
  import("./components/EvidenceCopilot").then((m) => ({ default: m.EvidenceCopilot }))
);

type LoadStatus = "loading" | "ready" | "error" | "config_error";
const STALE_DATA_AGE_MS = 24 * 60 * 60 * 1000;

export function App() {
  const [stats, setStats] = useState<PublicCellStat[]>([]);
  const [diagnostics, setDiagnostics] = useState<DiagnosticResult[]>([]);
  const [connectivityLevels, setConnectivityLevels] = useState<ConnectivityCellSummary[]>([]);
  const [connectivityTrends, setConnectivityTrends] = useState<ConnectivityTrendPoint[]>([]);
  const [levelsDataAsOf, setLevelsDataAsOf] = useState<string | null>(null);
  const [pipelineStatus, setPipelineStatus] = useState<"healthy" | "stale" | "unknown">("unknown");
  const [status, setStatus] = useState<LoadStatus>("loading");
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isDemoMode, setIsDemoMode] = useState(false);
  const [fetchedAt, setFetchedAt] = useState<string | null>(null);
  const [dataFreshnessAt, setDataFreshnessAt] = useState<string | null>(null);
  const [selectedCellId, setSelectedCellId] = useState<string | null>(null);
  const [classificationFilter, setClassificationFilter] = useState<string>("all");
  const [evidenceFilter, setEvidenceFilter] = useState<EvidenceSource | "all">("all");
  const [periodDays, setPeriodDays] = useState<7 | 30 | 90>(30);
  const [networkTypeFilter, setNetworkTypeFilter] = useState<string>("all");
  const [locale, setLocale] = useState<UiLocale>("en");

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

      const distinctPrefixes = Array.from(
        new Set(diagRes.data.map((d) => d.coarse_cell_id.slice(0, 4)).filter((p) => p.length === 4)),
      ).slice(0, 6);

      if (distinctPrefixes.length === 0) {
        setConnectivityLevels([]);
        setConnectivityTrends([]);
        setLevelsDataAsOf(null);
        setPipelineStatus("unknown");
      } else {
        const levelResults = await Promise.allSettled(
          distinctPrefixes.map((p) => fetchConnectivityCellSummaries(p)),
        );
        const trendResults = await Promise.allSettled(
          distinctPrefixes.map((p) => fetchConnectivityTrends(p, periodDays)),
        );

        const mergedCells: ConnectivityCellSummary[] = [];
        let latestAsOf: string | null = null;
        let resolvedStatus: "healthy" | "stale" | "unknown" = "unknown";
        let anyFulfilled = false;

        levelResults.forEach((res, idx) => {
          const p = distinctPrefixes[idx];
          if (res.status === "fulfilled") {
            anyFulfilled = true;
            mergedCells.push(...res.value.cells);
            if (!latestAsOf && res.value.dataAsOf) latestAsOf = res.value.dataAsOf;
            if (res.value.pipelineStatus === "healthy") resolvedStatus = "healthy";
            else if (resolvedStatus !== "healthy") resolvedStatus = res.value.pipelineStatus;
            if (!res.value.isDemoMode) {
              savePrefixSnapshot(p, res.value.cells, res.value.dataAsOf ?? new Date().toISOString());
            }
          } else {
            const cached = loadPrefixSnapshot(p);
            if (cached) {
              mergedCells.push(...cached.cells);
              if (!latestAsOf && cached.savedAt) latestAsOf = cached.savedAt;
              if (resolvedStatus === "unknown") resolvedStatus = "stale";
            }
          }
        });

        const mergedTrends: ConnectivityTrendPoint[] = [];
        trendResults.forEach((res) => {
          if (res.status === "fulfilled") mergedTrends.push(...res.value.trends);
        });

        setConnectivityLevels(mergedCells);
        setConnectivityTrends(mergedTrends);
        setLevelsDataAsOf(anyFulfilled ? latestAsOf : latestAsOf);
        setPipelineStatus(resolvedStatus);
      }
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

  const filteredStats = useMemo(() => {
    const cutoffMs = Date.now() - periodDays * 24 * 60 * 60 * 1000;
    return stats.filter((s) => {
      if (networkTypeFilter !== "all" && s.network_type !== networkTypeFilter) {
        return false;
      }
      if (s.window_end && !isDemoMode) {
        const ts = Date.parse(s.window_end);
        if (!Number.isNaN(ts) && ts < cutoffMs) {
          return false;
        }
      }
      return true;
    });
  }, [stats, periodDays, networkTypeFilter, isDemoMode]);

  const filteredDiagnostics = useMemo(() => {
    const allowedCells = new Set(filteredStats.map((s) => s.coarse_cell_id));
    return diagnostics.filter((d) => {
      if (stats.length > 0 && !allowedCells.has(d.coarse_cell_id)) {
        return false;
      }
      if (classificationFilter !== "all" && d.classification !== classificationFilter) {
        return false;
      }
      if (evidenceFilter !== "all" && d.evidence_source !== evidenceFilter) {
        return false;
      }
      return true;
    });
  }, [diagnostics, filteredStats, stats.length, classificationFilter, evidenceFilter]);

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
          <h1>{UI_DICTIONARY[locale].title}</h1>
          <p className="muted">
            Privacy-preserving rural mobile diagnostics (k &ge; 10 rotating sessions, not unique
            people)
            {dataFreshnessAt ? ` · Data freshness: ${dataFreshnessAt}` : ""}
            {fetchedAt ? ` · Fetched: ${fetchedAt}` : ""}
          </p>
        </div>
        <div style={{ display: "flex", gap: "0.5rem", alignItems: "center" }}>
          {Object.entries(UI_DICTIONARY).filter(([, v]) => v.reviewed).length > 1 && (
            <button
              type="button"
              onClick={() => setLocale((prev) => (prev === "en" ? "hi" : "en"))}
            >
              {locale === "en" ? "हिन्दी" : "English"}
            </button>
          )}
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
        </div>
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
        periodDays={periodDays}
        onPeriodDaysChange={setPeriodDays}
        networkType={networkTypeFilter}
        onNetworkTypeChange={setNetworkTypeFilter}
      />
      <GlossaryAndReportBar
        locale={locale}
        prefix={selectedDiag?.coarse_cell_id.slice(0, 4) ?? filteredDiagnostics[0]?.coarse_cell_id.slice(0, 4) ?? ""}
        stats={filteredStats}
        diagnostics={filteredDiagnostics}
        periodDays={periodDays}
        dataFreshnessAt={dataFreshnessAt}
      />
      <EvidenceLegend />

      <a className="skip-link" href="#main-content">
        Skip to main content
      </a>
      <main id="main-content" className="grid-layout" aria-live="polite">
        <ErrorBoundary fallbackTitle="Connectivity map and analytics unavailable">
          <div className="col-main">
            <CellMap
              diagnostics={filteredDiagnostics}
              selectedCellId={selectedDiag?.coarse_cell_id ?? null}
              onSelectCell={setSelectedCellId}
            />
            <ConnectivityLevelsPanel
              cells={connectivityLevels}
              trends={connectivityTrends}
              dataAsOf={levelsDataAsOf}
              pipelineStatus={pipelineStatus}
            />
            <PerformanceTrends stats={stats} />
            <Suspense fallback={<div className="panel muted">Loading Evidence Copilot…</div>}>
              <EvidenceCopilot diagnostics={diagnostics} />
            </Suspense>
          </div>
        </ErrorBoundary>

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
      <footer className="muted" style={{ marginTop: "1.5rem", fontSize: "0.85rem" }}>
        <a href="/privacy.html">Privacy Notice</a> · Rules: conn-rules-v1 · Threshold: k ≥ 10
        rotating sessions
      </footer>
    </div>
  );
}

export default App;
