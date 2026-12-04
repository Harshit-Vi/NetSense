export interface RetrievalPlan {
  cells: string[];
  classes: string[];
  windowStartGte?: string;
  windowEndLte?: string;
  timeOfDay?: "morning" | "evening" | "night";
  localUtcOffsetHours: number;
  orderBy: "generated_at.desc" | "prediction_confidence.desc" | "observation_count.desc";
  requiresVerificationOnly: boolean;
  limit: number;
  keywordMatched: boolean;
  explicitHistoricalPeriod: boolean;
  comparisonPlans?: [RetrievalPlan, RetrievalPlan];
}

const ENGLISH_GEOHASH_LOOKALIKES = new Set([
  "which", "cells", "shows", "where", "there", "these", "those", "every", "worst",
  "fresh", "needs", "proof", "users", "serve", "speed", "power", "drops", "study",
  "trend", "query", "under", "never", "score", "check", "three", "seven", "weeks",
  "tower", "crowd", "rural", "urban", "month", "today", "night", "state", "count",
  "first", "after", "since", "until", "about", "other", "mixed", "field", "known",
]);

const CLASS_SYNONYMS: Array<{ pattern: RegExp; classification: string }> = [
  { pattern: /\b(dead\s*zone|weak\s*coverage|poor\s*coverage|weak\s*signal|rsrp)\b/i, classification: "coverage_dead_zone" },
  { pattern: /\b(congestion|congested|slow\s*speed|throughput|backhaul|bottleneck)\b/i, classification: "congestion_like_degradation" },
  { pattern: /\b(handover|handoff|flapping|transition)\b/i, classification: "handover_instability" },
  { pattern: /\b(outage|no\s*service|network\s*loss|disconnect|offline)\b/i, classification: "service_outage" },
  { pattern: /\b(interference|sinr|noise)\b/i, classification: "interference_suspected" },
  { pattern: /\b(healthy|good\s*coverage|normal)\b/i, classification: "healthy_coverage" },
  { pattern: /\b(unclassified|insufficient|mixed|uncertain|abstain)\b/i, classification: "unclassified_degradation" },
];

export function extractCellIds(question: string): string[] {
  const found = new Set<string>();
  const explicitCellRegex = /\b(?:cell|geohash|in|at|for)\s+([0-9b-hjkmnp-z]{5,7})\b/gi;
  let m: RegExpExecArray | null;
  while ((m = explicitCellRegex.exec(question)) !== null) {
    const candidate = m[1].toLowerCase();
    if (!ENGLISH_GEOHASH_LOOKALIKES.has(candidate)) {
      found.add(candidate);
    }
  }
  const tokenRegex = /\b([0-9b-hjkmnp-z]{5,7})\b/gi;
  while ((m = tokenRegex.exec(question)) !== null) {
    const candidate = m[1].toLowerCase();
    if (/[0-9]/.test(candidate) && !ENGLISH_GEOHASH_LOOKALIKES.has(candidate)) {
      found.add(candidate);
    }
  }
  return Array.from(found);
}

export function parseIntent(
  question: string,
  nowIso = new Date().toISOString(),
  localUtcOffsetHours = 5.5,
): RetrievalPlan {
  const cells = extractCellIds(question);
  const classes: string[] = [];
  for (const { pattern, classification } of CLASS_SYNONYMS) {
    if (pattern.test(question) && !classes.includes(classification)) {
      classes.push(classification);
    }
  }

  const nowMs = Date.parse(nowIso);
  let windowStartGte: string | undefined;
  let windowEndLte: string | undefined;
  let explicitHistoricalPeriod = false;

  const isoDates = question.match(/\b\d{4}-\d{2}-\d{2}\b/g) ?? [];
  if (isoDates.length >= 2) {
    windowStartGte = `${isoDates[0]}T00:00:00Z`;
    windowEndLte = `${isoDates[1]}T23:59:59Z`;
    explicitHistoricalPeriod = true;
  } else if (isoDates.length === 1) {
    windowStartGte = `${isoDates[0]}T00:00:00Z`;
    windowEndLte = `${isoDates[0]}T23:59:59Z`;
    explicitHistoricalPeriod = true;
  } else if (/\btoday\b/i.test(question)) {
    const day = new Date(nowMs).toISOString().slice(0, 10);
    windowStartGte = `${day}T00:00:00Z`;
  } else if (/\byesterday\b/i.test(question)) {
    const yest = new Date(nowMs - 86_400_000).toISOString().slice(0, 10);
    windowStartGte = `${yest}T00:00:00Z`;
    windowEndLte = `${yest}T23:59:59Z`;
  } else if (/\blast\s*24\s*h|\b24\s*hours?\b/i.test(question)) {
    windowStartGte = new Date(nowMs - 86_400_000).toISOString();
  } else if (/\blast\s*7\s*d|\blast\s*week\b/i.test(question)) {
    windowStartGte = new Date(nowMs - 7 * 86_400_000).toISOString();
    explicitHistoricalPeriod = true;
  }

  let timeOfDay: "morning" | "evening" | "night" | undefined;
  if (/\bevening\b/i.test(question)) timeOfDay = "evening";
  else if (/\bnight\b/i.test(question)) timeOfDay = "night";
  else if (/\bmorning\b/i.test(question)) timeOfDay = "morning";

  let orderBy: RetrievalPlan["orderBy"] = "generated_at.desc";
  if (/\b(strongest|highest\s*confidence|most\s*confident)\b/i.test(question)) {
    orderBy = "prediction_confidence.desc";
  } else if (/\b(most\s*observed|largest|recurring|repeated)\b/i.test(question)) {
    orderBy = "observation_count.desc";
  }

  const requiresVerificationOnly = /\bneeds?\s*verification\b/i.test(question);
  const topMatch = question.match(/\btop\s*(\d{1,2})\b/i);
  const limit = topMatch ? Math.min(Math.max(Number(topMatch[1]), 1), 10) : 10;

  const basePlan: RetrievalPlan = {
    cells,
    classes,
    windowStartGte,
    windowEndLte,
    timeOfDay,
    localUtcOffsetHours,
    orderBy,
    requiresVerificationOnly,
    limit,
    keywordMatched: cells.length > 0 || classes.length > 0 || requiresVerificationOnly || timeOfDay !== undefined,
    explicitHistoricalPeriod,
  };

  if (/\b(compare|difference\s+between|versus|vs\.?)\b/i.test(question) && isoDates.length >= 2) {
    const p1: RetrievalPlan = {
      ...basePlan,
      windowStartGte: `${isoDates[0]}T00:00:00Z`,
      windowEndLte: `${isoDates[0]}T23:59:59Z`,
      explicitHistoricalPeriod: true,
    };
    const p2: RetrievalPlan = {
      ...basePlan,
      windowStartGte: `${isoDates[1]}T00:00:00Z`,
      windowEndLte: `${isoDates[1]}T23:59:59Z`,
      explicitHistoricalPeriod: true,
    };
    basePlan.comparisonPlans = [p1, p2];
  }

  return basePlan;
}
