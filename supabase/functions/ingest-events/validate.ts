import * as Ajv2020Module from "npm:ajv@8.17.1/dist/2020.js";
import * as addFormatsModule from "npm:ajv-formats@3.0.1";

export const MAX_BATCH_SIZE = 100;
export const MAX_PAYLOAD_BYTES = 256 * 1024; // 256 KiB
export const DEFAULT_MAX_FUTURE_SKEW_MS = 15 * 60 * 1000; // 15 minutes
export const DEFAULT_MAX_STALE_AGE_MS = 7 * 24 * 60 * 60 * 1000; // 7 days

export interface RejectedEvent {
  index: number;
  event_id: string | null;
  reason: string;
}

export interface BatchValidationResult {
  validEvents: Record<string, unknown>[];
  duplicateCount: number;
  rejected: RejectedEvent[];
}

export interface ValidationOptions {
  now?: Date;
  maxFutureSkewMs?: number;
  maxStaleAgeMs?: number;
  maxBatchSize?: number;
}

export function createEventValidator(schema: Record<string, unknown>) {
  const Ajv2020 = (Ajv2020Module as unknown as {
    default: new (opts: Record<string, unknown>) => {
      compile: (s: Record<string, unknown>) => ((data: unknown) => boolean) & {
        errors?: Array<{ instancePath?: string; message?: string }> | null;
      };
    };
  }).default ?? (Ajv2020Module as unknown as new (opts: Record<string, unknown>) => never);
  const addFormats = (addFormatsModule as unknown as {
    default: (instance: unknown) => void;
  }).default;

  const ajv = new Ajv2020({ allErrors: true, strict: false });
  addFormats(ajv);
  const validate = ajv.compile(schema);

  return function validateEvent(event: unknown): { ok: boolean; reason?: string } {
    const valid = validate(event);
    if (!valid) {
      const first = validate.errors?.[0];
      const path = first?.instancePath ? `${first.instancePath} ` : "";
      return {
        ok: false,
        reason: `schema_validation_failed: ${path}${first?.message ?? "invalid payload"}`,
      };
    }
    return { ok: true };
  };
}

export function validateBatch(
  payload: unknown,
  schema: Record<string, unknown>,
  options: ValidationOptions = {},
): { error?: { status: number; message: string }; result?: BatchValidationResult } {
  if (typeof payload !== "object" || payload === null || Array.isArray(payload)) {
    return { error: { status: 400, message: "Request body must be a JSON object" } };
  }

  const envelope = payload as Record<string, unknown>;
  const extraKeys = Object.keys(envelope).filter((k) => k !== "events");
  if (extraKeys.length > 0) {
    return { error: { status: 400, message: `Unexpected envelope properties: ${extraKeys.join(", ")}` } };
  }

  if (!Array.isArray(envelope.events) || envelope.events.length === 0) {
    return { error: { status: 400, message: "'events' must be a non-empty array" } };
  }

  const maxBatchSize = options.maxBatchSize ?? MAX_BATCH_SIZE;
  if (envelope.events.length > maxBatchSize) {
    return {
      error: {
        status: 413,
        message: `Batch size ${envelope.events.length} exceeds maximum of ${maxBatchSize}`,
      },
    };
  }

  const nowMs = (options.now ?? new Date()).getTime();
  const maxFutureSkewMs = options.maxFutureSkewMs ?? DEFAULT_MAX_FUTURE_SKEW_MS;
  const maxStaleAgeMs = options.maxStaleAgeMs ?? DEFAULT_MAX_STALE_AGE_MS;

  const validateEvent = createEventValidator(schema);
  const seenIds = new Set<string>();
  const validEvents: Record<string, unknown>[] = [];
  const rejected: RejectedEvent[] = [];
  let duplicateCount = 0;

  for (let i = 0; i < envelope.events.length; i++) {
    const item = envelope.events[i];
    const maybeId =
      typeof item === "object" && item !== null && typeof (item as Record<string, unknown>).event_id === "string"
        ? ((item as Record<string, unknown>).event_id as string)
        : null;

    const schemaCheck = validateEvent(item);
    if (!schemaCheck.ok) {
      rejected.push({ index: i, event_id: maybeId, reason: schemaCheck.reason ?? "invalid_event" });
      continue;
    }

    const record = item as Record<string, unknown>;
    const eventId = record.event_id as string;
    const bucketMs = Date.parse(record.event_time_bucket as string);

    if (Number.isNaN(bucketMs)) {
      rejected.push({ index: i, event_id: eventId, reason: "invalid_event_time_bucket" });
      continue;
    }

    if (bucketMs > nowMs + maxFutureSkewMs) {
      rejected.push({ index: i, event_id: eventId, reason: "future_time_bucket_rejected" });
      continue;
    }

    if (nowMs - bucketMs > maxStaleAgeMs) {
      rejected.push({ index: i, event_id: eventId, reason: "stale_time_bucket_rejected" });
      continue;
    }

    if (seenIds.has(eventId)) {
      duplicateCount += 1;
      continue;
    }

    seenIds.add(eventId);
    validEvents.push(record);
  }

  return {
    result: {
      validEvents,
      duplicateCount,
      rejected,
    },
  };
}
