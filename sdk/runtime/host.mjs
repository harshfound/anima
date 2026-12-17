/**
 * Anima Reference Host Runtime (`AnimaHost` apiVersion = 1)
 *
 * Faithful Node.js mirror of the Android Kotlin host bridge (`quickjs-kt` +
 * OkHttp/Cronet HTTP/2 + javax.crypto + java.util.zip + Jsoup + Room SWR Cache
 * + OTA mirrors.json + Coroutine cancellation + headless WebView).
 */

import crypto from "node:crypto";
import dns from "node:dns";
import fs from "node:fs";
import http2 from "node:http2";
import net from "node:net";
import path from "node:path";
import { fileURLToPath } from "node:url";
import zlib from "node:zlib";
import * as cheerio from "cheerio";

// Prefer IPv4 in dual-stack containers where IPv6 routes may time out in undici
dns.setDefaultResultOrder?.("ipv4first");
net.setDefaultAutoSelectFamilyAttemptTimeout?.(1500);

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const ROOT_DIR = process.env.ANIMA_ROOT ? path.resolve(process.env.ANIMA_ROOT) : path.resolve(__dirname, "..");
export const MIRRORS_PATH = path.join(ROOT_DIR, "mirrors.json");

let cachedMirrorRegistry = null;

export function loadMirrorRegistry(forceReload = false) {
  if (!forceReload && cachedMirrorRegistry) return cachedMirrorRegistry;
  if (!fs.existsSync(MIRRORS_PATH)) {
    cachedMirrorRegistry = { schemaVersion: 1, updatedAt: "", ttlSeconds: 3600, services: {} };
    return cachedMirrorRegistry;
  }
  cachedMirrorRegistry = JSON.parse(fs.readFileSync(MIRRORS_PATH, "utf8"));
  return cachedMirrorRegistry;
}

export class SwrCacheStore {
  constructor(maxEntries = 2048) {
    this.maxEntries = maxEntries;
    this.map = new Map();
  }

  get(key, nowMs = Date.now()) {
    const entry = this.getEntry(key, nowMs);
    return entry && entry.state === "fresh" ? entry.value : null;
  }

  getEntry(key, nowMs = Date.now()) {
    const item = this.map.get(key);
    if (!item) return null;
    const ageMs = Math.max(0, nowMs - item.storedAtMs);
    const hardLimit = item.ttlMs + item.staleWhileRevalidateMs;
    if (ageMs > hardLimit) {
      this.map.delete(key);
      return null;
    }
    // LRU touch
    this.map.delete(key);
    this.map.set(key, item);
    return {
      value: item.value,
      storedAtMs: item.storedAtMs,
      ttlMs: item.ttlMs,
      staleWhileRevalidateMs: item.staleWhileRevalidateMs,
      state: ageMs <= item.ttlMs ? "fresh" : "stale",
      ageMs,
    };
  }

  set(key, value, ttlMs, staleWhileRevalidateMs = 0, nowMs = Date.now()) {
    if (this.map.size >= this.maxEntries && !this.map.has(key)) {
      const oldest = this.map.keys().next().value;
      if (oldest !== undefined) this.map.delete(oldest);
    }
    this.map.set(key, {
      value: String(value),
      storedAtMs: nowMs,
      ttlMs: Math.max(1, Number(ttlMs) || 1_000),
      staleWhileRevalidateMs: Math.max(0, Number(staleWhileRevalidateMs) || 0),
    });
  }

  delete(key) {
    this.map.delete(key);
  }

  clear() {
    this.map.clear();
  }
}

export function createCancellationRegistry() {
  const cancelled = new Set();
  return {
    cancel(token) {
      if (token) cancelled.add(String(token));
    },
    isCancelled(token) {
      return Boolean(token && cancelled.has(String(token)));
    },
    createToken(prefix = "anima") {
      return `${prefix}:${Date.now()}:${Math.random().toString(36).slice(2, 8)}`;
    },
  };
}

function normalizeHeadersObject(headers) {
  const out = {};
  if (!headers) return out;
  if (typeof headers.forEach === "function") {
    const cookies = [];
    headers.forEach((value, key) => {
      const k = key.toLowerCase();
      if (k === "set-cookie") cookies.push(value);
      else out[k] = value;
    });
    if (typeof headers.getSetCookie === "function") {
      const sc = headers.getSetCookie();
      if (sc.length > 0) out["set-cookie"] = sc.join("\n");
    } else if (cookies.length > 0) {
      out["set-cookie"] = cookies.join("\n");
    }
    return out;
  }
  for (const [k, v] of Object.entries(headers)) {
    if (k.startsWith(":")) continue;
    const key = k.toLowerCase();
    out[key] = Array.isArray(v) ? v.join(key === "set-cookie" ? "\n" : ", ") : String(v ?? "");
  }
  return out;
}

function requestViaHttp2(urlStr, opts, timeoutMs, redirectsLeft = 4) {
  return new Promise((resolve, reject) => {
    const startedAt = Date.now();
    let parsed;
    try {
      parsed = new URL(urlStr);
    } catch (err) {
      reject(err);
      return;
    }

    const session = http2.connect(parsed.origin, { timeout: timeoutMs });
    let settled = false;
    const finish = (err, res) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      try {
        session.close();
      } catch {
        // ignore
      }
      if (err) reject(err);
      else resolve(res);
    };

    const timer = setTimeout(() => {
      try {
        session.destroy();
      } catch {
        // ignore
      }
      finish(null, {
        ok: false,
        status: 504,
        url: urlStr,
        headers: {},
        body: "",
        bodyBase64: "",
        elapsedMs: Date.now() - startedAt,
      });
    }, timeoutMs);

    session.on("error", (err) => finish(err));

    const reqHeaders = {
      ":method": (opts.method || "GET").toUpperCase(),
      ":path": `${parsed.pathname}${parsed.search}`,
    };
    for (const [k, v] of Object.entries(opts.headers || {})) {
      const lower = k.toLowerCase();
      if (lower === "host" || lower === "connection" || lower === "transfer-encoding") continue;
      reqHeaders[lower] = String(v);
    }

    const stream = session.request(reqHeaders);
    const chunks = [];
    let status = 0;
    let resHeaders = {};

    stream.on("response", (headers) => {
      status = Number(headers[":status"] || 0);
      resHeaders = normalizeHeadersObject(headers);
    });
    stream.on("data", (chunk) => chunks.push(Buffer.from(chunk)));
    stream.on("error", (err) => finish(err));
    stream.on("end", () => {
      const buf = Buffer.concat(chunks);
      const location = resHeaders["location"];
      if (
        opts.followRedirects !== false &&
        redirectsLeft > 0 &&
        location &&
        (status === 301 || status === 302 || status === 303 || status === 307 || status === 308)
      ) {
        const nextUrl = new URL(location, urlStr).toString();
        const nextMethod = status === 303 ? "GET" : opts.method;
        const nextOpts = { ...opts, method: nextMethod };
        finish(null, null);
        requestViaHttp2(nextUrl, nextOpts, Math.max(500, timeoutMs - (Date.now() - startedAt)), redirectsLeft - 1)
          .then(resolve)
          .catch(reject);
        return;
      }

      const isBase64 = opts.responseType === "base64";
      finish(null, {
        ok: status >= 200 && status < 300,
        status,
        url: urlStr,
        headers: resHeaders,
        body: isBase64 ? "" : buf.toString("utf8"),
        bodyBase64: isBase64 ? buf.toString("base64") : "",
        elapsedMs: Date.now() - startedAt,
      });
    });

    if (opts.body !== undefined && opts.body !== null) {
      stream.write(String(opts.body));
    }
    stream.end();
  });
}

async function requestViaFetch(urlStr, opts, timeoutMs) {
  const startedAt = Date.now();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);

  try {
    const res = await fetch(urlStr, {
      method: (opts.method || "GET").toUpperCase(),
      headers: opts.headers || {},
      body: opts.body,
      redirect: opts.followRedirects === false ? "manual" : "follow",
      signal: controller.signal,
    });
    const buf = Buffer.from(await res.arrayBuffer());
    const isBase64 = opts.responseType === "base64";
    return {
      ok: res.ok,
      status: res.status,
      url: res.url || urlStr,
      headers: normalizeHeadersObject(res.headers),
      body: isBase64 ? "" : buf.toString("utf8"),
      bodyBase64: isBase64 ? buf.toString("base64") : "",
      elapsedMs: Date.now() - startedAt,
    };
  } catch (err) {
    const isAbort = err && (err.name === "AbortError" || String(err).includes("aborted"));
    return {
      ok: false,
      status: isAbort ? 504 : 0,
      url: urlStr,
      headers: {},
      body: "",
      bodyBase64: "",
      elapsedMs: Date.now() - startedAt,
    };
  } finally {
    clearTimeout(timer);
  }
}

function aesCipherName(keyBytes, mode) {
  const bits = keyBytes.length * 8;
  const suffix = mode === "AES-GCM" ? "gcm" : mode === "AES-CTR" ? "ctr" : "cbc";
  return `aes-${bits}-${suffix}`;
}

function aesDecryptBuffer(cipherBase64, keyBase64, ivBase64, mode = "AES-CBC") {
  const cipher = Buffer.from(cipherBase64, "base64");
  const key = Buffer.from(keyBase64, "base64");
  const iv = Buffer.from(ivBase64, "base64");
  const alg = aesCipherName(key, mode);
  if (mode === "AES-GCM") {
    const tag = cipher.subarray(cipher.length - 16);
    const body = cipher.subarray(0, cipher.length - 16);
    const decipher = crypto.createDecipheriv(alg, key, iv);
    decipher.setAuthTag(tag);
    return Buffer.concat([decipher.update(body), decipher.final()]);
  }
  const decipher = crypto.createDecipheriv(alg, key, iv);
  return Buffer.concat([decipher.update(cipher), decipher.final()]);
}

function aesEncryptBuffer(plainBase64, keyBase64, ivBase64, mode = "AES-GCM") {
  const plain = Buffer.from(plainBase64, "base64");
  const key = Buffer.from(keyBase64, "base64");
  const iv = Buffer.from(ivBase64, "base64");
  const alg = aesCipherName(key, mode);
  const cipher = crypto.createCipheriv(alg, key, iv);
  const out = Buffer.concat([cipher.update(plain), cipher.final()]);
  if (mode === "AES-GCM") {
    return Buffer.concat([out, cipher.getAuthTag()]);
  }
  return out;
}

function encodeDigest(buf, encoding = "hex") {
  if (encoding === "base64") return buf.toString("base64");
  if (encoding === "base64url") return buf.toString("base64url");
  return buf.toString("hex");
}

function hashAlgorithmName(alg) {
  if (alg === "SHA-1") return "sha1";
  if (alg === "MD5") return "md5";
  return "sha256";
}

function serializeHtmlNode($, el) {
  if (!el) return null;
  const $el = $(el);
  const rawAttrs = el.attribs || {};
  const attrs = {};
  for (const [k, v] of Object.entries(rawAttrs)) {
    attrs[k] = String(v ?? "");
  }
  return {
    tag: String(el.tagName || el.name || "").toLowerCase(),
    text: $el.text(),
    html: $el.html() || "",
    attrs,
  };
}

export function createAnimaHost(options = {}) {
  const cacheStore = options.cacheStore ?? new SwrCacheStore();
  const cancellation = options.cancellation ?? createCancellationRegistry();
  const addonScope = options.addonScope ? `${options.addonScope}:` : "";
  const mirrorsMap = options.mirrors ?? null;
  const platform = options.platform ?? "node-quickjs";
  const verbose = Boolean(options.verbose);

  return {
    apiVersion: 1,
    capabilities: {
      apiVersion: 1,
      platform,
      supportsHttp2: true,
      supportsSwrCache: true,
      supportsMirrors: true,
      supportsWebView: Boolean(options.webview?.available),
      supportsProgressiveSinks: true,
    },

    http: {
      async request(url, req = {}) {
        if (cancellation.isCancelled(req.cancelToken)) {
          return {
            ok: false,
            status: 499,
            url,
            headers: {},
            body: "",
            bodyBase64: "",
            elapsedMs: 0,
          };
        }

        if (typeof options.httpInterceptor === "function") {
          const intercepted = await options.httpInterceptor(url, req);
          if (intercepted) {
            return {
              ok: intercepted.ok ?? (intercepted.status >= 200 && intercepted.status < 300),
              status: intercepted.status ?? 200,
              url: intercepted.url ?? url,
              headers: normalizeHeadersObject(intercepted.headers ?? {}),
              body: intercepted.body ?? "",
              bodyBase64: intercepted.bodyBase64 ?? "",
              elapsedMs: intercepted.elapsedMs ?? 1,
            };
          }
        }

        const timeoutMs = Math.max(500, Math.min(30_000, Number(req.timeoutMs) || 10_000));
        if (req.transport === "http2" && String(url).startsWith("https://")) {
          try {
            const h2Res = await requestViaHttp2(url, req, timeoutMs);
            if (h2Res) return h2Res;
          } catch {
            // Fallback seamlessly to fetch when upstream rejects HTTP/2 ALPN
          }
        }
        return requestViaFetch(url, req, timeoutMs);
      },
    },

    crypto: {
      aesDecryptUtf8(cipherBase64, keyBase64, ivBase64, mode = "AES-CBC") {
        return aesDecryptBuffer(cipherBase64, keyBase64, ivBase64, mode).toString("utf8");
      },
      aesDecryptBase64(cipherBase64, keyBase64, ivBase64, mode = "AES-CBC") {
        return aesDecryptBuffer(cipherBase64, keyBase64, ivBase64, mode).toString("base64");
      },
      aesEncryptBase64(plainBase64, keyBase64, ivBase64, mode = "AES-GCM") {
        return aesEncryptBuffer(plainBase64, keyBase64, ivBase64, mode).toString("base64");
      },
      hashUtf8(algorithm, inputUtf8, encoding = "hex") {
        const digest = crypto.createHash(hashAlgorithmName(algorithm)).update(String(inputUtf8), "utf8").digest();
        return encodeDigest(digest, encoding);
      },
      hashBase64(algorithm, inputBase64, encoding = "hex") {
        const digest = crypto
          .createHash(hashAlgorithmName(algorithm))
          .update(Buffer.from(String(inputBase64), "base64"))
          .digest();
        return encodeDigest(digest, encoding);
      },
      hmacSha256(secretUtf8, messageUtf8, encoding = "hex") {
        const digest = crypto
          .createHmac("sha256", Buffer.from(String(secretUtf8), "utf8"))
          .update(String(messageUtf8), "utf8")
          .digest();
        return encodeDigest(digest, encoding);
      },
      pbkdf2Sha256Base64(passwordBase64, saltBase64, iterations, keyLengthBytes) {
        const derived = crypto.pbkdf2Sync(
          Buffer.from(String(passwordBase64), "base64"),
          Buffer.from(String(saltBase64), "base64"),
          Number(iterations),
          Number(keyLengthBytes),
          "sha256"
        );
        return derived.toString("base64");
      },
      hkdfSha256Base64(ikmBase64, saltBase64, infoUtf8, keyLengthBytes) {
        const derived = crypto.hkdfSync(
          "sha256",
          Buffer.from(String(ikmBase64), "base64"),
          saltBase64 ? Buffer.from(String(saltBase64), "base64") : Buffer.alloc(0),
          Buffer.from(String(infoUtf8 || ""), "utf8"),
          Number(keyLengthBytes)
        );
        return Buffer.from(derived).toString("base64");
      },
      base64EncodeUtf8(utf8) {
        return Buffer.from(String(utf8), "utf8").toString("base64");
      },
      base64DecodeToUtf8(base64) {
        return Buffer.from(String(base64), "base64").toString("utf8");
      },
    },

    compress: {
      gunzipBase64ToUtf8(bytesBase64) {
        return zlib.gunzipSync(Buffer.from(String(bytesBase64), "base64")).toString("utf8");
      },
      xorAndGunzipToUtf8(bytesBase64, keyUtf8) {
        const buf = Buffer.from(String(bytesBase64), "base64");
        const key = Buffer.from(String(keyUtf8), "utf8");
        const out = Buffer.allocUnsafe(buf.length);
        for (let i = 0; i < buf.length; i += 1) {
          out[i] = buf[i] ^ key[i % key.length];
        }
        return zlib.gunzipSync(out).toString("utf8");
      },
      inflateBase64ToUtf8(bytesBase64) {
        return zlib.inflateSync(Buffer.from(String(bytesBase64), "base64")).toString("utf8");
      },
    },

    html: {
      select(html, cssSelector) {
        const $ = cheerio.load(String(html || ""));
        const nodes = [];
        $(String(cssSelector)).each((_idx, el) => {
          const item = serializeHtmlNode($, el);
          if (item) nodes.push(item);
        });
        return nodes;
      },
      selectOne(html, cssSelector) {
        const $ = cheerio.load(String(html || ""));
        const el = $(String(cssSelector)).first().get(0);
        return serializeHtmlNode($, el);
      },
    },

    cache: {
      get(key) {
        return cacheStore.get(`${addonScope}${key}`);
      },
      getEntry(key) {
        return cacheStore.getEntry(`${addonScope}${key}`);
      },
      set(key, value, ttlMs, staleWhileRevalidateMs = 0) {
        cacheStore.set(`${addonScope}${key}`, value, ttlMs, staleWhileRevalidateMs);
      },
      delete(key) {
        cacheStore.delete(`${addonScope}${key}`);
      },
    },

    mirrors: {
      get(serviceId) {
        const source = mirrorsMap ?? loadMirrorRegistry().services ?? {};
        const entry = source[String(serviceId)];
        if (!entry) return [];
        if (Array.isArray(entry)) return entry.filter(Boolean);
        return [entry.primary, ...(Array.isArray(entry.fallbacks) ? entry.fallbacks : [])].filter(Boolean);
      },
    },

    webview: options.webview,

    isCancelled(cancelToken) {
      return cancellation.isCancelled(cancelToken);
    },

    log(level, message, data) {
      if (!verbose && level === "debug") return;
      if (typeof options.onLog === "function") {
        options.onLog(level, message, data);
      } else if (verbose) {
        console.error(`[anima:${addonScope || "host"}:${level}] ${message}`, data ?? "");
      }
    },
  };
}
