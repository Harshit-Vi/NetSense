import { PublicCellStat } from "../types";

export const DEMO_CELL_STATS: PublicCellStat[] = [
  {
    coarse_cell_id: "tv2nz4y",
    geohash_precision: 7,
    window_start: "2026-10-03T10:00:00Z",
    window_end: "2026-10-03T12:00:00Z",
    network_type: "4g",
    operator_class: "operator_a",
    observation_count: 70,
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
    window_end: "2026-10-03T12:00:00Z",
    network_type: "4g",
    operator_class: "operator_a",
    observation_count: 72,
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
    window_end: "2026-10-03T12:00:00Z",
    network_type: "4g",
    operator_class: "operator_a",
    observation_count: 84,
    distinct_session_count: 14,
    rsrp_median: -86,
    sinr_median: 13,
    signal_failure_ratio: 0.05,
    download_speed_median_mbps: 1.4,
    latency_median_ms: 265,
  },
];

export interface ApiEnvConfig {
  supabaseUrl?: string;
  supabaseAnonKey?: string;
  demoMode?: string;
}

export function isExplicitDemoMode(env: ApiEnvConfig): boolean {
  if (env.demoMode === "true") return true;
  return !env.supabaseUrl || !env.supabaseAnonKey;
}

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
}> {
  const fetchedAt = new Date().toISOString();
  if (isExplicitDemoMode(env)) {
    return { data: DEMO_CELL_STATS, isDemoMode: true, fetchedAt };
  }

  const url = `${env.supabaseUrl}/rest/v1/public_cell_stats?distinct_session_count=gte.10&order=window_end.desc&limit=100`;
  const res = await fetchFn(url, {
    headers: {
      apikey: env.supabaseAnonKey!,
      Authorization: `Bearer ${env.supabaseAnonKey!}`,
    },
  });
  if (!res.ok) {
    throw new Error(`Failed to fetch public_cell_stats (HTTP ${res.status})`);
  }
  const rows = (await res.json()) as PublicCellStat[];
  return { data: rows, isDemoMode: false, fetchedAt };
}
