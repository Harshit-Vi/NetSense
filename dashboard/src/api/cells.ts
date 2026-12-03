import { ApiEnvConfig, isExplicitDemoMode, validateLiveEnvConfig } from "../config";
import { PublicCellStat } from "../types";
import { isValidPublicCellStat, selectLatestPerCell } from "./validators";

export { isExplicitDemoMode };

export const DEMO_CELL_STATS: PublicCellStat[] = [
  {
    coarse_cell_id: "tv2nz4y",
    geohash_precision: 7,
    window_start: "2026-10-03T10:00:00Z",
    window_end: "2026-10-03T11:00:00Z",
    network_type: "4g",
    operator_class: "",
    observation_count: 35,
    distinct_session_count: 14,
    rsrp_median: -85,
    sinr_median: 15,
    signal_failure_ratio: 0.02,
    download_speed_median_mbps: 28.4,
    latency_median_ms: 34,
  },
  {
    coarse_cell_id: "tv2nz4z",
    geohash_precision: 7,
    window_start: "2026-10-03T10:00:00Z",
    window_end: "2026-10-03T11:00:00Z",
    network_type: "4g",
    operator_class: "",
    observation_count: 36,
    distinct_session_count: 12,
    rsrp_median: -116,
    sinr_median: -2,
    signal_failure_ratio: 0.4,
    download_speed_median_mbps: 1.2,
    latency_median_ms: 210,
  },
  {
    coarse_cell_id: "tv2nz5b",
    geohash_precision: 7,
    window_start: "2026-10-03T10:00:00Z",
    window_end: "2026-10-03T11:00:00Z",
    network_type: "4g",
    operator_class: "",
    observation_count: 42,
    distinct_session_count: 14,
    rsrp_median: -86,
    sinr_median: 13,
    signal_failure_ratio: 0.05,
    download_speed_median_mbps: 1.4,
    latency_median_ms: 265,
  },
];

export async function fetchPublicCellStats(
  env: ApiEnvConfig = {
    supabaseUrl: import.meta.env.VITE_SUPABASE_URL,
    supabaseAnonKey: import.meta.env.VITE_SUPABASE_ANON_KEY,
    demoMode: import.meta.env.VITE_DEMO_MODE,
  },
  fetchFn: typeof fetch = fetch,
): Promise<{
  data: PublicCellStat[];
  isDemoMode: boolean;
  fetchedAt: string;
  dataFreshnessAt: string | null;
}> {
  const fetchedAt = new Date().toISOString();
  if (isExplicitDemoMode(env)) {
    const latest = selectLatestPerCell(DEMO_CELL_STATS, (r) => r.window_end);
    const maxTime = latest.reduce<string | null>(
      (acc, r) => (!acc || r.window_end > acc ? r.window_end : acc),
      null,
    );
    return { data: latest, isDemoMode: true, fetchedAt, dataFreshnessAt: maxTime };
  }

  const checked = validateLiveEnvConfig(env);
  if (!checked.ok) {
    throw new Error(`Configuration error: ${checked.error}`);
  }

  const url = `${checked.supabaseUrl}/rest/v1/public_cell_stats?distinct_session_count=gte.10&order=window_end.desc&limit=500`;
  const res = await fetchFn(url, {
    headers: {
      apikey: checked.supabaseAnonKey,
      Authorization: `Bearer ${checked.supabaseAnonKey}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch public_cell_stats (HTTP ${res.status})`);
  }
  const raw = (await res.json()) as unknown;
  if (!Array.isArray(raw) || !raw.every(isValidPublicCellStat)) {
    throw new Error("Invalid public_cell_stats payload received from API");
  }
  const latest = selectLatestPerCell(raw, (r) => r.window_end);
  const maxTime = latest.reduce<string | null>(
    (acc, r) => (!acc || r.window_end > acc ? r.window_end : acc),
    null,
  );
  return { data: latest, isDemoMode: false, fetchedAt, dataFreshnessAt: maxTime };
}
