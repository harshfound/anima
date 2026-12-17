/**
 * Anima Host Bridge Contract (`globalThis.AnimaHost`)
 *
 * Implemented natively in Kotlin on Android (`quickjs-kt` + OkHttp/Cronet HTTP/2 +
 * javax.crypto + java.util.zip + Jsoup + Room/SQLite SWR Cache + OTA mirrors.json +
 * Coroutine cancellation + headless WebView) and mirrored in Node.js by `runtime/host.mjs`.
 *
 * HARD SANDBOX INVARIANT:
 * Compiled addon bundles (`dist/*.mjs`) MUST NOT reference Node.js or browser globals
 * (`fetch`, `URL`, `URLSearchParams`, `Buffer`, `process`, `atob`, `btoa`,
 * `TextEncoder`, `TextDecoder`, `crypto`, `WebAssembly`).
 */

export type HttpMethod = "GET" | "POST" | "PUT" | "PATCH" | "DELETE" | "HEAD";
export type HttpTransportHint = "auto" | "http1" | "http2";

export interface HostHttpRequest {
  method?: HttpMethod;
  headers?: Record<string, string>;
  body?: string;
  /** Per-request timeout in ms (host clamps to [500, 30000]). */
  timeoutMs?: number;
  followRedirects?: boolean;
  transport?: HttpTransportHint;
  responseType?: "utf8" | "base64";
  cancelToken?: string;
}

export interface HostHttpResponse {
  ok: boolean;
  status: number;
  /** Final URL after redirects (or requested URL if redirects disabled). */
  url: string;
  /** Lower-cased response headers. Multiple Set-Cookie values joined with `\n`. */
  headers: Record<string, string>;
  /** UTF-8 body when responseType === "utf8", otherwise "". */
  body: string;
  /** Standard Base64 body when responseType === "base64", otherwise "". */
  bodyBase64: string;
  elapsedMs: number;
}

export type AesMode = "AES-CBC" | "AES-GCM" | "AES-CTR";
export type HashAlgorithm = "SHA-256" | "SHA-1" | "MD5";
export type DigestEncoding = "hex" | "base64" | "base64url";

export interface HostCryptoBridge {
  aesDecryptUtf8(
    cipherBase64: string,
    keyBase64: string,
    ivBase64: string,
    mode?: AesMode
  ): Promise<string> | string;
  aesDecryptBase64(
    cipherBase64: string,
    keyBase64: string,
    ivBase64: string,
    mode?: AesMode
  ): Promise<string> | string;
  aesEncryptBase64?(
    plainBase64: string,
    keyBase64: string,
    ivBase64: string,
    mode?: AesMode
  ): Promise<string> | string;
  hashUtf8(
    algorithm: HashAlgorithm,
    inputUtf8: string,
    encoding?: DigestEncoding
  ): Promise<string> | string;
  hashBase64(
    algorithm: HashAlgorithm,
    inputBase64: string,
    encoding?: DigestEncoding
  ): Promise<string> | string;
  hmacSha256(
    secretUtf8: string,
    messageUtf8: string,
    encoding?: DigestEncoding
  ): Promise<string> | string;
  pbkdf2Sha256Base64(
    passwordBase64: string,
    saltBase64: string,
    iterations: number,
    keyLengthBytes: number
  ): Promise<string> | string;
  hkdfSha256Base64?(
    ikmBase64: string,
    saltBase64: string,
    infoUtf8: string,
    keyLengthBytes: number
  ): Promise<string> | string;
  base64EncodeUtf8(utf8: string): string;
  base64DecodeToUtf8(base64: string): string;
}

export interface HostCompressionBridge {
  gunzipBase64ToUtf8(bytesBase64: string): Promise<string> | string;
  xorAndGunzipToUtf8(bytesBase64: string, keyUtf8: string): Promise<string> | string;
  inflateBase64ToUtf8?(bytesBase64: string): Promise<string> | string;
}

export interface HtmlNode {
  tag: string;
  text: string;
  html: string;
  attrs: Record<string, string>;
}

export interface HostHtmlBridge {
  select(html: string, cssSelector: string): HtmlNode[];
  selectOne(html: string, cssSelector: string): HtmlNode | null;
}

export interface HostCacheEntry {
  value: string;
  storedAtMs: number;
  ttlMs: number;
  staleWhileRevalidateMs: number;
  state: "fresh" | "stale";
  ageMs: number;
}

export interface HostCacheBridge {
  /** Reads a fresh UTF-8 value scoped to the calling addon, or null if absent/stale/expired. */
  get(key: string): Promise<string | null> | string | null;
  /** Reads a fresh OR stale-within-SWR-window entry; returns null when absent or hard-expired. */
  getEntry(key: string): Promise<HostCacheEntry | null> | HostCacheEntry | null;
  set(
    key: string,
    value: string,
    ttlMs: number,
    staleWhileRevalidateMs?: number
  ): Promise<void> | void;
  delete(key: string): Promise<void> | void;
}

export interface HostMirrorBridge {
  /**
   * Returns ordered candidate origins for `serviceId` from the live OTA `mirrors.json`
   * registry (primary followed by fallbacks). Empty array if the service is unregistered.
   */
  get(serviceId: string): string[];
}

export interface WebViewChallengeOptions {
  timeoutMs?: number;
  userAgent?: string;
  waitForCookie?: string;
  waitForSelector?: string;
}

export interface WebViewChallengeResult {
  ok: boolean;
  status: number;
  url: string;
  userAgent: string;
  cookieHeader: string;
  cookies: Record<string, string>;
  html?: string;
  error?: string;
}

export interface HostWebViewBridge {
  readonly available: boolean;
  solveChallenge(
    url: string,
    options?: WebViewChallengeOptions
  ): Promise<WebViewChallengeResult>;
}

export type HostLogLevel = "debug" | "info" | "warn" | "error";

export interface HostCapabilities {
  readonly apiVersion: 1;
  readonly platform: "android-quickjs" | "node-quickjs" | "node-host";
  readonly supportsHttp2: boolean;
  readonly supportsSwrCache: boolean;
  readonly supportsMirrors: boolean;
  readonly supportsWebView: boolean;
  readonly supportsProgressiveSinks: boolean;
}

export interface AnimaHostBridge {
  readonly apiVersion: 1;
  readonly capabilities: HostCapabilities;
  http: {
    request(url: string, options?: HostHttpRequest): Promise<HostHttpResponse>;
  };
  crypto: HostCryptoBridge;
  compress: HostCompressionBridge;
  html: HostHtmlBridge;
  cache: HostCacheBridge;
  mirrors: HostMirrorBridge;
  webview?: HostWebViewBridge;
  isCancelled?(cancelToken?: string): boolean;
  log(level: HostLogLevel, message: string, data?: Record<string, unknown>): void;
}

declare global {
  // eslint-disable-next-line no-var
  var AnimaHost: AnimaHostBridge | undefined;
}
