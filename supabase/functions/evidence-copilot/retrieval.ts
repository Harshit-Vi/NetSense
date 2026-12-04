import { RetrievalPlan } from "./intent.ts";
import { DiagnosticSummaryRecord } from "./index.ts";

export interface DerivedFact {
  type: "recurrence" | "strongest_evidence" | "period_comparison";
  statement: string;
  cell_id?: string;
  count?: number;
  total_windows?: number;
  diagnostic_ids: string[];
}

export interface FreshnessStatus {
  dataAsOf: string | null;
  isStale24h: boolean;
  excludedOlder7dCount: number;
}

export function buildDiagnosticsQueryParams(plan: RetrievalPlan): URLSearchParams {
  const params = new URLSearchParams();
  params.set(
    "select",
    "diagnostic_id,coarse_cell_id,analysis_window_start,analysis_window_end,classification,classification_method,evidence_strength,prediction_confidence,supporting_evidence,alternative_explanations,observation_count,distinct_session_count,privacy_threshold_met,evidence_source,model_version,requires_verification,generated_at",
  );
  params.set("privacy_threshold_met", "eq.true");
  params.set("distinct_session_count", "gte.10");

  if (plan.cells.length === 1) {
    const c = plan.cells[0];
    if (c.length < 7) {
      params.set("coarse_cell_id", `like.${c}*`);
    } else {
      params.set("coarse_cell_id", `eq.${c}`);
    }
  } else if (plan.cells.length > 1) {
    params.set("coarse_cell_id", `in.(${plan.cells.join(",")})`);
  }

  if (plan.classes.length > 0) {
    params.set("classification", `in.(${plan.classes.join(",")})`);
  }
  if (plan.windowStartGte) {
    params.append("analysis_window_start", `gte.${plan.windowStartGte}`);
  }
  if (plan.windowEndLte) {
    params.append("analysis_window_end", `lte.${plan.windowEndLte}`);
  }
  if (plan.requiresVerificationOnly) {
    params.set("requires_verification", "eq.true");
  }
  params.set("order", plan.orderBy);
  params.set("limit", String(Math.min(plan.limit, 10)));
  return params;
}

export function buildStatsQueryParams(plan: RetrievalPlan): URLSearchParams {
  const params = new URLSearchParams();
  params.set(
    "select",
    "coarse_cell_id,geohash_precision,window_start,window_end,network_type,observation_count,distinct_session_count,rsrp_median,sinr_median,signal_failure_ratio,download_speed_median_mbps,latency_median_ms,updated_at",
  );
  params.set("distinct_session_count", "gte.10");
  params.set("observation_count", "gte.15");
  if (plan.cells.length === 1) {
    params.set("coarse_cell_id", plan.cells[0].length < 7 ? `like.${plan.cells[0]}*` : `eq.${plan.cells[0]}`);
  } else if (plan.cells.length > 1) {
    params.set("coarse_cell_id", `in.(${plan.cells.join(",")})`);
  }
  if (plan.windowStartGte) params.append("window_start", `gte.${plan.windowStartGte}`);
  if (plan.windowEndLte) params.append("window_end", `lte.${plan.windowEndLte}`);
  params.set("order", "window_start.desc");
  params.set("limit", String(Math.min(plan.limit, 10)));
  return params;
}

function matchesTimeOfDay(
  windowStartIso: string,
  timeOfDay: RetrievalPlan["timeOfDay"],
  offsetHours: number,
): boolean {
  if (!timeOfDay) return true;
  const ms = Date.parse(windowStartIso);
  if (!Number.isFinite(ms)) return false;
  const localHour = ((new Date(ms + offsetHours * 3_600_000).getUTCHours()) % 24 + 24) % 24;
  if (timeOfDay === "morning") return localHour >= 6 && localHour < 12;
  if (timeOfDay === "evening") return localHour >= 17 && localHour < 22;
  return localHour >= 22 || localHour < 6;
}

export function applyRetrievalPlanLocal(
  plan: RetrievalPlan,
  records: DiagnosticSummaryRecord[],
): DiagnosticSummaryRecord[] {
  if (plan.comparisonPlans) {
    const left = applyRetrievalPlanLocal(plan.comparisonPlans[0], records);
    const right = applyRetrievalPlanLocal(plan.comparisonPlans[1], records);
    const merged = new Map<string, DiagnosticSummaryRecord>();
    for (const r of [...left, ...right]) merged.set(r.diagnostic_id, r);
    return Array.from(merged.values()).slice(0, 10);
  }

  let filtered = records.filter((r) => r.privacy_threshold_met && r.distinct_session_count >= 10);

  if (plan.cells.length > 0) {
    filtered = filtered.filter((r) =>
      plan.cells.some((c) => (c.length < 7 ? r.coarse_cell_id.startsWith(c) : r.coarse_cell_id === c)),
    );
  }
  if (plan.classes.length > 0) {
    const classSet = new Set(plan.classes);
    filtered = filtered.filter((r) => classSet.has(r.classification));
  }
  if (plan.windowStartGte) {
    const minMs = Date.parse(plan.windowStartGte);
    filtered = filtered.filter((r) => Date.parse(r.analysis_window_start) >= minMs);
  }
  if (plan.windowEndLte) {
    const maxMs = Date.parse(plan.windowEndLte);
    filtered = filtered.filter((r) => Date.parse(r.analysis_window_end) <= maxMs);
  }
  if (plan.requiresVerificationOnly) {
    filtered = filtered.filter((r) => r.requires_verification);
  }
  if (plan.timeOfDay) {
    filtered = filtered.filter((r) =>
      matchesTimeOfDay(r.analysis_window_start, plan.timeOfDay, plan.localUtcOffsetHours),
    );
  }

  filtered.sort((a, b) => {
    if (plan.orderBy === "prediction_confidence.desc") {
      return b.prediction_confidence - a.prediction_confidence;
    }
    if (plan.orderBy === "observation_count.desc") {
      return b.observation_count - a.observation_count;
    }
    const ga = a.generated_at ? Date.parse(a.generated_at) : Date.parse(a.analysis_window_end);
    const gb = b.generated_at ? Date.parse(b.generated_at) : Date.parse(b.analysis_window_end);
    return gb - ga;
  });

  return filtered.slice(0, Math.min(plan.limit, 10));
}

export function computeDerivedFacts(records: DiagnosticSummaryRecord[]): DerivedFact[] {
  if (records.length === 0) return [];
  const facts: DerivedFact[] = [];

  const byCell = new Map<string, DiagnosticSummaryRecord[]>();
  for (const r of records) {
    const list = byCell.get(r.coarse_cell_id) ?? [];
    list.push(r);
    byCell.set(r.coarse_cell_id, list);
  }
  for (const [cell, list] of byCell.entries()) {
    const counts = new Map<string, number>();
    for (const r of list) {
      counts.set(r.classification, (counts.get(r.classification) ?? 0) + 1);
    }
    const sorted = Array.from(counts.entries()).sort((a, b) => b[1] - a[1]);
    if (sorted.length > 0 && list.length >= 2) {
      const [cls, n] = sorted[0];
      facts.push({
        type: "recurrence",
        cell_id: cell,
        count: n,
        total_windows: list.length,
        statement: `Cell ${cell} showed ${cls} in ${n} of ${list.length} retrieved window(s).`,
        diagnostic_ids: list.filter((r) => r.classification === cls).map((r) => r.diagnostic_id),
      });
    }
  }

  const strongest = [...records].sort((a, b) => b.prediction_confidence - a.prediction_confidence)[0];
  facts.push({
    type: "strongest_evidence",
    cell_id: strongest.coarse_cell_id,
    statement: `Strongest retrieved confidence is ${strongest.prediction_confidence} (${strongest.evidence_strength}) for cell ${strongest.coarse_cell_id} (${strongest.diagnostic_id}).`,
    diagnostic_ids: [strongest.diagnostic_id],
  });

  return facts;
}

export function applyFreshnessPolicy(
  records: DiagnosticSummaryRecord[],
  explicitHistoricalPeriod: boolean,
  nowIso = new Date().toISOString(),
): { fresh: DiagnosticSummaryRecord[]; freshness: FreshnessStatus } {
  const nowMs = Date.parse(nowIso);
  const sevenDaysMs = 7 * 86_400_000;
  const twentyFourHoursMs = 24 * 3_600_000;

  let excludedOlder7dCount = 0;
  const fresh = records.filter((r) => {
    if (explicitHistoricalPeriod) return true;
    const ts = Date.parse(r.generated_at ?? r.analysis_window_end);
    if (Number.isFinite(ts) && nowMs - ts > sevenDaysMs) {
      excludedOlder7dCount += 1;
      return false;
    }
    return true;
  });

  const timestamps = fresh
    .map((r) => Date.parse(r.generated_at ?? r.analysis_window_end))
    .filter((n) => Number.isFinite(n));
  const latestMs = timestamps.length > 0 ? Math.max(...timestamps) : null;
  const dataAsOf = latestMs !== null ? new Date(latestMs).toISOString().replace(".000Z", "Z") : null;
  const isStale24h = latestMs !== null && nowMs - latestMs > twentyFourHoursMs;

  return {
    fresh,
    freshness: {
      dataAsOf,
      isStale24h,
      excludedOlder7dCount,
    },
  };
}
