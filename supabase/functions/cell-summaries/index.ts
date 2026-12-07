export interface ConnectivityCellDto {
  contract_version: "1.0";
  cell_id: string;
  precision: 5 | 6 | 7;
  network_type: string;
  operator_class: string;
  level: "weak" | "moderate" | "strong" | "unknown";
  level_reason: string;
  evidence_strength: "low" | "medium" | "high";
  observation_count: number;
  window_count: number;
  period_start: string;
  period_end: string;
  last_window_end: string;
  rsrp_median: number | null;
  rsrq_median: number | null;
  sinr_median: number | null;
  drop_ratio: number | null;
  drop_ratio_lower_bound: number | null;
  rules_version: string;
  generated_at: string;
}

export interface RegionSummaryDto {
  prefix: string;
  cell_count: number;
  last_window_end: string | null;
}

export interface TrendPointDto {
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

export type FetchTrendsFn = (params: {
  prefix: string;
  days: 7 | 30 | 90;
  networkType?: string;
}) => Promise<{
  trends: TrendPointDto[];
  snapshotGeneratedAt: string | null;
}>;

export type FetchSummariesFn = (params: {
  prefix: string;
  networkType?: string;
  afterCellId?: string;
  limit: number;
}) => Promise<{
  cells: ConnectivityCellDto[];
  snapshotGeneratedAt: string | null;
  pipelineStatus: "healthy" | "stale" | "unknown";
}>;

export type FetchRegionsFn = () => Promise<{
  regions: RegionSummaryDto[];
  snapshotGeneratedAt: string | null;
}>;

const PREFIX_REGEX = /^[0-9b-hjkmnp-z]{4,5}$/;
const ALLOWED_NETWORKS = new Set(["unknown", "2g", "3g", "4g", "5g", "wifi"]);
const ALLOWED_LEVELS = new Set(["weak", "moderate", "strong", "unknown"]);
const MAX_LIMIT = 200;
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_REQUESTS = 120;
const rateBuckets = new Map<string, { count: number; resetAt: number }>();

export function resetCellSummariesRateLimitsForTest() {
  rateBuckets.clear();
}

function checkRateLimit(req: Request, maxRequests = RATE_LIMIT_MAX_REQUESTS): number | null {
  const key = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ||
    req.headers.get("origin") ||
    "anonymous";
  const now = Date.now();
  const entry = rateBuckets.get(key);
  if (!entry || now >= entry.resetAt) {
    rateBuckets.set(key, { count: 1, resetAt: now + RATE_LIMIT_WINDOW_MS });
    return null;
  }
  entry.count += 1;
  if (entry.count > maxRequests) {
    return Math.max(1, Math.ceil((entry.resetAt - now) / 1000));
  }
  return null;
}

function isValidCellRow(r: ConnectivityCellDto): boolean {
  if (!ALLOWED_LEVELS.has(r.level) || !ALLOWED_NETWORKS.has(r.network_type)) return false;
  if (r.level !== "unknown" && (r.window_count < 3 || r.observation_count < 45)) return false;
  return /^[0-9b-hjkmnp-z]{5,7}$/.test(r.cell_id);
}

function getCorsHeaders(req: Request, allowedOrigins: string[]): Record<string, string> {
  const origin = req.headers.get("origin");
  const headers: Record<string, string> = {
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Cache-Control": "no-store",
    Vary: "Origin",
  };
  if (origin && allowedOrigins.includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
  }
  return headers;
}

async function defaultFetchSummaries(params: {
  prefix: string;
  networkType?: string;
  afterCellId?: string;
  limit: number;
}): Promise<{
  cells: ConnectivityCellDto[];
  snapshotGeneratedAt: string | null;
  pipelineStatus: "healthy" | "stale" | "unknown";
}> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return { cells: [], snapshotGeneratedAt: null, pipelineStatus: "unknown" };
  }

  const q = new URLSearchParams();
  q.set(
    "select",
    "cell_id,precision,network_type,operator_class,level,level_reason,evidence_strength,observation_count,window_count,period_start,period_end,last_window_end,rsrp_median,rsrq_median,sinr_median,drop_ratio,drop_ratio_lower_bound,rules_version,generated_at",
  );
  q.set("cell_id", `like.${params.prefix}*`);
  if (params.networkType) q.set("network_type", `eq.${params.networkType}`);
  if (params.afterCellId) q.append("cell_id", `gt.${params.afterCellId}`);
  q.set("order", "cell_id.asc");
  q.set("limit", String(params.limit));

  const base = supabaseUrl.replace(/\/+$/, "");
  const headers = { apikey: anonKey, Authorization: `Bearer ${anonKey}`, Accept: "application/json" };
  const [cellsResp, statusResp] = await Promise.all([
    fetch(`${base}/rest/v1/connectivity_cell_levels?${q.toString()}`, { headers }),
    fetch(`${base}/rest/v1/analytics_last_publication_v?select=last_successful_at`, { headers }),
  ]);

  const rawCells = cellsResp.ok
    ? ((await cellsResp.json()) as Array<Omit<ConnectivityCellDto, "contract_version">>)
    : [];
  const cells: ConnectivityCellDto[] = rawCells
    .map((c) => ({ contract_version: "1.0" as const, ...c }))
    .filter(isValidCellRow);

  let snapshotGeneratedAt: string | null = null;
  let pipelineStatus: "healthy" | "stale" | "unknown" = "unknown";
  if (statusResp.ok) {
    const statusRows = (await statusResp.json()) as Array<{ last_successful_at?: string | null }>;
    snapshotGeneratedAt = statusRows[0]?.last_successful_at ?? null;
    if (snapshotGeneratedAt) {
      const ageMs = Date.now() - Date.parse(snapshotGeneratedAt);
      pipelineStatus = ageMs > 24 * 3_600_000 ? "stale" : "healthy";
    }
  }
  return { cells, snapshotGeneratedAt, pipelineStatus };
}

async function defaultFetchRegions(): Promise<{
  regions: RegionSummaryDto[];
  snapshotGeneratedAt: string | null;
}> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return { regions: [], snapshotGeneratedAt: null };
  }
  const base = supabaseUrl.replace(/\/+$/, "");
  const headers = { apikey: anonKey, Authorization: `Bearer ${anonKey}`, Accept: "application/json" };
  const [viewResp, statusResp] = await Promise.all([
    fetch(`${base}/rest/v1/connectivity_region_counts_v?select=prefix,cell_count,last_window_end&limit=500`, {
      headers,
    }),
    fetch(`${base}/rest/v1/analytics_last_publication_v?select=last_successful_at`, { headers }),
  ]);

  let snapshotGeneratedAt: string | null = null;
  if (statusResp.ok) {
    const statusRows = (await statusResp.json()) as Array<{ last_successful_at?: string | null }>;
    snapshotGeneratedAt = statusRows[0]?.last_successful_at ?? null;
  }

  if (!viewResp.ok) return { regions: [], snapshotGeneratedAt };
  const regions = (await viewResp.json()) as RegionSummaryDto[];
  return { regions, snapshotGeneratedAt };
}

async function defaultFetchTrends(params: {
  prefix: string;
  days: 7 | 30 | 90;
  networkType?: string;
}): Promise<{
  trends: TrendPointDto[];
  snapshotGeneratedAt: string | null;
}> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return { trends: [], snapshotGeneratedAt: null };
  }
  const sinceDate = new Date(Date.now() - params.days * 86_400_000).toISOString().slice(0, 10);
  const q = new URLSearchParams();
  q.set(
    "select",
    "snapshot_date,cell_id,precision,network_type,operator_class,level,level_reason,observation_count,window_count,rules_version",
  );
  q.set("cell_id", `like.${params.prefix}*`);
  q.set("snapshot_date", `gte.${sinceDate}`);
  if (params.networkType) q.set("network_type", `eq.${params.networkType}`);
  q.set("order", "snapshot_date.desc,cell_id.asc");
  q.set("limit", "500");

  const base = supabaseUrl.replace(/\/+$/, "");
  const headers = { apikey: anonKey, Authorization: `Bearer ${anonKey}`, Accept: "application/json" };
  const [trendResp, statusResp] = await Promise.all([
    fetch(`${base}/rest/v1/connectivity_trend_v?${q.toString()}`, { headers }),
    fetch(`${base}/rest/v1/analytics_last_publication_v?select=last_successful_at`, { headers }),
  ]);
  const rawTrends = trendResp.ok ? ((await trendResp.json()) as TrendPointDto[]) : [];
  const trends = rawTrends.filter(
    (t) => t.level === "unknown" || (t.window_count >= 3 && t.observation_count >= 45),
  );
  let snapshotGeneratedAt: string | null = null;
  if (statusResp.ok) {
    const statusRows = (await statusResp.json()) as Array<{ last_successful_at?: string | null }>;
    snapshotGeneratedAt = statusRows[0]?.last_successful_at ?? null;
  }
  return { trends, snapshotGeneratedAt };
}

export async function handleCellSummariesRequest(
  req: Request,
  fetchSummaries: FetchSummariesFn = defaultFetchSummaries,
  fetchRegions: FetchRegionsFn = defaultFetchRegions,
  allowedOrigins: string[] = [],
  rateLimitMax: number = RATE_LIMIT_MAX_REQUESTS,
  fetchTrends: FetchTrendsFn = defaultFetchTrends,
): Promise<Response> {
  const corsHeaders = getCorsHeaders(req, allowedOrigins);
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: corsHeaders });
  }
  if (req.method !== "GET") {
    return Response.json({ error: "Method not allowed" }, { status: 405, headers: corsHeaders });
  }

  const retryAfter = checkRateLimit(req, rateLimitMax);
  if (retryAfter !== null) {
    return Response.json(
      { error: "Rate limit exceeded" },
      { status: 429, headers: { ...corsHeaders, "Retry-After": String(retryAfter) } },
    );
  }

  const url = new URL(req.url);
  if (url.searchParams.get("mode") === "regions") {
    const reg = await fetchRegions();
    return Response.json(
      {
        contract_version: "1.0",
        mode: "regions",
        data_as_of: reg.snapshotGeneratedAt,
        snapshot_generated_at: reg.snapshotGeneratedAt,
        regions: reg.regions,
      },
      { status: 200, headers: corsHeaders },
    );
  }

  if (url.searchParams.get("mode") === "trend") {
    const trendPrefix = (url.searchParams.get("prefix") ?? "").trim().toLowerCase();
    if (!PREFIX_REGEX.test(trendPrefix)) {
      return Response.json(
        { error: "'prefix' must be a 4-5 character geohash prefix" },
        { status: 400, headers: corsHeaders },
      );
    }
    const rawDays = Number(url.searchParams.get("days") ?? "30");
    if (rawDays !== 7 && rawDays !== 30 && rawDays !== 90) {
      return Response.json(
        { error: "'days' must be 7, 30, or 90" },
        { status: 400, headers: corsHeaders },
      );
    }
    const trendNet = url.searchParams.get("network_type")?.trim().toLowerCase();
    if (trendNet && !ALLOWED_NETWORKS.has(trendNet)) {
      return Response.json({ error: "Invalid 'network_type'" }, { status: 400, headers: corsHeaders });
    }
    const tr = await fetchTrends({ prefix: trendPrefix, days: rawDays, networkType: trendNet });
    return Response.json(
      {
        contract_version: "1.0",
        mode: "trend",
        prefix: trendPrefix,
        days: rawDays,
        data_as_of: tr.snapshotGeneratedAt,
        snapshot_generated_at: tr.snapshotGeneratedAt,
        trends: tr.trends,
      },
      { status: 200, headers: corsHeaders },
    );
  }

  const prefix = (url.searchParams.get("prefix") ?? "").trim().toLowerCase();
  if (!PREFIX_REGEX.test(prefix)) {
    return Response.json(
      { error: "'prefix' must be a 4-5 character geohash prefix" },
      { status: 400, headers: corsHeaders },
    );
  }

  const networkType = url.searchParams.get("network_type")?.trim().toLowerCase();
  if (networkType && !ALLOWED_NETWORKS.has(networkType)) {
    return Response.json({ error: "Invalid 'network_type'" }, { status: 400, headers: corsHeaders });
  }

  const afterCellId = url.searchParams.get("after_cell_id")?.trim().toLowerCase();
  if (afterCellId && !/^[0-9b-hjkmnp-z]{5,7}$/.test(afterCellId)) {
    return Response.json({ error: "Invalid 'after_cell_id'" }, { status: 400, headers: corsHeaders });
  }

  const rawLimit = Number(url.searchParams.get("limit") ?? "100");
  const limit = Number.isFinite(rawLimit) ? Math.min(Math.max(Math.trunc(rawLimit), 1), MAX_LIMIT) : 100;

  const data = await fetchSummaries({ prefix, networkType, afterCellId, limit });
  const validCells = data.cells.filter(isValidCellRow).slice(0, limit);
  const nextCursor = validCells.length === limit ? validCells[validCells.length - 1].cell_id : null;

  return Response.json(
    {
      contract_version: "1.0",
      data_as_of: data.snapshotGeneratedAt,
      snapshot_generated_at: data.snapshotGeneratedAt,
      pipeline_status: data.pipelineStatus,
      prefix,
      next_after_cell_id: nextCursor,
      next_cursor: nextCursor,
      cells: validCells,
    },
    { status: 200, headers: corsHeaders },
  );
}

if (import.meta.main) {
  Deno.serve((req: Request) => handleCellSummariesRequest(req));
}
