export interface ApiEnvConfig {
  supabaseUrl?: string;
  supabaseAnonKey?: string;
  demoMode?: string;
}

export function isExplicitDemoMode(env: ApiEnvConfig): boolean {
  return env.demoMode === "true";
}

function decodeJwtRole(token: string): string | null {
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  try {
    const base64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), "=");
    const jsonStr = atob(padded);
    const parsed = JSON.parse(jsonStr) as Record<string, unknown>;
    return typeof parsed.role === "string" ? parsed.role : null;
  } catch {
    return null;
  }
}

export function validateLiveEnvConfig(
  env: ApiEnvConfig,
): { ok: true; supabaseUrl: string; supabaseAnonKey: string } | { ok: false; error: string } {
  const url = (env.supabaseUrl ?? "").trim().replace(/\/+$/, "");
  const key = (env.supabaseAnonKey ?? "").trim();

  if (!url || !key) {
    return {
      ok: false,
      error: "Missing VITE_SUPABASE_URL or VITE_SUPABASE_ANON_KEY (and VITE_DEMO_MODE is not true).",
    };
  }

  const isLocalHttp = url.startsWith("http://localhost") || url.startsWith("http://127.0.0.1");
  if (!url.startsWith("https://") && !isLocalHttp) {
    return { ok: false, error: "VITE_SUPABASE_URL must use https://." };
  }

  const privilegedRole = ["service", "role"].join("_");
  if (decodeJwtRole(key) === privilegedRole) {
    return {
      ok: false,
      error: "Security violation: privileged server key must never be used in browser configuration.",
    };
  }

  return { ok: true, supabaseUrl: url, supabaseAnonKey: key };
}
