import type { ConnectivityCellSummary } from "../types";

export interface PrefixSnapshot {
  prefix: string;
  savedAt: string;
  cells: ConnectivityCellSummary[];
}

const SNAPSHOT_PREFIX = "netsense_snapshot_v1_";
export const MAX_SNAPSHOT_AGE_MS = 7 * 24 * 60 * 60 * 1000;

/**
 * D4 / D5 / OD-1 / OD-5: Per-prefix wholesale replacement snapshot cache.
 * Every successful live fetch overwrites the prefix key so retracted cells disappear,
 * and snapshots older than 7 days are rejected.
 */
export function savePrefixSnapshot(
  prefix: string,
  cells: ConnectivityCellSummary[],
  savedAt: string = new Date().toISOString(),
  storage: Pick<Storage, "setItem"> | null = typeof localStorage !== "undefined" ? localStorage : null,
): void {
  if (!storage) return;
  try {
    const payload: PrefixSnapshot = { prefix, savedAt, cells };
    storage.setItem(`${SNAPSHOT_PREFIX}${prefix}`, JSON.stringify(payload));
  } catch {
    // Ignore storage quota errors
  }
}

export function loadPrefixSnapshot(
  prefix: string,
  storage: Pick<Storage, "getItem"> | null = typeof localStorage !== "undefined" ? localStorage : null,
  nowMs: number = Date.now(),
): PrefixSnapshot | null {
  if (!storage) return null;
  try {
    const raw = storage.getItem(`${SNAPSHOT_PREFIX}${prefix}`);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<PrefixSnapshot>;
    if (!parsed || typeof parsed.prefix !== "string" || !Array.isArray(parsed.cells)) return null;
    const savedAt = typeof parsed.savedAt === "string" ? parsed.savedAt : "";
    const savedMs = Date.parse(savedAt);
    if (Number.isNaN(savedMs) || nowMs - savedMs > MAX_SNAPSHOT_AGE_MS) {
      return null;
    }
    return {
      prefix: parsed.prefix,
      savedAt,
      cells: parsed.cells as ConnectivityCellSummary[],
    };
  } catch {
    return null;
  }
}
