import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
import schema from "../../../schemas/telemetry_event.schema.json" with { type: "json" };
import { MAX_PAYLOAD_BYTES, validateBatch } from "./validate.ts";

// Ephemeral in-memory rate-limit window (never persisted, no IP logging).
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

export type PersistEventsFn = (
  events: Record<string, unknown>[],
) => Promise<{ insertedCount: number; error?: string }>;

async function defaultPersistEvents(
  events: Record<string, unknown>[],
): Promise<{ insertedCount: number; error?: string }> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceRoleKey) {
    return { insertedCount: 0, error: "Server configuration missing" };
  }

  const client = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await client
    .from("telemetry_events")
    .upsert(events, { onConflict: "event_id", ignoreDuplicates: true })
    .select("event_id");

  if (error) {
    return { insertedCount: 0, error: "Database insertion failed" };
  }
  return { insertedCount: data?.length ?? 0 };
}

export async function handleIngestRequest(
  req: Request,
  persistEvents: PersistEventsFn = defaultPersistEvents,
  now?: Date,
): Promise<Response> {
  if (req.method !== "POST") {
    return Response.json({ error: "Method not allowed" }, { status: 405 });
  }

  if (!checkRateLimit()) {
    return Response.json({ error: "Rate limit exceeded" }, { status: 429 });
  }

  const rawBody = await req.text();
  const byteLength = new TextEncoder().encode(rawBody).length;
  if (byteLength > MAX_PAYLOAD_BYTES) {
    return Response.json(
      { error: `Payload size ${byteLength} bytes exceeds ${MAX_PAYLOAD_BYTES} bytes` },
      { status: 413 },
    );
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(rawBody);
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
    if (persisted.error) {
      const status = persisted.error === "Server configuration missing" ? 500 : 500;
      return Response.json({ error: persisted.error }, { status });
    }
    insertedCount = persisted.insertedCount;
    dbDuplicateCount = validEvents.length - insertedCount;
  }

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
