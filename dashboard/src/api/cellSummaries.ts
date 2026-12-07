import { ApiEnvConfig, isExplicitDemoMode, validateLiveEnvConfig } from "../config";
import { ConnectivityCellSummary } from "../types";

const CELL_ID_RE = /^[0-9b-hjkmnp-z]{5,7}$/;
const LEVELS = new Set(["weak", "moderate", "strong", "unknown"]);
const STRENGTHS = new Set(["low", "medium", "high"]);

export function isValidConnectivityCellSummary(item: unknown): item is ConnectivityCellSummary {
  if (!item || typeof item !== "object") return false;
  const r = item as Record<string, unknown>;
  if (typeof r.cell_id !== "string" || !CELL_ID_RE.test(r.cell_id)) return false;
  if (r.precision !== 5 && r.precision !== 6 && r.precision !== 7) return false;
  if (typeof r.level !== "string" || !LEVELS.has(r.level)) return false;
  if (typeof r.evidence_strength !== "string" || !STRENGTHS.has(r.evidence_strength)) return false;
  if (typeof r.observation_count !== "number" || typeof r.window_count !== "number") return false;
  if (r.level !== "unknown" && (r.window_count < 3 || r.observation_count < 45)) return false;
  return true;
}

export const DEMO_CONNECTIVITY_LEVELS: ConnectivityCellSummary[] = [
  {
    contract_version: "1.0",
    cell_id: "tv2nz4y",
    precision: 7,
    network_type: "4g",
    operator_class: "",
    level: "strong",
    level_reason: "strong_signal",
    evidence_strength: "high",
    observation_count: 60,
    window_count: 3,
    period_start: "2026-09-05T10:00:00Z",
    period_end: "2026-10-03T11:00:00Z",
    last_window_end: "2026-10-03T11:00:00Z",
    rsrp_median: -85,
    rsrq_median: null,
    sinr_median: 15,
    drop_ratio: 0.02,
    drop_ratio_lower_bound: 0.004,
    rules_version: "conn-rules-v1",
    generated_at: "2026-10-03T11:05:00Z",
  },
  {
    contract_version: "1.0",
    cell_id: "tv2nz4z",
    precision: 7,
    network_type: "4g",
    operator_class: "",
    level: "weak",
    level_reason: "weak_rsrp",
    evidence_strength: "medium",
    observation_count: 48,
    window_count: 3,
    period_start: "2026-09-05T10:00:00Z",
    period_end: "2026-10-03T11:00:00Z",
    last_window_end: "2026-10-03T11:00:00Z",
    rsrp_median: -116,
    rsrq_median: null,
    sinr_median: -2,
    drop_ratio: 0.2,
    drop_ratio_lower_bound: 0.1,
    rules_version: "conn-rules-v1",
    generated_at: "2026-10-03T11:05:00Z",
  },
];

export async function fetchConnectivityCellSummaries(
  prefix: string = "tv2n",
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<{
  cells: ConnectivityCellSummary[];
  dataAsOf: string | null;
  pipelineStatus: "healthy" | "stale" | "unknown";
  isDemoMode: boolean;
}> {
  if (isExplicitDemoMode(env)) {
    return {
      cells: DEMO_CONNECTIVITY_LEVELS.filter((c) => c.cell_id.startsWith(prefix)),
      dataAsOf: "2026-10-03T11:05:00Z",
      pipelineStatus: "healthy",
      isDemoMode: true,
    };
  }

  const checked = validateLiveEnvConfig(env);
  if (!checked.ok) {
    throw new Error(`Configuration error: ${checked.error}`);
  }

  const normalized = prefix.trim().toLowerCase();
  const url = `${checked.supabaseUrl}/functions/v1/cell-summaries?prefix=${encodeURIComponent(normalized)}&limit=200`;
  const res = await fetchFn(url, {
    headers: {
      apikey: checked.supabaseAnonKey,
      Authorization: `Bearer ${checked.supabaseAnonKey}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch cell-summaries (HTTP ${res.status})`);
  }
  const body = (await res.json()) as {
    cells?: unknown[];
    data_as_of?: string | null;
    snapshot_generated_at?: string | null;
    pipeline_status?: "healthy" | "stale" | "unknown";
  };
  const cells = Array.isArray(body.cells) ? body.cells.filter(isValidConnectivityCellSummary) : [];
  return {
    cells,
    dataAsOf: body.data_as_of ?? body.snapshot_generated_at ?? null,
    pipelineStatus: body.pipeline_status ?? "unknown",
    isDemoMode: false,
  };
}

export interface CommunityReportDto {
  contract_version: "1.0";
  prefix: string;
  period_days: 7 | 30 | 90;
  generated_at: string;
  data_as_of: string | null;
  rules_version: string;
  min_contributor_threshold: number;
  summary: {
    total_cells: number;
    total_observations: number;
    level_counts: {
      strong: number;
      moderate: number;
      weak: number;
      unknown: number;
    };
  };
  caveats: string[];
  cells: ConnectivityCellSummary[];
}

export async function fetchCommunityReport(
  prefix: string = "tv2n",
  periodDays: 7 | 30 | 90 = 30,
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<CommunityReportDto> {
  const normalized = prefix.trim().toLowerCase();
  if (isExplicitDemoMode(env)) {
    const cells = DEMO_CONNECTIVITY_LEVELS.filter((c) => c.cell_id.startsWith(normalized));
    return {
      contract_version: "1.0",
      prefix: normalized,
      period_days: periodDays,
      generated_at: "2026-10-03T11:05:00Z",
      data_as_of: "2026-10-03T11:05:00Z",
      rules_version: "conn-rules-v1",
      min_contributor_threshold: 10,
      summary: {
        total_cells: cells.length,
        total_observations: cells.reduce((acc, c) => acc + c.observation_count, 0),
        level_counts: {
          strong: cells.filter((c) => c.level === "strong").length,
          moderate: cells.filter((c) => c.level === "moderate").length,
          weak: cells.filter((c) => c.level === "weak").length,
          unknown: cells.filter((c) => c.level === "unknown").length,
        },
      },
      caveats: [
        "DEMO DATA — synthetic fixtures only.",
        "Derived solely from k>=10 privacy-protected aggregates.",
      ],
      cells,
    };
  }

  const checked = validateLiveEnvConfig(env);
  if (!checked.ok) {
    throw new Error(`Configuration error: ${checked.error}`);
  }
  const url = `${checked.supabaseUrl}/functions/v1/generate-report?prefix=${encodeURIComponent(normalized)}&period_days=${periodDays}`;
  const res = await fetchFn(url, {
    headers: {
      apikey: checked.supabaseAnonKey,
      Authorization: `Bearer ${checked.supabaseAnonKey}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch generate-report (HTTP ${res.status})`);
  }
  const body = (await res.json()) as CommunityReportDto;
  if (body.contract_version !== "1.0" || !Array.isArray(body.cells)) {
    throw new Error("Malformed community report response");
  }
  return {
    ...body,
    cells: body.cells.filter(isValidConnectivityCellSummary),
  };
}

export interface ConnectivityTrendPoint {
  snapshot_date: string;
  cell_id: string;
  precision: 5 | 6 | 7;
  network_type: string;
  operator_class: string;
  level: "weak" | "moderate" | "strong" | "unknown";
  level_reason: string;
  observation_count: number;
  window_count: number;
  rules_version: string;
}

export async function fetchConnectivityTrends(
  prefix: string = "tv2n",
  days: 7 | 30 | 90 = 30,
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<{ trends: ConnectivityTrendPoint[]; dataAsOf: string | null }> {
  const normalized = prefix.trim().toLowerCase();
  if (isExplicitDemoMode(env)) {
    return {
      dataAsOf: "2026-10-03T11:05:00Z",
      trends: DEMO_CONNECTIVITY_LEVELS.filter((c) => c.cell_id.startsWith(normalized)).map((c) => ({
        snapshot_date: "2026-10-03",
        cell_id: c.cell_id,
        precision: c.precision,
        network_type: c.network_type,
        operator_class: c.operator_class,
        level: c.level,
        level_reason: c.level_reason,
        observation_count: c.observation_count,
        window_count: c.window_count,
        rules_version: c.rules_version,
      })),
    };
  }
  const checked = validateLiveEnvConfig(env);
  if (!checked.ok) {
    throw new Error(`Configuration error: ${checked.error}`);
  }
  const url = `${checked.supabaseUrl}/functions/v1/cell-summaries?mode=trend&prefix=${encodeURIComponent(normalized)}&days=${days}`;
  const res = await fetchFn(url, {
    headers: {
      apikey: checked.supabaseAnonKey,
      Authorization: `Bearer ${checked.supabaseAnonKey}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch connectivity trends (HTTP ${res.status})`);
  }
  const body = (await res.json()) as {
    trends?: ConnectivityTrendPoint[];
    data_as_of?: string | null;
    snapshot_generated_at?: string | null;
  };
  const trends = (Array.isArray(body.trends) ? body.trends : []).filter(
    (t) =>
      typeof t.cell_id === "string" &&
      CELL_ID_RE.test(t.cell_id) &&
      (t.level === "unknown" || (t.window_count >= 3 && t.observation_count >= 45)),
  );
  return { trends, dataAsOf: body.data_as_of ?? body.snapshot_generated_at ?? null };
}
