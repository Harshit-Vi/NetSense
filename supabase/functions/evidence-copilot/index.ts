import { createClient } from "@supabase/supabase-js";

export interface DiagnosticSummaryRecord {
  diagnostic_id: string;
  coarse_cell_id: string;
  analysis_window_start: string;
  analysis_window_end: string;
  classification: string;
  classification_method: string;
  evidence_strength: string;
  prediction_confidence: number;
  supporting_evidence: Array<{
    metric: string;
    value: number | null;
    unit: string;
    observation: string;
  }>;
  alternative_explanations?: string[];
  observation_count: number;
  distinct_session_count: number;
  privacy_threshold_met: boolean;
  evidence_source: "observed_aggregate" | "inferred_estimate";
  model_version?: string | null;
  requires_verification: boolean;
}

export interface CopilotOutput {
  service_type: "rule_based_summary";
  refused: boolean;
  answer: string;
  cited_cells: string[];
  records: DiagnosticSummaryRecord[];
  privacy_guardrail: string;
}

export interface CopilotOptions {
  allowedOrigins?: string[];
}

export type FetchDiagnosticsFn = (
  question: string,
) => Promise<DiagnosticSummaryRecord[]>;

const MIN_SESSION_THRESHOLD = 10;

const ALLOWED_CLASSIFICATIONS = new Set([
  "healthy_coverage",
  "coverage_dead_zone",
  "congestion_like_degradation",
  "handover_instability",
  "service_outage",
  "interference_suspected",
  "unclassified_degradation",
]);
const ALLOWED_STRENGTHS = new Set(["low", "medium", "high"]);
const ALLOWED_SOURCES = new Set(["observed_aggregate", "inferred_estimate"]);
const CELL_ID_REGEX = /^[0-9b-hjkmnp-z]{5,7}$/;
const DIAG_ID_REGEX = /^[A-Za-z0-9_.:-]{1,128}$/;

const RESTRICTED_DATA_PATTERN =
  /(raw\s*(telemetry|gps|coordinates|events|data)|telemetry_events|device_session_id|session\s*id|user\s*id|phone\s*(number|id)|imei|imsi|android_id|latitude|longitude|\blat\s*[/,]\s*lon|\bgps\b|\bip\s*address\b|\bexact\s+location|\bhome\s+location|individual\s+(user|device|contributor))/i;

function normalizeQuestion(value: string): string {
  return value
    .normalize("NFKC")
    .replace(/[\u200B-\u200D\uFEFF\u0000-\u001F\u007F]/g, "")
    .trim();
}

function sanitizeText(value: string): string {
  return value
    .normalize("NFKC")
    .replace(/[\u200B-\u200D\uFEFF\u0000-\u001F\u007F]/g, " ")
    .trim();
}

function isValidDbRecord(r: DiagnosticSummaryRecord): boolean {
  return (
    r.privacy_threshold_met === true &&
    r.distinct_session_count >= MIN_SESSION_THRESHOLD &&
    DIAG_ID_REGEX.test(r.diagnostic_id) &&
    CELL_ID_REGEX.test(r.coarse_cell_id) &&
    ALLOWED_CLASSIFICATIONS.has(r.classification) &&
    ALLOWED_STRENGTHS.has(r.evidence_strength) &&
    ALLOWED_SOURCES.has(r.evidence_source)
  );
}

function getCorsHeaders(req: Request, allowedOrigins: string[]): HeadersInit {
  const origin = req.headers.get("origin");
  const headers: Record<string, string> = {
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    Vary: "Origin",
  };
  if (origin && allowedOrigins.includes(origin)) {
    headers["Access-Control-Allow-Origin"] = origin;
  }
  return headers;
}

async function defaultFetchDiagnostics(_question: string): Promise<DiagnosticSummaryRecord[]> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return [];
  }

  const client = createClient(supabaseUrl, anonKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await client
    .from("cell_diagnostics")
    .select(
      "diagnostic_id,coarse_cell_id,analysis_window_start,analysis_window_end,classification,classification_method,evidence_strength,prediction_confidence,supporting_evidence,alternative_explanations,observation_count,distinct_session_count,privacy_threshold_met,evidence_source,model_version,requires_verification",
    )
    .eq("privacy_threshold_met", true)
    .gte("distinct_session_count", MIN_SESSION_THRESHOLD)
    .order("analysis_window_end", { ascending: false })
    .limit(20);

  if (error || !data) {
    return [];
  }
  return data as DiagnosticSummaryRecord[];
}

function selectRelevantRecords(
  question: string,
  records: DiagnosticSummaryRecord[],
): { selected: DiagnosticSummaryRecord[]; keywordMatched: boolean } {
  const eligible = records.filter(isValidDbRecord);
  const q = question.toLowerCase();

  const keywordMap: Array<[string, string]> = [
    ["dead zone", "coverage_dead_zone"],
    ["weak coverage", "coverage_dead_zone"],
    ["congestion", "congestion_like_degradation"],
    ["handover", "handover_instability"],
    ["service outage", "service_outage"],
    ["outage", "service_outage"],
    ["interference", "interference_suspected"],
    ["healthy", "healthy_coverage"],
  ];

  const matchedClasses = new Set<string>();
  for (const [kw, cls] of keywordMap) {
    if (q.includes(kw)) matchedClasses.add(cls);
  }

  const cellMatches = eligible.filter((r) => q.includes(r.coarse_cell_id.toLowerCase()));
  if (cellMatches.length > 0) {
    return { selected: cellMatches.slice(0, 5), keywordMatched: true };
  }

  if (matchedClasses.size === 0) {
    return { selected: eligible.slice(0, 5), keywordMatched: false };
  }
  const filtered = eligible.filter((r) => matchedClasses.has(r.classification));
  return { selected: filtered.slice(0, 5), keywordMatched: true };
}

export function buildGroundedAnswer(
  rawQuestion: string,
  records: DiagnosticSummaryRecord[],
): CopilotOutput {
  const question = normalizeQuestion(rawQuestion);
  if (RESTRICTED_DATA_PATTERN.test(question)) {
    return {
      service_type: "rule_based_summary",
      refused: true,
      answer:
        "Refused: NetSense Evidence Copilot only accesses threshold-gated aggregate diagnostics (distinct_session_count >= 10) and cannot access raw telemetry, GPS coordinates, IP addresses, or device/session identifiers.",
      cited_cells: [],
      records: [],
      privacy_guardrail:
        "Restricted-data request blocked; telemetry_events and identifiers are never accessible.",
    };
  }

  const { selected, keywordMatched } = selectRelevantRecords(question, records);
  if (selected.length === 0) {
    return {
      service_type: "rule_based_summary",
      refused: false,
      answer:
        "Insufficient evidence: No threshold-eligible diagnostic records (distinct_session_count >= 10) matched your query. Under-threshold or unverified cells are not fabricated or released.",
      cited_cells: [],
      records: [],
      privacy_guardrail: "Only threshold-gated aggregate diagnostics are accessible.",
    };
  }

  const classesByCellWindow = new Map<string, Set<string>>();
  for (const r of selected) {
    const key = `${r.coarse_cell_id}|${r.analysis_window_start}|${r.analysis_window_end}`;
    if (!classesByCellWindow.has(key)) classesByCellWindow.set(key, new Set());
    classesByCellWindow.get(key)!.add(r.classification);
  }
  const hasConflicts = Array.from(classesByCellWindow.values()).some((s) => s.size > 1);

  const lines = selected.map((r) => {
    const sourceTag =
      r.evidence_source === "observed_aggregate" ? "Observed aggregate" : "Inferred estimate";
    const verifyTag = r.requires_verification
      ? "Requires field verification"
      : "Not flagged for verification";
    const topMetrics = r.supporting_evidence
      .slice(0, 2)
      .map(
        (e) =>
          `${sanitizeText(e.metric)}=${e.value ?? "null"}${e.unit ? ` ${sanitizeText(e.unit)}` : ""}`,
      )
      .join(", ");
    const alts = (r.alternative_explanations ?? [])
      .slice(0, 2)
      .map(sanitizeText)
      .filter(Boolean)
      .join("; ");
    const versionTag = r.model_version ? sanitizeText(r.model_version) : r.classification_method;
    return `- Cell ${r.coarse_cell_id} (${r.diagnostic_id}, ${r.analysis_window_start} to ${r.analysis_window_end}): ${r.classification} [${sourceTag}, method=${r.classification_method}/${versionTag}, strength=${r.evidence_strength}, score=${r.prediction_confidence}, sessions=${r.distinct_session_count}, ${verifyTag}${topMetrics ? `, evidence: ${topMetrics}` : ""}${alts ? `, alternatives: ${alts}` : ""}].`;
  });

  const header = keywordMatched
    ? `Rule-based summary (not an LLM) over ${selected.length} threshold-eligible record(s):`
    : `No specific category keyword matched; showing ${selected.length} most recent threshold-eligible record(s):`;
  const conflictNote = hasConflicts
    ? "\nConflicting evidence: Multiple classifications exist for the same cell and window; treat conclusions as uncertain."
    : "";
  const hasCongestionLike = selected.some(
    (r) => r.classification === "congestion_like_degradation",
  );
  const cautionNote = hasCongestionLike
    ? "\nNote: Handset observations alone cannot confirm tower utilization; congestion_like_degradation indicates performance deterioration with adequate signal and has alternative causes."
    : "";

  return {
    service_type: "rule_based_summary",
    refused: false,
    answer: `${header}\n${lines.join("\n")}${conflictNote}${cautionNote}`,
    cited_cells: Array.from(new Set(selected.map((r) => r.coarse_cell_id))),
    records: selected,
    privacy_guardrail:
      "Derived solely from privacy-filtered cell_diagnostics (distinct_session_count >= 10); raw telemetry and coordinates are never accessed.",
  };
}

export async function handleCopilotRequest(
  req: Request,
  fetchDiagnostics: FetchDiagnosticsFn = defaultFetchDiagnostics,
  options: CopilotOptions = {},
): Promise<Response> {
  const allowedOrigins =
    options.allowedOrigins ??
    (Deno.env.get("COPILOT_ALLOWED_ORIGINS") ?? "")
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
  const corsHeaders = getCorsHeaders(req, allowedOrigins);

  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405, headers: corsHeaders });
  }

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return Response.json({ error: "Malformed JSON payload" }, { status: 400, headers: corsHeaders });
  }

  const rawQuestion =
    typeof body === "object" &&
    body !== null &&
    typeof (body as Record<string, unknown>).question === "string"
      ? ((body as Record<string, unknown>).question as string)
      : "";

  const question = normalizeQuestion(rawQuestion);
  if (!question || question.length > 500) {
    return Response.json(
      { error: "'question' must be a non-empty string (max 500 chars)" },
      { status: 400, headers: corsHeaders },
    );
  }

  const records = RESTRICTED_DATA_PATTERN.test(question)
    ? []
    : await fetchDiagnostics(question);
  const grounded = buildGroundedAnswer(question, records);
  return Response.json(grounded, { status: 200, headers: corsHeaders });
}

if (import.meta.main) {
  Deno.serve((req: Request) => handleCopilotRequest(req));
}
