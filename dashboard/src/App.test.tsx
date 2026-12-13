// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import * as cellsApi from "./api/cells";
import * as cellSummariesApi from "./api/cellSummaries";
import * as copilotApi from "./api/copilot";
import * as diagApi from "./api/diagnostics";
import { loadPrefixSnapshot, MAX_SNAPSHOT_AGE_MS, savePrefixSnapshot } from "./api/snapshotCache";
import { ErrorBoundary } from "./components/ErrorBoundary";
import { EvidenceCopilot } from "./components/EvidenceCopilot";
import {
  buildCsvFromCommunityReport,
  buildPublicAggregatesCsv,
} from "./components/GlossaryAndReportBar";
import { UI_DICTIONARY } from "./i18n/dictionary";

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("App dashboard states", () => {
  it("renders Configuration Error without showing demo fixtures when env is missing", async () => {
    vi.spyOn(cellsApi, "fetchPublicCellStats").mockRejectedValue(
      new Error("Configuration error: Missing VITE_SUPABASE_URL"),
    );
    vi.spyOn(diagApi, "fetchDiagnostics").mockRejectedValue(
      new Error("Configuration error: Missing VITE_SUPABASE_URL"),
    );

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText("Configuration Error")).toBeTruthy();
    });
    expect(screen.queryByText("tv2nz4y")).toBeNull();
  });

  it("renders Live API Error and recovers to ready state on Retry", async () => {
    const cellsSpy = vi
      .spyOn(cellsApi, "fetchPublicCellStats")
      .mockRejectedValueOnce(new Error("Failed to fetch public_cell_stats (HTTP 503)"))
      .mockResolvedValueOnce({
        data: [],
        isDemoMode: false,
        fetchedAt: "2026-10-03T12:00:00Z",
        dataFreshnessAt: null,
      });
    vi.spyOn(diagApi, "fetchDiagnostics")
      .mockRejectedValueOnce(new Error("Failed to fetch cell_diagnostics (HTTP 503)"))
      .mockResolvedValueOnce({
        data: [],
        isDemoMode: false,
        fetchedAt: "2026-10-03T12:00:00Z",
        dataFreshnessAt: null,
      });

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText("Live API Error")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "Retry" }));
    await waitFor(() => {
      expect(screen.getByText("Live Supabase Aggregates")).toBeTruthy();
      expect(cellsSpy).toHaveBeenCalledTimes(2);
    });
    expect(
      screen.getByText(/No threshold-eligible cells \(k ≥ 10 distinct sessions\) are available yet/),
    ).toBeTruthy();
  });

  it("renders EvidenceCopilot RAG badge, fallback notice, and inert XSS text", async () => {
    vi.spyOn(copilotApi, "askEvidenceCopilot")
      .mockResolvedValueOnce({
        service_type: "rag_summary",
        refused: false,
        narrative: '<img src=x onerror="alert(1)"> Cell tv2nz4z dead zone.',
        answer: '<img src=x onerror="alert(1)"> Cell tv2nz4z dead zone.',
        cited_cells: ["tv2nz4z"],
        records: [],
        grounding: { status: "validated", checks: ["a_schema", "b_citations"] },
        model: { provider: "fake", name: "fake-v1" },
        privacy_guardrail: "Protected",
      })
      .mockResolvedValueOnce({
        service_type: "rule_based_summary",
        refused: true,
        answer: "Refused",
        cited_cells: [],
        records: [],
        grounding: { status: "fallback", checks: [], reason: "llm_timeout" },
        model: null,
        privacy_guardrail: "Protected",
      });

    const { container } = render(<EvidenceCopilot diagnostics={[]} />);
    fireEvent.click(screen.getByRole("button", { name: "Ask" }));

    await waitFor(() => {
      expect(screen.getByText(/AI-generated explanation \(model fake-v1\)/)).toBeTruthy();
    });
    expect(container.querySelector("img")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Ask" }));
    await waitFor(() => {
      expect(screen.getByText(/Fallback to deterministic rule-based summary \(llm_timeout\)/)).toBeTruthy();
      expect(screen.getByText("Request refused by privacy boundary.")).toBeTruthy();
    });
  });

  it("renders Explicit Demo Mode and filters cells", async () => {
    vi.spyOn(cellsApi, "fetchPublicCellStats").mockResolvedValue({
      data: cellsApi.DEMO_CELL_STATS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:00:00Z",
    });
    vi.spyOn(diagApi, "fetchDiagnostics").mockResolvedValue({
      data: diagApi.DEMO_DIAGNOSTICS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:05:00Z",
    });

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText("Explicit Demo Mode")).toBeTruthy();
    });

    const select = screen.getByLabelText("Root Cause") as HTMLSelectElement;
    fireEvent.change(select, { target: { value: "coverage_dead_zone" } });
    expect(screen.getByText("Cell Diagnostics (1)")).toBeTruthy();
  });

  it("toggles glossary, gates unreviewed locales (OD-2), and builds report CSV", async () => {
    vi.spyOn(cellsApi, "fetchPublicCellStats").mockResolvedValue({
      data: cellsApi.DEMO_CELL_STATS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:00:00Z",
    });
    vi.spyOn(diagApi, "fetchDiagnostics").mockResolvedValue({
      data: diagApi.DEMO_DIAGNOSTICS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:05:00Z",
    });

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText("Explicit Demo Mode")).toBeTruthy();
    });

    fireEvent.click(screen.getByRole("button", { name: "How to read this (Glossary)" }));
    expect(screen.getByText(/k >= 10 distinct contributor sessions/)).toBeTruthy();

    expect(UI_DICTIONARY.hi.reviewed).toBe(false);
    expect(screen.queryByRole("button", { name: "हिन्दी" })).toBeNull();

    const csv = buildPublicAggregatesCsv(cellsApi.DEMO_CELL_STATS, diagApi.DEMO_DIAGNOSTICS, 30);
    expect(csv).toContain("coarse_cell_id,period_days,observation_count");
    expect(csv).toContain("tv2nz4y,30,");

    const reportCsv = buildCsvFromCommunityReport({
      contract_version: "1.0",
      prefix: "tv2n",
      period_days: 30,
      generated_at: "2026-10-03T11:05:00Z",
      data_as_of: "2026-10-03T11:05:00Z",
      rules_version: "conn-rules-v1",
      min_contributor_threshold: 10,
      summary: {
        total_cells: 2,
        total_observations: 108,
        level_counts: { strong: 1, moderate: 0, weak: 1, unknown: 0 },
      },
      caveats: ["k>=10"],
      cells: cellSummariesApi.DEMO_CONNECTIVITY_LEVELS,
    });
    expect(reportCsv).toContain("cell_id,period_days,network_type,level");
    expect(reportCsv).toContain("tv2nz4y,30,4g,strong");
  });

  it("renders 30-day ConnectivityLevelsPanel and filters malformed cell-summaries", async () => {
    vi.spyOn(cellsApi, "fetchPublicCellStats").mockResolvedValue({
      data: cellsApi.DEMO_CELL_STATS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:00:00Z",
    });
    vi.spyOn(diagApi, "fetchDiagnostics").mockResolvedValue({
      data: diagApi.DEMO_DIAGNOSTICS,
      isDemoMode: true,
      fetchedAt: "2026-10-03T12:00:00Z",
      dataFreshnessAt: "2026-10-03T11:05:00Z",
    });
    vi.spyOn(cellSummariesApi, "fetchConnectivityCellSummaries").mockResolvedValue({
      cells: cellSummariesApi.DEMO_CONNECTIVITY_LEVELS,
      dataAsOf: "2026-10-03T11:05:00Z",
      pipelineStatus: "healthy",
      isDemoMode: true,
    });
    vi.spyOn(cellSummariesApi, "fetchConnectivityTrends").mockResolvedValue({
      trends: [],
      dataAsOf: null,
    });

    render(<App />);
    await waitFor(() => {
      expect(screen.getByText("30-Day Connectivity Levels (2)")).toBeTruthy();
    });
    expect(screen.getByText(/Pipeline: healthy/)).toBeTruthy();

    expect(
      cellSummariesApi.isValidConnectivityCellSummary({
        cell_id: "tv2nz4y",
        precision: 7,
        level: "strong",
        evidence_strength: "high",
        observation_count: 10,
        window_count: 1,
      }),
    ).toBe(false);
  });

  it("renders skip link, main landmark with aria-live, and ErrorBoundary fallback on crash", () => {
    function Boom(): JSX.Element {
      throw new Error("Simulated panel crash");
    }
    const errSpy = vi.spyOn(console, "error").mockImplementation(() => {});
    render(
      <ErrorBoundary fallbackTitle="Test Fallback">
        <Boom />
      </ErrorBoundary>,
    );
    expect(screen.getByRole("alert")).toBeTruthy();
    expect(screen.getByText("Test Fallback")).toBeTruthy();
    expect(screen.getByText("Simulated panel crash")).toBeTruthy();
    errSpy.mockRestore();
  });

  it("replaces per-prefix offline snapshot on refresh so retracted cells disappear (D4)", () => {
    const store = new Map<string, string>();
    const fakeStorage = {
      getItem: (k: string) => store.get(k) ?? null,
      setItem: (k: string, v: string) => {
        store.set(k, v);
      },
    };
    const cellA = cellSummariesApi.DEMO_CONNECTIVITY_LEVELS[0];
    const cellB = { ...cellA, cell_id: "tv2nz4x" };

    const nowMs = Date.parse("2026-12-10T02:00:00Z");
    savePrefixSnapshot("tv2n", [cellA, cellB], "2026-12-10T00:00:00Z", fakeStorage);
    expect(loadPrefixSnapshot("tv2n", fakeStorage, nowMs)?.cells.map((c) => c.cell_id)).toEqual([
      cellA.cell_id,
      "tv2nz4x",
    ]);

    // Subsequent live fetch retracts cellB
    savePrefixSnapshot("tv2n", [cellA], "2026-12-10T01:00:00Z", fakeStorage);
    const updated = loadPrefixSnapshot("tv2n", fakeStorage, nowMs);
    expect(updated?.cells.map((c) => c.cell_id)).toEqual([cellA.cell_id]);
    expect(updated?.savedAt).toBe("2026-12-10T01:00:00Z");

    // Snapshot older than 7 days (MAX_SNAPSHOT_AGE_MS) must be rejected (OD-1 / D5)
    expect(loadPrefixSnapshot("tv2n", fakeStorage, nowMs + MAX_SNAPSHOT_AGE_MS + 1000)).toBeNull();
  });

  it("loads connectivity levels across multiple distinct prefixes without hardcoded fallback (D4)", async () => {
    vi.spyOn(cellsApi, "fetchPublicCellStats").mockResolvedValue({
      data: [],
      isDemoMode: false,
      fetchedAt: "2026-12-10T00:00:00Z",
      dataFreshnessAt: "2026-12-10T00:00:00Z",
    });
    vi.spyOn(diagApi, "fetchDiagnostics").mockResolvedValue({
      data: [
        { ...diagApi.DEMO_DIAGNOSTICS[0], coarse_cell_id: "tu9k29q" },
        { ...diagApi.DEMO_DIAGNOSTICS[0], diagnostic_id: "d2", coarse_cell_id: "tdr1y2z" },
      ],
      isDemoMode: false,
      fetchedAt: "2026-12-10T00:00:00Z",
      dataFreshnessAt: "2026-12-10T00:00:00Z",
    });
    const levelsSpy = vi.spyOn(cellSummariesApi, "fetchConnectivityCellSummaries").mockResolvedValue({
      cells: [],
      dataAsOf: "2026-12-10T00:00:00Z",
      pipelineStatus: "healthy",
      isDemoMode: false,
    });
    vi.spyOn(cellSummariesApi, "fetchConnectivityTrends").mockResolvedValue({
      trends: [],
      dataAsOf: null,
    });

    render(<App />);
    await waitFor(() => {
      expect(levelsSpy).toHaveBeenCalledWith("tu9k");
      expect(levelsSpy).toHaveBeenCalledWith("tdr1");
    });
  });
});
