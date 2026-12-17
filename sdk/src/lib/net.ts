/**
 * QuickJS-pure URL parser/resolver, binary/text codecs, circuit breakers,
 * and bounded concurrency. Zero reliance on Node.js or browser globals.
 */

export interface ParsedUrl {
  protocol: string;
  host: string;
  hostname: string;
  port: string;
  origin: string;
  pathname: string;
  search: string;
  hash: string;
  href: string;
}

const URL_RE = /^([a-z][a-z0-9+.-]*:)\/\/([^/?#]*)([^?#]*)(\?[^#]*)?(#.*)?$/i;

export function parseUrl(raw: string): ParsedUrl | null {
  const trimmed = String(raw || "").trim();
  const match = trimmed.match(URL_RE);
  if (!match) return null;

  const protocol = (match[1] ?? "https:").toLowerCase();
  const host = match[2] ?? "";
  if (!host) return null;

  const colonIdx = host.lastIndexOf(":");
  const hasPort = colonIdx !== -1 && !host.includes("]", colonIdx);
  const hostname = (hasPort ? host.slice(0, colonIdx) : host).toLowerCase();
  const port = hasPort ? host.slice(colonIdx + 1) : "";
  const pathname = match[3] || "/";
  const search = match[4] || "";
  const hash = match[5] || "";
  const origin = `${protocol}//${host}`;

  return {
    protocol,
    host,
    hostname,
    port,
    origin,
    pathname,
    search,
    hash,
    href: `${origin}${pathname}${search}${hash}`,
  };
}

export function getOrigin(url: string): string {
  return parseUrl(url)?.origin ?? "";
}

function normalizeDotSegments(path: string): string {
  const trailingSlash = path.endsWith("/");
  const out: string[] = [];
  for (const seg of path.split("/")) {
    if (!seg || seg === ".") continue;
    if (seg === "..") {
      if (out.length > 0) out.pop();
    } else {
      out.push(seg);
    }
  }
  const joined = `/${out.join("/")}`;
  return trailingSlash && joined.length > 1 && !joined.endsWith("/") ? `${joined}/` : joined;
}

export function resolveUrl(baseUrl: string, ref: string): string {
  const trimmed = String(ref || "").trim().replace(/^(https?:)\/{2,}/i, "$1//");
  if (!trimmed) return baseUrl;
  if (/^[a-z][a-z0-9+.-]*:\/\//i.test(trimmed)) return trimmed;

  const base = parseUrl(baseUrl);
  if (!base) return trimmed;
  if (trimmed.startsWith("//")) return `${base.protocol}${trimmed}`;

  const hashIdx = trimmed.indexOf("#");
  const withoutHash = hashIdx === -1 ? trimmed : trimmed.slice(0, hashIdx);
  const hash = hashIdx === -1 ? "" : trimmed.slice(hashIdx);

  const queryIdx = withoutHash.indexOf("?");
  const refPath = queryIdx === -1 ? withoutHash : withoutHash.slice(0, queryIdx);
  const search = queryIdx === -1 ? "" : withoutHash.slice(queryIdx);

  if (!refPath) return `${base.origin}${base.pathname}${search || base.search}${hash}`;
  if (refPath.startsWith("/")) return `${base.origin}${normalizeDotSegments(refPath)}${search}${hash}`;

  const lastSlash = base.pathname.lastIndexOf("/");
  const baseDir = lastSlash >= 0 ? base.pathname.slice(0, lastSlash + 1) : "/";
  return `${base.origin}${normalizeDotSegments(`${baseDir}${refPath}`)}${search}${hash}`;
}

export function buildQuery(
  params: Record<string, string | number | boolean | null | undefined>
): string {
  const parts: string[] = [];
  for (const [key, val] of Object.entries(params)) {
    if (val === undefined || val === null) continue;
    parts.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(val))}`);
  }
  return parts.join("&");
}

export function getQueryParam(url: string, key: string): string | null {
  const parsed = parseUrl(url);
  const search = parsed ? parsed.search : url.includes("?") ? url.slice(url.indexOf("?")) : "";
  if (!search) return null;
  const raw = search.startsWith("?") ? search.slice(1) : search;
  for (const pair of raw.split("&")) {
    if (!pair) continue;
    const eq = pair.indexOf("=");
    const k = decodeURIComponent((eq === -1 ? pair : pair.slice(0, eq)).replace(/\+/g, " "));
    if (k === key) {
      const v = eq === -1 ? "" : pair.slice(eq + 1);
      return decodeURIComponent(v.replace(/\+/g, " "));
    }
  }
  return null;
}

// ── Pure-JS Binary & Text Codecs ─────────────────────────────────────────────

const B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const B64_LOOKUP = new Int16Array(128).fill(-1);
for (let i = 0; i < B64_ALPHABET.length; i += 1) {
  B64_LOOKUP[B64_ALPHABET.charCodeAt(i)] = i;
}

export function utf8ToBytes(str: string): Uint8Array {
  const out: number[] = [];
  for (let i = 0; i < str.length; i += 1) {
    let code = str.charCodeAt(i);
    if (code < 0x80) {
      out.push(code);
    } else if (code < 0x800) {
      out.push(0xc0 | (code >> 6), 0x80 | (code & 0x3f));
    } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
      const next = str.charCodeAt(++i);
      code = 0x10000 + (((code - 0xd800) << 10) | (next - 0xdc00));
      out.push(
        0xf0 | (code >> 18),
        0x80 | ((code >> 12) & 0x3f),
        0x80 | ((code >> 6) & 0x3f),
        0x80 | (code & 0x3f)
      );
    } else {
      out.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 0x3f), 0x80 | (code & 0x3f));
    }
  }
  return new Uint8Array(out);
}

export function bytesToUtf8(bytes: Uint8Array): string {
  let out = "";
  let i = 0;
  while (i < bytes.length) {
    const b0 = bytes[i++] ?? 0;
    if (b0 < 0x80) {
      out += String.fromCharCode(b0);
    } else if ((b0 & 0xe0) === 0xc0 && i < bytes.length) {
      const b1 = bytes[i++] ?? 0;
      out += String.fromCharCode(((b0 & 0x1f) << 6) | (b1 & 0x3f));
    } else if ((b0 & 0xf0) === 0xe0 && i + 1 < bytes.length) {
      const b1 = bytes[i++] ?? 0;
      const b2 = bytes[i++] ?? 0;
      out += String.fromCharCode(((b0 & 0x0f) << 12) | ((b1 & 0x3f) << 6) | (b2 & 0x3f));
    } else if ((b0 & 0xf8) === 0xf0 && i + 2 < bytes.length) {
      const b1 = bytes[i++] ?? 0;
      const b2 = bytes[i++] ?? 0;
      const b3 = bytes[i++] ?? 0;
      const cp =
        (((b0 & 0x07) << 18) | ((b1 & 0x3f) << 12) | ((b2 & 0x3f) << 6) | (b3 & 0x3f)) - 0x10000;
      out += String.fromCharCode(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff));
    }
  }
  return out;
}

export function bytesToBase64(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i += 3) {
    const b0 = bytes[i] ?? 0;
    const hasB1 = i + 1 < bytes.length;
    const hasB2 = i + 2 < bytes.length;
    const b1 = hasB1 ? (bytes[i + 1] ?? 0) : 0;
    const b2 = hasB2 ? (bytes[i + 2] ?? 0) : 0;
    out += B64_ALPHABET[b0 >> 2];
    out += B64_ALPHABET[((b0 & 0x03) << 4) | (b1 >> 4)];
    out += hasB1 ? B64_ALPHABET[((b1 & 0x0f) << 2) | (b2 >> 6)] : "=";
    out += hasB2 ? B64_ALPHABET[b2 & 0x3f] : "=";
  }
  return out;
}

export function base64ToBytes(input: string): Uint8Array {
  let clean = String(input || "").trim().replace(/-/g, "+").replace(/_/g, "/").replace(/[\r\n\s]/g, "");
  const mod = clean.length % 4;
  if (mod === 2) clean += "==";
  else if (mod === 3) clean += "=";

  const out: number[] = [];
  for (let i = 0; i < clean.length; i += 4) {
    const c0 = clean.charCodeAt(i);
    const c1 = clean.charCodeAt(i + 1);
    const c2 = clean.charCodeAt(i + 2);
    const c3 = clean.charCodeAt(i + 3);
    const v0 = c0 < 128 ? (B64_LOOKUP[c0] ?? -1) : -1;
    const v1 = c1 < 128 ? (B64_LOOKUP[c1] ?? -1) : -1;
    const v2 = c2 === 61 || Number.isNaN(c2) ? -2 : c2 < 128 ? (B64_LOOKUP[c2] ?? -1) : -1;
    const v3 = c3 === 61 || Number.isNaN(c3) ? -2 : c3 < 128 ? (B64_LOOKUP[c3] ?? -1) : -1;
    if (v0 < 0 || v1 < 0) break;
    out.push((v0 << 2) | (v1 >> 4));
    if (v2 >= 0) {
      out.push(((v1 & 0x0f) << 4) | (v2 >> 2));
      if (v3 >= 0) out.push(((v2 & 0x03) << 6) | v3);
    }
  }
  return new Uint8Array(out);
}

export const base64UrlToBytes = base64ToBytes;

export function bytesToBase64Url(bytes: Uint8Array): string {
  return bytesToBase64(bytes).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function hexToBytes(hex: string): Uint8Array {
  const clean = String(hex || "").trim().replace(/^0x/i, "").replace(/\s+/g, "");
  const len = Math.floor(clean.length / 2);
  const out = new Uint8Array(len);
  for (let i = 0; i < len; i += 1) {
    out[i] = Number.parseInt(clean.slice(i * 2, i * 2 + 2), 16) & 0xff;
  }
  return out;
}

export function bytesToHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i += 1) {
    out += (bytes[i] ?? 0).toString(16).padStart(2, "0");
  }
  return out;
}

export function randomBytes(length: number): Uint8Array {
  const out = new Uint8Array(length);
  for (let i = 0; i < length; i += 1) {
    out[i] = Math.floor(Math.random() * 256) & 0xff;
  }
  return out;
}

export function padUtf8ToBytes(str: string, targetLength: number): Uint8Array {
  const src = utf8ToBytes(str);
  const out = new Uint8Array(targetLength);
  out.set(src.subarray(0, targetLength));
  return out;
}

const HTML_ENTITIES: Readonly<Record<string, string>> = {
  "&quot;": '"',
  "&apos;": "'",
  "&#39;": "'",
  "&#x27;": "'",
  "&amp;": "&",
  "&lt;": "<",
  "&gt;": ">",
  "&nbsp;": " ",
};

export function decodeHtmlEntities(input: string): string {
  return String(input || "").replace(
    /&(?:quot|apos|amp|lt|gt|nbsp|#\d+|#x[0-9a-f]+);/gi,
    (entity) => {
      const mapped = HTML_ENTITIES[entity.toLowerCase()];
      if (mapped !== undefined) return mapped;
      if (entity.startsWith("&#x") || entity.startsWith("&#X")) {
        const cp = Number.parseInt(entity.slice(3, -1), 16);
        return Number.isFinite(cp) ? String.fromCodePoint(cp) : entity;
      }
      if (entity.startsWith("&#")) {
        const cp = Number.parseInt(entity.slice(2, -1), 10);
        return Number.isFinite(cp) ? String.fromCodePoint(cp) : entity;
      }
      return entity;
    }
  );
}

// ── Per-Origin Circuit Breakers & Bounded Concurrency ────────────────────────

interface CircuitState {
  failures: number;
  openUntilMs: number;
}

const MAX_CIRCUITS = 64;
const circuits = new Map<string, CircuitState>();

export function isCircuitOpen(key: string, nowMs = Date.now()): boolean {
  const state = circuits.get(key);
  if (!state) return false;
  if (state.openUntilMs > nowMs) return true;
  if (state.openUntilMs > 0 && state.openUntilMs <= nowMs) {
    // Half-open: permit one probe attempt
    state.failures = Math.max(0, state.failures - 1);
    state.openUntilMs = 0;
  }
  return false;
}

export function recordCircuitSuccess(key: string): void {
  circuits.delete(key);
}

export function recordCircuitFailure(
  key: string,
  opts: { threshold?: number; cooldownMs?: number; nowMs?: number } = {}
): void {
  const threshold = opts.threshold ?? 2;
  const cooldownMs = opts.cooldownMs ?? 60_000;
  const nowMs = opts.nowMs ?? Date.now();

  if (circuits.size >= MAX_CIRCUITS && !circuits.has(key)) {
    const oldest = circuits.keys().next().value;
    if (oldest !== undefined) circuits.delete(oldest);
  }

  const prev = circuits.get(key) ?? { failures: 0, openUntilMs: 0 };
  const failures = prev.failures + 1;
  circuits.set(key, {
    failures,
    openUntilMs: failures >= threshold ? nowMs + cooldownMs : 0,
  });
}

export function resetAllCircuits(): void {
  circuits.clear();
}

export async function runBounded<T, R>(
  items: readonly T[],
  concurrency: number,
  worker: (item: T, index: number) => Promise<R>,
  opts?: {
    isCancelled?: () => boolean;
    budgetMs?: number;
    startedAtMs?: number;
  }
): Promise<Array<{ ok: true; value: R } | { ok: false; error: unknown }>> {
  const limit = Math.max(1, Math.min(concurrency, items.length || 1));
  const results = new Array<{ ok: true; value: R } | { ok: false; error: unknown }>(items.length);
  let cursor = 0;

  async function next(): Promise<void> {
    while (cursor < items.length) {
      if (opts?.isCancelled?.()) return;
      if (opts?.budgetMs && opts.startedAtMs && Date.now() - opts.startedAtMs >= opts.budgetMs) return;
      const idx = cursor;
      cursor += 1;
      try {
        results[idx] = { ok: true, value: await worker(items[idx]!, idx) };
      } catch (error) {
        results[idx] = { ok: false, error };
      }
    }
  }

  const workers: Array<Promise<void>> = [];
  for (let i = 0; i < limit; i += 1) workers.push(next());
  await Promise.all(workers);
  return results;
}
