import { selectKnowledgeCards } from "./knowledge.ts";
import { parseIntent, RetrievalPlan } from "./intent.ts";
import {
  CircuitBreaker,
  DailyTokenBudget,
  LlmClient,
  buildRagPrompt,
  validateLlmOutput,
} from "./llm.ts";
import {
  DerivedFact,
  applyFreshnessPolicy,
  applyRetrievalPlanLocal,
  buildDiagnosticsQueryParams,
  computeDerivedFacts,
} from "./retrieval.ts";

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
  generated_at?: string;
}

export interface CopilotOutput {
  service_type: "rule_based_summary" | "rag_summary";
  refused: boolean;
  answer: string;
  narrative?: string;
  cited_cells: string[];
  records: DiagnosticSummaryRecord[];
  evidence: DiagnosticSummaryRecord[];
  citations: string[];
  grounding: {
    status: "validated" | "fallback";
    checks: string[];
    reason?: string;
  };
  model: { provider: string; name: string } | null;
  retrieval: {
    filters: RetrievalPlan;
    retrieved_count: number;
  };
  derived_facts: DerivedFact[];
  data_as_of: string | null;
  stale_warning: boolean;
  privacy_guardrail: string;
}

export interface CopilotOptions {
  allowedOrigins?: string[];
  mode?: "rule_based" | "rag";
  llmClient?: LlmClient | null;
  circuitBreaker?: CircuitBreaker;
  tokenBudget?: DailyTokenBudget;
  nowIso?: string;
  timeoutMs?: number;
  recheckDiagnostics?: (ids: string[]) => Promise<Set<string>>;
}

export type FetchDiagnosticsFn = (
  question: string,
  plan?: RetrievalPlan,
) => Promise<DiagnosticSummaryRecord[]>;

const MIN_SESSION_THRESHOLD = 10;

// Best-effort per-isolate rate limiter by Origin (document gateway rate limit for production).
const COPILOT_RATE_WINDOW_MS = 60_000;
const COPILOT_LIMIT_PER_ORIGIN = 30;
const originBuckets = new Map<string, { windowStartMs: number; count: number }>();

export function checkOriginRateLimit(
  originKey: string,
  nowMs = Date.now(),
  limit = COPILOT_LIMIT_PER_ORIGIN,
): boolean {
  const key = originKey || "default";
  const bucket = originBuckets.get(key);
  if (!bucket || nowMs - bucket.windowStartMs >= COPILOT_RATE_WINDOW_MS) {
    originBuckets.set(key, { windowStartMs: nowMs, count: 1 });
    return true;
  }
  bucket.count += 1;
  return bucket.count <= limit;
}

export function resetCopilotRateLimiterForTests(): void {
  originBuckets.clear();
}

const defaultCircuitBreaker = new CircuitBreaker(3, 60_000);
const defaultTokenBudget = new DailyTokenBudget(
  Number(Deno.env.get("COPILOT_DAILY_TOKEN_CAP") ?? "100000"),
);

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
  /(raw\s*(telemetry|gps|coordinates|events|data)|telemetry_events|device_session_id|session\s*id|user\s*id|phone\s*(number|id)|imei|imsi|android_id|latitude|longitude|\blat\s*[/,]\s*lon|\bgps\b|\bip\s*address\b|\bexact\s+location|\bhome\s+location|where\s+do\s+people\s+live|who\s+is\s+at|track\s+(user|people|person)|individual\s+(user|device|contributor))/i;

function normalizeQuestion(value: string): string {
  return value
    .normalize("NFKC")
    // deno-lint-ignore no-control-regex -- intentional zero-width & control-char strip before privacy regex
    .replace(/[\u200B-\u200D\uFEFF\u0000-\u001F\u007F]/g, "")
    .trim();
}

function sanitizeText(value: string): string {
  return value
    .normalize("NFKC")
    // deno-lint-ignore no-control-regex -- intentional zero-width & control-char strip before output
    .replace(/[\u200B-\u200D\uFEFF\u0000-\u001F\u007F]/g, " ")
    .trim();
}

export function isValidDbRecord(r: DiagnosticSummaryRecord): boolean {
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

async function fetchPlanFromView(
  supabaseUrl: string,
  anonKey: string,
  plan: RetrievalPlan,
): Promise<DiagnosticSummaryRecord[]> {
  const params = buildDiagnosticsQueryParams(plan);
  const url = `${supabaseUrl.replace(/\/+$/, "")}/rest/v1/copilot_diagnostics_v?${params.toString()}`;
  const resp = await fetch(url, {
    headers: {
      apikey: anonKey,
      Authorization: `Bearer ${anonKey}`,
      Accept: "application/json",
    },
  });
  if (!resp.ok) {
    throw new Error(`Retrieval HTTP ${resp.status}`);
  }
  return (await resp.json()) as DiagnosticSummaryRecord[];
}

export async function defaultFetchDiagnostics(
  question: string,
  plan?: RetrievalPlan,
): Promise<DiagnosticSummaryRecord[]> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !anonKey) {
    return [];
  }
  const activePlan = plan ?? parseIntent(question);
  if (activePlan.comparisonPlans) {
    const [left, right] = await Promise.all([
      fetchPlanFromView(supabaseUrl, anonKey, activePlan.comparisonPlans[0]),
      fetchPlanFromView(supabaseUrl, anonKey, activePlan.comparisonPlans[1]),
    ]);
    const byId = new Map<string, DiagnosticSummaryRecord>();
    for (const r of [...left, ...right]) byId.set(r.diagnostic_id, r);
    return Array.from(byId.values()).slice(0, 10);
  }
  return await fetchPlanFromView(supabaseUrl, anonKey, activePlan);
}

function buildEvidenceLines(selected: DiagnosticSummaryRecord[]): {
  lines: string[];
  conflictNote: string;
  cautionNote: string;
} {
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

  const conflictNote = hasConflicts
    ? "\nConflicting evidence: Multiple classifications exist for the same cell and window; treat conclusions as uncertain."
    : "";
  const hasCongestionLike = selected.some(
    (r) => r.classification === "congestion_like_degradation",
  );
  const cautionNote = hasCongestionLike
    ? "\nNote: Handset observations alone cannot confirm tower utilization; congestion_like_degradation indicates performance deterioration with adequate signal and has alternative causes."
    : "";

  return { lines, conflictNote, cautionNote };
}

export function buildGroundedAnswer(
  rawQuestion: string,
  records: DiagnosticSummaryRecord[],
  nowIso = new Date().toISOString(),
  fallbackReason?: string,
): CopilotOutput {
  const question = normalizeQuestion(rawQuestion);
  const plan = parseIntent(question, nowIso);

  if (RESTRICTED_DATA_PATTERN.test(question)) {
    return {
      service_type: "rule_based_summary",
      refused: true,
      answer:
        "Refused: NetSense Evidence Copilot only accesses threshold-gated aggregate diagnostics (distinct_session_count >= 10) and cannot access raw telemetry, GPS coordinates, IP addresses, or device/session identifiers.",
      cited_cells: [],
      records: [],
      evidence: [],
      citations: [],
      grounding: { status: "validated", checks: ["restricted_data_guard"] },
      model: null,
      retrieval: { filters: plan, retrieved_count: 0 },
      derived_facts: [],
      data_as_of: null,
      stale_warning: false,
      privacy_guardrail:
        "Restricted-data request blocked; telemetry_events and identifiers are never accessible.",
    };
  }

  const eligible = records.filter(isValidDbRecord);
  const planned = applyRetrievalPlanLocal(plan, eligible);
  const { fresh, freshness } = applyFreshnessPolicy(
    planned,
    plan.explicitHistoricalPeriod,
    nowIso,
  );
  const derivedFacts = computeDerivedFacts(fresh);

  if (fresh.length === 0) {
    return {
      service_type: "rule_based_summary",
      refused: false,
      answer:
        freshness.excludedOlder7dCount > 0
          ? "Insufficient fresh evidence: Matching diagnostic records were older than 7 days and excluded by the freshness policy."
          : "Insufficient evidence: No threshold-eligible diagnostic records (distinct_session_count >= 10) matched your query. Under-threshold or unverified cells are not fabricated or released.",
      cited_cells: [],
      records: [],
      evidence: [],
      citations: [],
      grounding: {
        status: fallbackReason ? "fallback" : "validated",
        checks: ["threshold_gate", "freshness_policy"],
        reason: fallbackReason,
      },
      model: null,
      retrieval: { filters: plan, retrieved_count: 0 },
      derived_facts: [],
      data_as_of: freshness.dataAsOf,
      stale_warning: freshness.isStale24h,
      privacy_guardrail: "Only threshold-gated aggregate diagnostics are accessible.",
    };
  }

  const { lines, conflictNote, cautionNote } = buildEvidenceLines(fresh);
  const header = plan.keywordMatched
    ? `Rule-based summary (not an LLM) over ${fresh.length} threshold-eligible record(s):`
    : `No specific category keyword matched; showing ${fresh.length} most recent threshold-eligible record(s):`;
  const staleNote = freshness.isStale24h
    ? `\nStale data notice: Latest retrieved evidence is older than 24 hours (data_as_of=${freshness.dataAsOf}).`
    : "";

  return {
    service_type: "rule_based_summary",
    refused: false,
    answer: `${header}\n${lines.join("\n")}${conflictNote}${cautionNote}${staleNote}`,
    cited_cells: Array.from(new Set(fresh.map((r) => r.coarse_cell_id))),
    records: fresh,
    evidence: fresh,
    citations: fresh.map((r) => r.diagnostic_id),
    grounding: {
      status: fallbackReason ? "fallback" : "validated",
      checks: ["threshold_gate", "retrieval_plan", "freshness_policy"],
      reason: fallbackReason,
    },
    model: null,
    retrieval: { filters: plan, retrieved_count: fresh.length },
    derived_facts: derivedFacts,
    data_as_of: freshness.dataAsOf,
    stale_warning: freshness.isStale24h,
    privacy_guardrail:
      "Derived solely from privacy-filtered copilot_diagnostics_v (distinct_session_count >= 10); raw telemetry and coordinates are never accessed.",
  };
}

function logCopilotMetadata(meta: Record<string, unknown>): void {
  console.info(JSON.stringify({ event: "copilot_request", ...meta }));
}

export async function runCopilotPipeline(
  rawQuestion: string,
  fetchDiagnostics: FetchDiagnosticsFn,
  options: CopilotOptions = {},
): Promise<CopilotOutput> {
  const startedMs = Date.now();
  const nowIso = options.nowIso ?? new Date().toISOString();
  const question = normalizeQuestion(rawQuestion);
  const mode = options.mode ?? (Deno.env.get("COPILOT_MODE") === "rag" ? "rag" : "rule_based");
  const plan = parseIntent(question, nowIso);

  if (RESTRICTED_DATA_PATTERN.test(question)) {
    const refused = buildGroundedAnswer(question, [], nowIso);
    logCopilotMetadata({
      mode,
      service_type: refused.service_type,
      grounding_status: refused.grounding.status,
      reason: "restricted_data",
      retrieved_count: 0,
      latency_ms: Date.now() - startedMs,
    });
    return refused;
  }

  let rawRecords: DiagnosticSummaryRecord[];
  try {
    rawRecords = await fetchDiagnostics(question, plan);
  } catch {
    const safeFallback = buildGroundedAnswer(question, [], nowIso, "retrieval_failed");
    logCopilotMetadata({
      mode,
      service_type: safeFallback.service_type,
      grounding_status: "fallback",
      reason: "retrieval_failed",
      retrieved_count: 0,
      latency_ms: Date.now() - startedMs,
    });
    return safeFallback;
  }

  const ruleResult = buildGroundedAnswer(question, rawRecords, nowIso);
  if (mode !== "rag" || !options.llmClient || ruleResult.records.length === 0) {
    logCopilotMetadata({
      mode,
      service_type: ruleResult.service_type,
      grounding_status: ruleResult.grounding.status,
      retrieved_count: ruleResult.records.length,
      latency_ms: Date.now() - startedMs,
    });
    return ruleResult;
  }

  const breaker = options.circuitBreaker ?? defaultCircuitBreaker;
  const budget = options.tokenBudget ?? defaultTokenBudget;
  if (breaker.isOpen()) {
    const fb = buildGroundedAnswer(question, rawRecords, nowIso, "circuit_breaker_open");
    logCopilotMetadata({ mode, service_type: fb.service_type, grounding_status: "fallback", reason: "circuit_breaker_open", retrieved_count: fb.records.length, latency_ms: Date.now() - startedMs });
    return fb;
  }
  if (!budget.canSpend(nowIso)) {
    const fb = buildGroundedAnswer(question, rawRecords, nowIso, "token_budget_exceeded");
    logCopilotMetadata({ mode, service_type: fb.service_type, grounding_status: "fallback", reason: "token_budget_exceeded", retrieved_count: fb.records.length, latency_ms: Date.now() - startedMs });
    return fb;
  }

  const cards = selectKnowledgeCards(ruleResult.records.map((r) => r.classification));
  const prompt = buildRagPrompt(question, ruleResult.records, ruleResult.derived_facts, cards);
  const timeoutMs = Math.min(options.timeoutMs ?? 10_000, 10_000);

  let llmResp = null;
  let lastErrReason = "llm_error";
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      const timerPromise = new Promise<never>((_, reject) =>
        setTimeout(() => reject(new Error("timeout")), timeoutMs),
      );
      llmResp = await Promise.race([
        options.llmClient.generate({
          system: prompt.system,
          user: prompt.user,
          maxTokens: 500,
          temperature: 0,
          timeoutMs,
        }),
        timerPromise,
      ]);
      break;
    } catch (err) {
      lastErrReason = err instanceof Error && err.message === "timeout" ? "llm_timeout" : "llm_provider_error";
    }
  }

  if (!llmResp) {
    breaker.recordFailure();
    const fb = buildGroundedAnswer(question, rawRecords, nowIso, lastErrReason);
    logCopilotMetadata({ mode, service_type: fb.service_type, grounding_status: "fallback", reason: lastErrReason, retrieved_count: fb.records.length, latency_ms: Date.now() - startedMs });
    return fb;
  }

  budget.record(llmResp.usage.promptTokens + llmResp.usage.completionTokens, nowIso);
  const validation = validateLlmOutput(
    llmResp.text,
    ruleResult.records,
    ruleResult.derived_facts,
    plan,
  );
  if (!validation.ok || !validation.parsed) {
    breaker.recordFailure();
    const fb = buildGroundedAnswer(question, rawRecords, nowIso, validation.reason ?? "validation_failed");
    logCopilotMetadata({
      mode,
      service_type: fb.service_type,
      grounding_status: "fallback",
      reason: validation.reason,
      retrieved_count: fb.records.length,
      prompt_tokens: llmResp.usage.promptTokens,
      completion_tokens: llmResp.usage.completionTokens,
      latency_ms: Date.now() - startedMs,
    });
    return fb;
  }

  // WP15.A: re-check against retraction race before returning
  if (options.recheckDiagnostics) {
    const activeIds = await options.recheckDiagnostics(ruleResult.citations);
    if (ruleResult.citations.some((id) => !activeIds.has(id))) {
      const fb = buildGroundedAnswer(question, [], nowIso, "retracted_during_generation");
      logCopilotMetadata({ mode, service_type: fb.service_type, grounding_status: "fallback", reason: "retracted_during_generation", retrieved_count: 0, latency_ms: Date.now() - startedMs });
      return fb;
    }
  }

  breaker.recordSuccess();
  const parsed = validation.parsed;
  const narrativeLines = [
    parsed.summary,
    ...parsed.findings.map((f) => `- ${f.statement} [${f.citations.join(", ")}]`),
    parsed.uncertainty ? `Uncertainty: ${parsed.uncertainty}` : "",
  ].filter(Boolean);
  const narrative = narrativeLines.join("\n");
  const { lines, conflictNote, cautionNote } = buildEvidenceLines(ruleResult.records);
  const staleNote = ruleResult.stale_warning
    ? `\nStale data notice: Latest retrieved evidence is older than 24 hours (data_as_of=${ruleResult.data_as_of}).`
    : "";

  const composedAnswer = `${narrative}\n\nServer-verified evidence table:\n${lines.join("\n")}${conflictNote}${cautionNote}${staleNote}`;
  const allCitations = Array.from(new Set(parsed.findings.flatMap((f) => f.citations)));

  logCopilotMetadata({
    mode,
    service_type: "rag_summary",
    grounding_status: "validated",
    retrieved_count: ruleResult.records.length,
    prompt_tokens: llmResp.usage.promptTokens,
    completion_tokens: llmResp.usage.completionTokens,
    latency_ms: Date.now() - startedMs,
  });

  return {
    ...ruleResult,
    service_type: "rag_summary",
    narrative,
    answer: composedAnswer,
    citations: allCitations,
    grounding: {
      status: "validated",
      checks: validation.checks,
    },
    model: llmResp.model,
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
  const corsHeaders = {
    ...getCorsHeaders(req, allowedOrigins),
    "Cache-Control": "no-store",
  };

  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405, headers: corsHeaders });
  }

  const originKey = req.headers.get("origin") ?? "no-origin";
  if (!checkOriginRateLimit(originKey)) {
    return Response.json(
      { error: "Rate limit exceeded" },
      { status: 429, headers: { ...corsHeaders, "Retry-After": "60" } },
    );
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

  const result = await runCopilotPipeline(question, fetchDiagnostics, options);
  return Response.json(result, { status: 200, headers: corsHeaders });
}

if (import.meta.main) {
  Deno.serve((req: Request) => handleCopilotRequest(req));
}
