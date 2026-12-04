import { createClient } from "@supabase/supabase-js";
import schema from "../../../schemas/telemetry_event.schema.json" with { type: "json" };
import { MAX_PAYLOAD_BYTES, validateBatch } from "./validate.ts";

// Best-effort ephemeral in-memory rate-limit window (never persisted, no IP logging).
const RATE_WINDOW_MS = 60_000;
const RATE_LIMIT_PER_WINDOW = 60;
let windowStartMs = Date.now();
let requestsInWindow = 0;

function checkRateLimit(): boolean {
  const now = Date.now();
  if (now - windowStartMs >= RATE_WINDOW_MS) {
    windowStartMs = now;
    requestsInWindow = 0;
  }
  requestsInWindow += 1;
  return requestsInWindow <= RATE_LIMIT_PER_WINDOW;
}

// Vetted count-only observability helper (counts and HTTP status only; no client headers or payloads).
function logMetric(
  event: string,
  counts: { accepted?: number; rejected?: number; duplicates?: number; status: number },
): void {
  console.info(JSON.stringify({ event, ...counts }));
}

export type PersistEventsFn = (
  events: Record<string, unknown>[],
) => Promise<{ insertedCount: number; error?: "config_missing" | "db_transient_error" }>;

async function defaultPersistEvents(
  events: Record<string, unknown>[],
): Promise<{ insertedCount: number; error?: "config_missing" | "db_transient_error" }> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    return { insertedCount: 0, error: "config_missing" };
  }

  const client = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await client
    .from("telemetry_events")
    .upsert(events, { onConflict: "event_id", ignoreDuplicates: true })
    .select("event_id");

  if (error) {
    return { insertedCount: 0, error: "db_transient_error" };
  }
  return { insertedCount: data?.length ?? 0 };
}

async function readBodyWithinLimit(
  req: Request,
  maxBytes: number,
): Promise<{ text?: string; tooLarge: boolean }> {
  const contentLengthHeader = req.headers.get("content-length");
  if (contentLengthHeader !== null) {
    const declared = Number(contentLengthHeader);
    if (Number.isFinite(declared) && declared > maxBytes) {
      await req.body?.cancel();
      return { tooLarge: true };
    }
  }

  if (!req.body) {
    return { text: "", tooLarge: false };
  }

  const reader = req.body.getReader();
  const chunks: Uint8Array[] = [];
  let totalBytes = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    if (value) {
      totalBytes += value.byteLength;
      if (totalBytes > maxBytes) {
        await reader.cancel();
        return { tooLarge: true };
      }
      chunks.push(value);
    }
  }

  const merged = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return { text: new TextDecoder().decode(merged), tooLarge: false };
}

export async function handleIngestRequest(
  req: Request,
  persistEvents: PersistEventsFn = defaultPersistEvents,
  now?: Date,
): Promise<Response> {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204 });
  }
  if (req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405 });
  }

  if (!checkRateLimit()) {
    return Response.json(
      { error: "Rate limit exceeded" },
      { status: 429, headers: { "Retry-After": "60" } },
    );
  }

  const bodyRead = await readBodyWithinLimit(req, MAX_PAYLOAD_BYTES);
  if (bodyRead.tooLarge) {
    return Response.json(
      { error: `Payload size exceeds ${MAX_PAYLOAD_BYTES} bytes` },
      { status: 413 },
    );
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(bodyRead.text ?? "");
  } catch {
    return Response.json({ error: "Malformed JSON payload" }, { status: 400 });
  }

  const validation = validateBatch(parsed, schema as Record<string, unknown>, { now });
  if (validation.error) {
    return Response.json({ error: validation.error.message }, { status: validation.error.status });
  }

  const { validEvents, duplicateCount, rejected } = validation.result!;
  let insertedCount = 0;
  let dbDuplicateCount = 0;

  if (validEvents.length > 0) {
    const persisted = await persistEvents(validEvents);
    if (persisted.error === "config_missing") {
      return Response.json({ error: "Server configuration missing" }, { status: 500 });
    }
    if (persisted.error) {
      logMetric("ingest_db_unavailable", { status: 503 });
      return Response.json(
        { error: "Database temporarily unavailable" },
        { status: 503, headers: { "Retry-After": "30" } },
      );
    }
    insertedCount = persisted.insertedCount;
    dbDuplicateCount = validEvents.length - insertedCount;
  }

  logMetric("ingest_batch", {
    accepted: insertedCount,
    rejected: rejected.length,
    duplicates: duplicateCount + dbDuplicateCount,
    status: 200,
  });

  return Response.json(
    {
      accepted_count: insertedCount,
      duplicate_count: duplicateCount + dbDuplicateCount,
      rejected_count: rejected.length,
      rejected,
    },
    { status: 200 },
  );
}

if (import.meta.main) {
  Deno.serve((req: Request) => handleIngestRequest(req));
}
