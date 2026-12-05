import type { ConnectivityCellDto } from "../cell-summaries/index.ts";

const PREFIX_REGEX = /^[0-9b-hjkmnp-z]{4,5}$/;
const ALLOWED_PERIODS = new Set([7, 30, 90]);
const MIN_CONTRIBUTOR_THRESHOLD = 10;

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
    weak_cells: Array<{
      cell_id: string;
      network_type: string;
      level_reason: string;
      observation_count: number;
    }>;
  };
  caveats: string[];
  cells: ConnectivityCellDto[];
}

export type FetchReportCellsFn = (params: {
  prefix: string;
  periodDays: 7 | 30 | 90;
}) => Promise<{
  cells: ConnectivityCellDto[];
  snapshotGeneratedAt: string | null;
}>;

export function buildDeterministicCommunityReport(
  prefix: string,
  periodDays: 7 | 30 | 90,
  cells: ConnectivityCellDto[],
  dataAsOf: string | null,
  generatedAt: string = new Date().toISOString(),
): CommunityReportDto {
  const safeCells = cells.filter((c) => {
    if (!/^[0-9b-hjkmnp-z]{5,7}$/.test(c.cell_id)) return false;
    // Enforce evidence floor on non-unknown levels (XC-01 / API-02).
    if (c.level !== "unknown" && (c.window_count < 3 || c.observation_count < 45)) {
      return false;
    }
    return true;
  });

  const levelCounts = { strong: 0, moderate: 0, weak: 0, unknown: 0 };
  let totalObservations = 0;
  const weakCells: CommunityReportDto["summary"]["weak_cells"] = [];

  for (const c of safeCells) {
    levelCounts[c.level] += 1;
    totalObservations += c.observation_count;
    if (c.level === "weak") {
      weakCells.push({
        cell_id: c.cell_id,
        network_type: c.network_type,
        level_reason: c.level_reason,
        observation_count: c.observation_count,
      });
    }
  }

  weakCells.sort((a, b) => b.observation_count - a.observation_count);

  return {
    contract_version: "1.0",
    prefix,
    period_days: periodDays,
    generated_at: generatedAt,
    data_as_of: dataAsOf,
    rules_version: safeCells[0]?.rules_version ?? "conn-rules-v1",
    min_contributor_threshold: MIN_CONTRIBUTOR_THRESHOLD,
    summary: {
      total_cells: safeCells.length,
      total_observations: totalObservations,
      level_counts: levelCounts,
      weak_cells: weakCells.slice(0, 20),
    },
    caveats: [
      "Derived solely from privacy-protected k>=10 public cell aggregates; no raw telemetry or device identifiers are included.",
      "Handset-observed signal and drop indicators do not confirm tower congestion or operator fault.",
      "Deterministic rule-based report (no generative AI narrative).",
    ],
    cells: safeCells,
  };
}

function getCorsHeaders(req: Request, allowedOrigins: string[]): Record<string, string> {
  const origin = req.headers.get("origin");
  const headers: Record<string, string> = {
    "Access-Control-Allow-Methods": "GET, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Vary": "Origin",
  };
  if (origin && (allowedOrigins.includes("*") || allowedOrigins.includes(origin))) {
    headers["Access-Control-Allow-Origin"] = origin;
  }
  return headers;
}

export async function defaultFetchReportCells(params: {
  prefix: string;
  periodDays: 7 | 30 | 90;
}): Promise<{
  cells: ConnectivityCellDto[];
  snapshotGeneratedAt: string | null;
}> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return { cells: [], snapshotGeneratedAt: null };
  }
  const base = supabaseUrl.replace(/\/+$/, "");
  const headers = { apikey: anonKey, Authorization: `Bearer ${anonKey}`, Accept: "application/json" };
  const q = new URLSearchParams();
  q.set(
    "select",
    "cell_id,precision,network_type,operator_class,level,level_reason,evidence_strength,observation_count,window_count,period_start,period_end,last_window_end,rsrp_median,rsrq_median,sinr_median,drop_ratio,drop_ratio_lower_bound,rules_version,generated_at",
  );
  q.set("cell_id", `like.${params.prefix}*`);
  q.set("order", "cell_id.asc");
  q.set("limit", "500");

  const [cellsResp, statusResp] = await Promise.all([
    fetch(`${base}/rest/v1/connectivity_cell_levels?${q.toString()}`, { headers }),
    fetch(`${base}/rest/v1/analytics_last_publication_v?select=last_successful_at`, { headers }),
  ]);

  const rawCells = cellsResp.ok
    ? ((await cellsResp.json()) as Array<Omit<ConnectivityCellDto, "contract_version">>)
    : [];
  const cells: ConnectivityCellDto[] = rawCells.map((c) => ({
    contract_version: "1.0" as const,
    ...c,
  }));

  let snapshotGeneratedAt: string | null = null;
  if (statusResp.ok) {
    const statusRows = (await statusResp.json()) as Array<{ last_successful_at?: string | null }>;
    snapshotGeneratedAt = statusRows[0]?.last_successful_at ?? null;
  }
  return { cells, snapshotGeneratedAt };
}

const reportRateBuckets = new Map<string, { count: number; resetAt: number }>();

function checkReportRateLimit(req: Request, maxRequests = 60): number | null {
  const key = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ||
    req.headers.get("origin") ||
    "anonymous";
  const now = Date.now();
  const entry = reportRateBuckets.get(key);
  if (!entry || now >= entry.resetAt) {
    reportRateBuckets.set(key, { count: 1, resetAt: now + 60_000 });
    return null;
  }
  entry.count += 1;
  if (entry.count > maxRequests) {
    return Math.max(1, Math.ceil((entry.resetAt - now) / 1000));
  }
  return null;
}

export function createGenerateReportHandler(deps: {
  fetchCells: FetchReportCellsFn;
  allowedOrigins?: string[];
  now?: () => string;
  rateLimitMax?: number;
}) {
  const allowedOrigins = deps.allowedOrigins ?? [];
  const nowFn = deps.now ?? (() => new Date().toISOString());
  const rateLimitMax = deps.rateLimitMax ?? 60;

  return async (req: Request): Promise<Response> => {
    const cors = getCorsHeaders(req, allowedOrigins);
    if (req.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: cors });
    }
    if (req.method !== "GET") {
      return new Response(JSON.stringify({ error: "Method not allowed" }), {
        status: 405,
        headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" },
      });
    }

    const retryAfter = checkReportRateLimit(req, rateLimitMax);
    if (retryAfter !== null) {
      return new Response(JSON.stringify({ error: "Rate limit exceeded" }), {
        status: 429,
        headers: {
          ...cors,
          "Content-Type": "application/json",
          "Cache-Control": "no-store",
          "Retry-After": String(retryAfter),
        },
      });
    }

    const url = new URL(req.url);
    const prefix = (url.searchParams.get("prefix") ?? "").trim().toLowerCase();
    const periodRaw = Number(url.searchParams.get("period_days") ?? "30");

    if (!PREFIX_REGEX.test(prefix)) {
      return new Response(
        JSON.stringify({ error: "Invalid prefix: must be 4 or 5 geohash characters" }),
        { status: 400, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" } },
      );
    }
    if (!Number.isInteger(periodRaw) || !ALLOWED_PERIODS.has(periodRaw)) {
      return new Response(
        JSON.stringify({ error: "Invalid period_days: must be 7, 30, or 90" }),
        { status: 400, headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" } },
      );
    }

    const periodDays = periodRaw as 7 | 30 | 90;
    const { cells, snapshotGeneratedAt } = await deps.fetchCells({ prefix, periodDays });
    const report = buildDeterministicCommunityReport(prefix, periodDays, cells, snapshotGeneratedAt, nowFn());

    return new Response(JSON.stringify(report), {
      status: 200,
      headers: {
        ...cors,
        "Content-Type": "application/json",
        "Cache-Control": "no-store",
      },
    });
  };
}

if (import.meta.main) {
  const handler = createGenerateReportHandler({ fetchCells: defaultFetchReportCells });
  Deno.serve((req: Request) => handler(req));
}
