/**
 * AnimaHost Access, HTTP/2 Helpers, Chrome/134 Header Discipline,
 * Cloudflare Detection & Clearance, OTA Mirror Resolution, and SWR Caching.
 */

import type {
  CacheHint,
  DiagnosticCode,
  HostHttpRequest,
  HostHttpResponse,
  AnimaHostBridge,
  WebViewChallengeOptions,
} from "../../sdk";

export const BROWSER_USER_AGENT =
  "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36";

function peekHost(): AnimaHostBridge | undefined {
  const g = globalThis as typeof globalThis & { KomaHost?: AnimaHostBridge };
  return g.AnimaHost ?? g.KomaHost;
}

export function getHost(): AnimaHostBridge {
  const host = peekHost();
  if (!host || host.apiVersion !== 1) {
    throw new Error("AnimaHost / KomaHost (apiVersion=1) is not initialized on globalThis");
  }
  return host;
}

export function isCancelled(cancelToken?: string): boolean {
  const host = peekHost();
  if (!host || typeof host.isCancelled !== "function") return false;
  return Boolean(host.isCancelled(cancelToken));
}

export function computeBudgetedTimeout(
  desiredMs: number,
  budgetMs: number | undefined,
  startedAtMs: number,
  minMs = 600
): number {
  if (!budgetMs || !Number.isFinite(budgetMs)) return desiredMs;
  const elapsed = Math.max(0, Date.now() - startedAtMs);
  return Math.max(minMs, Math.min(desiredMs, budgetMs - elapsed));
}

export function readSettings<T extends Record<string, unknown>>(
  defaults: T,
  override?: Record<string, unknown>
): T {
  if (!override || typeof override !== "object") return { ...defaults };
  const merged: Record<string, unknown> = { ...defaults };
  for (const [k, v] of Object.entries(override)) {
    if (v !== undefined && v !== "") merged[k] = v;
  }
  return merged as T;
}

export function getHeader(headers: Record<string, string> | undefined, name: string): string {
  if (!headers) return "";
  const needle = name.toLowerCase();
  for (const [k, v] of Object.entries(headers)) {
    if (k.toLowerCase() === needle) return v;
  }
  return "";
}

/**
 * Resolves ordered candidate origins for a service:
 *   1. Explicit user setting override (if valid http/https URL)
 *   2. Live OTA `mirrors.json` entries supplied by `AnimaHost.mirrors.get(serviceId)`
 *   3. Safe baked-in fallback origins
 */
export function resolveMirrors(
  serviceId: string,
  bakedDefaults: readonly string[],
  userOverride?: string
): string[] {
  const list: string[] = [];
  const push = (raw?: string | null): void => {
    const clean = (raw || "").trim().replace(/\/+$/, "");
    if (clean && /^https?:\/\//i.test(clean) && !list.includes(clean)) {
      list.push(clean);
    }
  };

  push(userOverride);
  try {
    const fromRegistry = peekHost()?.mirrors?.get(serviceId);
    if (Array.isArray(fromRegistry)) {
      for (const origin of fromRegistry) push(origin);
    }
  } catch {
    // Fallback to baked defaults if host mirror lookup throws
  }
  for (const origin of bakedDefaults) push(origin);
  return list;
}

export function buildBrowserHeaders(
  origin: string,
  extra: Record<string, string> = {}
): Record<string, string> {
  const cleanOrigin = origin.replace(/\/+$/, "");
  const headers: Record<string, string> = {
    "User-Agent": BROWSER_USER_AGENT,
    Accept: "*/*",
    "Accept-Language": "en-US,en;q=0.9",
    "Sec-CH-UA": '"Chromium";v="134", "Not:A-Brand";v="24", "Google Chrome";v="134"',
    "Sec-CH-UA-Mobile": "?0",
    "Sec-CH-UA-Platform": '"Windows"',
  };
  if (cleanOrigin) {
    headers["Referer"] = `${cleanOrigin}/`;
    headers["Sec-Fetch-Dest"] = "empty";
    headers["Sec-Fetch-Mode"] = "cors";
    headers["Sec-Fetch-Site"] = "same-origin";
  }
  for (const [k, v] of Object.entries(extra)) {
    if (v !== undefined && v !== "") headers[k] = v;
  }
  return headers;
}

export function isCloudflareChallenge(res: HostHttpResponse): boolean {
  const mitigated = getHeader(res.headers, "cf-mitigated").toLowerCase();
  if (mitigated.includes("challenge")) return true;
  if (res.status !== 403 && res.status !== 503) return false;
  let body = res.body || "";
  if (!body && res.bodyBase64) {
    try {
      body = peekHost()?.crypto.base64DecodeToUtf8(res.bodyBase64) ?? "";
    } catch {
      body = "";
    }
  }
  return (
    body.includes("Just a moment...") ||
    body.includes("Attention Required! | Cloudflare") ||
    body.includes("challenges.cloudflare.com") ||
    body.includes("/cdn-cgi/challenge-platform")
  );
}

export function classifyHttpFailure(res: HostHttpResponse): {
  code: DiagnosticCode;
  retryable: boolean;
  hint?: string;
} {
  if (res.status === 499) {
    return { code: "CANCELLED", retryable: false, hint: "Cancelled by host budget or user action." };
  }
  if (res.status === 504 || res.status === 408) {
    return { code: "TIMEOUT", retryable: true, hint: "Upstream did not respond within timeout budget." };
  }
  if (isCloudflareChallenge(res)) {
    return {
      code: "CLOUDFLARE_CHALLENGE",
      retryable: true,
      hint: "Blocked by Cloudflare anti-bot challenge. Requires residential IP or AnimaHost.webview.",
    };
  }
  if (res.status === 429) {
    return { code: "RATE_LIMITED", retryable: true, hint: "Upstream rate limit hit; back off and retry." };
  }
  if (res.status === 404) {
    return { code: "NOT_FOUND", retryable: false, hint: "Requested resource was not found upstream." };
  }
  if (res.status === 451) {
    return { code: "GEO_BLOCKED", retryable: false, hint: "Region restricted by upstream." };
  }
  if (res.status === 403 || res.status === 503) {
    let body = res.body || "";
    if (!body && res.bodyBase64) {
      try {
        body = globalThis.AnimaHost?.crypto.base64DecodeToUtf8(res.bodyBase64) ?? "";
      } catch {
        body = "";
      }
    }
    if (body.includes("captcha_required")) {
      return {
        code: "ANTI_BOT_REQUIRED",
        retryable: true,
        hint: "Upstream requested temporary human/captcha verification.",
      };
    }
  }
  if (res.status === 401 || res.status === 403) {
    return {
      code: "FORBIDDEN_HEADERS",
      retryable: false,
      hint: "Upstream rejected credentials, headers, or IP reputation.",
    };
  }
  if (res.status >= 500) {
    return { code: "UPSTREAM_DOWN", retryable: true, hint: "Upstream returned 5xx server error." };
  }
  return { code: "UPSTREAM_DOWN", retryable: res.status === 0 };
}

export async function httpText(
  url: string,
  options: Omit<HostHttpRequest, "responseType"> = {}
): Promise<HostHttpResponse> {
  return getHost().http.request(url, { ...options, responseType: "utf8" });
}

export async function httpBytes(
  url: string,
  options: Omit<HostHttpRequest, "responseType"> = {}
): Promise<HostHttpResponse> {
  return getHost().http.request(url, { ...options, responseType: "base64" });
}

export async function getCachedJson<T>(key: string): Promise<T | null> {
  try {
    const raw = await getHost().cache.get(key);
    return raw ? (JSON.parse(raw) as T) : null;
  } catch {
    return null;
  }
}

export async function setCachedJson(
  key: string,
  value: unknown,
  ttlMs: number,
  staleWhileRevalidateMs = 0
): Promise<void> {
  try {
    await getHost().cache.set(key, JSON.stringify(value), ttlMs, staleWhileRevalidateMs);
  } catch {
    // Cache persistence is best-effort
  }
}

export async function solveChallengeCached(
  origin: string,
  options: WebViewChallengeOptions & { forceRefresh?: boolean } = {},
  cacheTtlMs = 20 * 60_000
): Promise<{ cookieHeader: string; userAgent: string } | null> {
  const cleanOrigin = origin.replace(/\/+$/, "");
  const cacheKey = `cf_clearance:${cleanOrigin}`;
  const { forceRefresh, ...challengeOpts } = options;

  if (!forceRefresh) {
    const cached = await getCachedJson<{ cookieHeader: string; userAgent: string }>(cacheKey);
    if (cached?.cookieHeader) return cached;
  }

  const host = getHost();
  if (!host.webview || !host.webview.available) return null;

  const solved = await host.webview.solveChallenge(cleanOrigin, {
    timeoutMs: 15_000,
    waitForCookie: "cf_clearance",
    ...challengeOpts,
  });
  if (!solved.ok || !solved.cookieHeader) return null;

  const entry = {
    cookieHeader: solved.cookieHeader,
    userAgent: solved.userAgent || BROWSER_USER_AGENT,
  };
  await setCachedJson(cacheKey, entry, cacheTtlMs);
  return entry;
}

// ── Stale-While-Revalidate (SWR) Cache + Singleflight Coalescing ─────────────

export interface SwrOptions<T> {
  key: string;
  ttlMs: number;
  staleWhileRevalidateMs?: number;
  allowStale?: boolean;
  shouldCache?: (value: T) => boolean;
}

const inFlight = new Map<string, Promise<unknown>>();

export function resetSwrInFlight(): void {
  inFlight.clear();
}

export async function withSwrCache<T>(
  options: SwrOptions<T>,
  loader: () => Promise<T>
): Promise<{ value: T; cache: CacheHint }> {
  const host = getHost();
  const ttlMs = Math.max(1_000, options.ttlMs);
  const swrMs = Math.max(0, options.staleWhileRevalidateMs ?? 0);
  const allowStale = options.allowStale !== false;

  const refresh = async (): Promise<T> => {
    const existing = inFlight.get(options.key);
    if (existing) return existing as Promise<T>;
    const promise = (async () => {
      try {
        const fresh = await loader();
        const cacheable = options.shouldCache
          ? options.shouldCache(fresh)
          : fresh !== null && fresh !== undefined;
        if (cacheable) {
          try {
            await host.cache.set(options.key, JSON.stringify(fresh), ttlMs, swrMs);
          } catch {
            // best-effort
          }
        }
        return fresh;
      } finally {
        inFlight.delete(options.key);
      }
    })();
    inFlight.set(options.key, promise);
    return promise;
  };

  try {
    const entry = await host.cache.getEntry(options.key);
    if (entry && entry.value) {
      const parsed = JSON.parse(entry.value) as T;
      if (entry.state === "fresh") {
        return {
          value: parsed,
          cache: {
            key: options.key,
            ttlMs,
            staleWhileRevalidateMs: swrMs,
            status: "hit",
            ageMs: entry.ageMs,
          },
        };
      }
      if (entry.state === "stale" && allowStale) {
        void refresh().catch(() => {});
        return {
          value: parsed,
          cache: {
            key: options.key,
            ttlMs,
            staleWhileRevalidateMs: swrMs,
            status: "stale",
            ageMs: entry.ageMs,
          },
        };
      }
    }
  } catch {
    // Fall through to live load if cached JSON is corrupt
  }

  const value = await refresh();
  return {
    value,
    cache: {
      key: options.key,
      ttlMs,
      staleWhileRevalidateMs: swrMs,
      status: "miss",
      ageMs: 0,
    },
  };
}
