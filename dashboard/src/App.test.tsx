// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import App from "./App";
import * as cellsApi from "./api/cells";
import * as diagApi from "./api/diagnostics";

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
});
