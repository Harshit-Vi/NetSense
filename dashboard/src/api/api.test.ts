import { describe, expect, it } from "vitest";
import diagnosticSchema from "../../../schemas/diagnostic_result.schema.json";
import connectivityCellSchema from "../../../schemas/connectivity_cell.schema.json";
import validConnectivityCell from "../../../schemas/examples/connectivity_cell/valid_connectivity_cell.json";
import e2eDiagnostics from "../../../schemas/examples/generated/e2e_diagnostics.json";
import { isValidDiagnosticResult } from "./validators";
import { isExplicitDemoMode, validateLiveEnvConfig } from "../config";
import { DEMO_CELL_STATS, fetchPublicCellStats } from "./cells";
import { askEvidenceCopilot } from "./copilot";
import { DEMO_DIAGNOSTICS, fetchDiagnostics } from "./diagnostics";

const LIVE_ENV = {
  supabaseUrl: "https://example.supabase.co",
  supabaseAnonKey: "anon-key-placeholder",
  demoMode: "false",
};

function makeFakeJwt(role: string): string {
  const header = btoa(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const payload = btoa(JSON.stringify({ role }));
  return `${header}.${payload}.sig`;
}

describe("dashboard config, runtime guards, and schema parity", () => {
  it("enables demo mode only when VITE_DEMO_MODE=true and rejects missing or service_role config", async () => {
    expect(isExplicitDemoMode({})).toBe(false);
    expect(isExplicitDemoMode({ demoMode: "true" })).toBe(true);
    expect(validateLiveEnvConfig({}).ok).toBe(false);
    expect(
      validateLiveEnvConfig({
        supabaseUrl: "https://example.supabase.co",
        supabaseAnonKey: makeFakeJwt("service_role"),
      }).ok,
    ).toBe(false);

    await expect(fetchPublicCellStats({})).rejects.toThrow("Configuration error:");

    const stats = await fetchPublicCellStats({ demoMode: "true" });
    expect(stats.isDemoMode).toBe(true);
    expect(stats.data).toEqual(DEMO_CELL_STATS);
  });

  it("throws on live HTTP error or malformed payload instead of falling back to demo data", async () => {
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

    const badPayloadFetch = (async () =>
      new Response(JSON.stringify([{ coarse_cell_id: "bad" }]), {
        status: 200,
        headers: { "content-type": "application/json" },
      })) as unknown as typeof fetch;

    await expect(fetchDiagnostics(LIVE_ENV, badPayloadFetch)).rejects.toThrow(
      "Invalid cell_diagnostics payload",
    );
  });

  it("selects latest window per cell on live 200 OK", async () => {
    const older = { ...DEMO_DIAGNOSTICS[0], diagnostic_id: "old", analysis_window_end: "2026-10-03T10:00:00Z" };
    const newer = { ...DEMO_DIAGNOSTICS[0], diagnostic_id: "new", analysis_window_end: "2026-10-03T12:00:00Z" };
    const okFetch = (async () =>
      new Response(JSON.stringify([older, newer]), {
        status: 200,
        headers: { "content-type": "application/json" },
      })) as unknown as typeof fetch;

    const res = await fetchDiagnostics(LIVE_ENV, okFetch);
    expect(res.isDemoMode).toBe(false);
    expect(res.data.length).toBe(1);
    expect(res.data[0].diagnostic_id).toBe("new");
  });

  it("keeps DEMO_DIAGNOSTICS aligned with schemas/diagnostic_result.schema.json required fields", () => {
    const schema = diagnosticSchema as { required: string[] };
    for (const diag of DEMO_DIAGNOSTICS) {
      for (const reqField of schema.required) {
        expect(diag).toHaveProperty(reqField);
      }
      expect(diag.privacy_threshold_met).toBe(true);
      expect(diag.distinct_session_count).toBeGreaterThanOrEqual(10);
    }
  });

  it("validates Python-generated golden E2E diagnostics fixture through dashboard validator", () => {
    const rows = e2eDiagnostics as unknown[];
    expect(rows.length).toBeGreaterThanOrEqual(5);
    expect(rows.every((row) => isValidDiagnosticResult(row))).toBe(true);
  });

  it("aligns valid_connectivity_cell.json with connectivity_cell.schema.json required fields", () => {
    const schema = connectivityCellSchema as { required: string[] };
    for (const reqField of schema.required) {
      expect(validConnectivityCell).toHaveProperty(reqField);
    }
  });
});
