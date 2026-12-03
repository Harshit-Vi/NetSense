import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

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
  observation_count: number;
  distinct_session_count: number;
  privacy_threshold_met: boolean;
  evidence_source: "observed_aggregate" | "inferred_estimate";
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

export type FetchDiagnosticsFn = (
  question: string,
) => Promise<DiagnosticSummaryRecord[]>;

const MIN_SESSION_THRESHOLD = 10;
const RESTRICTED_DATA_PATTERN =
  /(raw\s*(telemetry|gps|coordinates|events|data)|telemetry_events|device_session_id|imei|imsi|android_id|individual\s+(user|device|contributor))/i;

function sanitizeText(value: string): string {
  return value.replace(/[\u0000-\u001F\u007F]/g, " ").trim();
}

async function defaultFetchDiagnostics(_question: string): Promise<DiagnosticSummaryRecord[]> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return [];
  }

  // Strictly query approved aggregate/diagnostic view under anon role (never telemetry_events).
  const client = createClient(supabaseUrl, anonKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await client
    .from("cell_diagnostics")
    .select(
      "diagnostic_id,coarse_cell_id,analysis_window_start,analysis_window_end,classification,classification_method,evidence_strength,prediction_confidence,supporting_evidence,observation_count,distinct_session_count,privacy_threshold_met,evidence_source,requires_verification",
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
): DiagnosticSummaryRecord[] {
  const eligible = records.filter(
    (r) => r.privacy_threshold_met && r.distinct_session_count >= MIN_SESSION_THRESHOLD,
  );
  const q = question.toLowerCase();

  const keywordMap: Array<[string, string]> = [
    ["dead zone", "coverage_dead_zone"],
    ["weak coverage", "coverage_dead_zone"],
    ["congestion", "congestion_like_degradation"],
    ["evening", "congestion_like_degradation"],
    ["handover", "handover_instability"],
    ["outage", "service_outage"],
    ["loss", "service_outage"],
    ["interference", "interference_suspected"],
    ["healthy", "healthy_coverage"],
  ];

  const matchedClasses = new Set<string>();
  for (const [kw, cls] of keywordMap) {
    if (q.includes(kw)) matchedClasses.add(cls);
  }

  // Check if user named a specific geohash cell present in eligible records
  const cellMatches = eligible.filter((r) => q.includes(r.coarse_cell_id.toLowerCase()));
  if (cellMatches.length > 0) {
    return cellMatches.slice(0, 5);
  }

  if (matchedClasses.size === 0) {
    return eligible.slice(0, 5);
  }
  const filtered = eligible.filter((r) => matchedClasses.has(r.classification));
  return filtered.slice(0, 5);
}

export function buildGroundedAnswer(
  question: string,
  records: DiagnosticSummaryRecord[],
): CopilotOutput {
  if (RESTRICTED_DATA_PATTERN.test(question)) {
    return {
      service_type: "rule_based_summary",
      refused: true,
      answer:
        "Refused: NetSense Evidence Copilot only accesses threshold-gated aggregate diagnostics (distinct_session_count >= 10) and cannot access raw telemetry, GPS coordinates, or device/session identifiers.",
      cited_cells: [],
      records: [],
      privacy_guardrail:
        "Restricted-data request blocked; telemetry_events and identifiers are never accessible.",
    };
  }

  const selected = selectRelevantRecords(question, records);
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

  const lines = selected.map((r) => {
    const sourceTag =
      r.evidence_source === "observed_aggregate" ? "Observed aggregate" : "Inferred estimate";
    const verifyTag = r.requires_verification ? "Requires field verification" : "Verified pattern";
    const topMetrics = r.supporting_evidence
      .slice(0, 2)
      .map((e) => `${sanitizeText(e.metric)}=${e.value ?? "null"}${e.unit ? ` ${sanitizeText(e.unit)}` : ""}`)
      .join(", ");
    return `- Cell ${r.coarse_cell_id} (${r.diagnostic_id}, ${r.analysis_window_start} to ${r.analysis_window_end}): ${r.classification} [${sourceTag}, strength=${r.evidence_strength}, model_conf=${r.prediction_confidence}, sessions=${r.distinct_session_count}, ${verifyTag}${topMetrics ? `, evidence: ${topMetrics}` : ""}].`;
  });

  const hasCongestionLike = selected.some(
    (r) => r.classification === "congestion_like_degradation",
  );
  const cautionNote = hasCongestionLike
    ? "\nNote: Handset observations alone cannot confirm tower utilization; congestion_like_degradation indicates performance deterioration with adequate signal and has alternative causes (backhaul limits, interference)."
    : "";

  return {
    service_type: "rule_based_summary",
    refused: false,
    answer: `Rule-based summary over ${selected.length} threshold-eligible diagnostic record(s):\n${lines.join("\n")}${cautionNote}`,
    cited_cells: selected.map((r) => r.coarse_cell_id),
    records: selected,
    privacy_guardrail:
      "Derived solely from privacy-filtered cell_diagnostics (distinct_session_count >= 10); raw telemetry and coordinates are never accessed.",
  };
}

export async function handleCopilotRequest(
  req: Request,
  fetchDiagnostics: FetchDiagnosticsFn = defaultFetchDiagnostics,
): Promise<Response> {
  if (req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405 });
  }

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return Response.json({ error: "Malformed JSON payload" }, { status: 400 });
  }

  const rawQuestion =
    typeof body === "object" &&
    body !== null &&
    typeof (body as Record<string, unknown>).question === "string"
      ? ((body as Record<string, unknown>).question as string)
      : "";

  const question = sanitizeText(rawQuestion);
  if (!question || question.length > 500) {
    return Response.json(
      { error: "'question' must be a non-empty string (max 500 chars)" },
      { status: 400 },
    );
  }

  const records = RESTRICTED_DATA_PATTERN.test(question)
    ? []
    : await fetchDiagnostics(question);
  const grounded = buildGroundedAnswer(question, records);
  return Response.json(grounded, { status: 200 });
}

if (import.meta.main) {
  Deno.serve((req: Request) => handleCopilotRequest(req));
}
