import { describe, expect, it } from "vitest";
import { DEMO_CELL_STATS, fetchPublicCellStats, isExplicitDemoMode } from "./cells";
import { askEvidenceCopilot } from "./copilot";
import { DEMO_DIAGNOSTICS, fetchDiagnostics } from "./diagnostics";

const LIVE_ENV = {
  supabaseUrl: "https://example.supabase.co",
  supabaseAnonKey: "anon-key-placeholder",
  demoMode: "false",
};

describe("dashboard API explicit demo vs live error handling", () => {
  it("uses explicit demo mode only when unconfigured or VITE_DEMO_MODE=true", async () => {
    expect(isExplicitDemoMode({})).toBe(true);
    expect(isExplicitDemoMode({ ...LIVE_ENV, demoMode: "true" })).toBe(true);
    expect(isExplicitDemoMode(LIVE_ENV)).toBe(false);

    const stats = await fetchPublicCellStats({ demoMode: "true" });
    expect(stats.isDemoMode).toBe(true);
    expect(stats.data).toEqual(DEMO_CELL_STATS);
  });

  it("throws on live HTTP error instead of silently falling back to demo data", async () => {
    const failingFetch = (async () =>
      new Response("upstream error", { status: 503 })) as unknown as typeof fetch;

    await expect(fetchPublicCellStats(LIVE_ENV, failingFetch)).rejects.toThrow(
      "Failed to fetch public_cell_stats (HTTP 503)",
    );
    await expect(fetchDiagnostics(LIVE_ENV, failingFetch)).rejects.toThrow(
      "Failed to fetch cell_diagnostics (HTTP 503)",
    );
    await expect(
      askEvidenceCopilot("Which cells show weak coverage?", DEMO_DIAGNOSTICS, LIVE_ENV, failingFetch),
    ).rejects.toThrow("Evidence Copilot request failed (HTTP 503)");
  });

  it("returns empty live array cleanly without substituting demo records", async () => {
    const emptyFetch = (async () =>
      new Response(JSON.stringify([]), {
        status: 200,
        headers: { "content-type": "application/json" },
      })) as unknown as typeof fetch;

    const res = await fetchDiagnostics(LIVE_ENV, emptyFetch);
    expect(res.isDemoMode).toBe(false);
    expect(res.data).toEqual([]);
  });

  it("returns live rows when Supabase responds with 200 OK", async () => {
    const okFetch = (async () =>
      new Response(JSON.stringify([DEMO_DIAGNOSTICS[0]]), {
        status: 200,
        headers: { "content-type": "application/json" },
      })) as unknown as typeof fetch;

    const res = await fetchDiagnostics(LIVE_ENV, okFetch);
    expect(res.isDemoMode).toBe(false);
    expect(res.data.length).toBe(1);
    expect(res.data[0].coarse_cell_id).toBe("tv2nz4y");
  });
});
