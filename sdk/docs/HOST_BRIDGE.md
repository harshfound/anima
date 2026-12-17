# Android Kotlin Host Bridge Contract (`AnimaHost`)

Anima addons execute inside Android's `quickjs-kt` (ES2023) VM with zero Node.js or browser globals. The host app injects `globalThis.AnimaHost` (`apiVersion = 1`) before evaluating any `dist/<id>.mjs` module.

---

## 1. Bridge Surface (`globalThis.AnimaHost`)

| Namespace | Methods | Recommended Android Implementation |
| --- | --- | --- |
| `capabilities` | `{ apiVersion: 1, platform: "android-quickjs", supportsHttp2, supportsSwrCache, supportsMirrors, supportsWebView, supportsProgressiveSinks }` | Static host descriptor |
| `http` | `request(url, { method, headers, body, timeoutMs, followRedirects, transport, responseType, cancelToken })` | OkHttp 5 or Cronet with HTTP/2 ALPN, clamped timeouts `[500, 30000]`, lower-cased response headers (join multi `set-cookie` with `\n`), `499` if cancelled, `504` on timeout |
| `crypto` | `aesDecryptUtf8`, `aesDecryptBase64`, `aesEncryptBase64?`, `hashUtf8`, `hashBase64`, `hmacSha256`, `pbkdf2Sha256Base64`, `hkdfSha256Base64?`, `base64EncodeUtf8`, `base64DecodeToUtf8` | `javax.crypto.Cipher` (`AES/CBC/PKCS5Padding`, `AES/GCM/NoPadding`, `AES/CTR/NoPadding`), `MessageDigest`, `Mac` (RFC 5869 HKDF-SHA256), `SecretKeyFactory("PBKDF2WithHmacSHA256")`, `android.util.Base64` |
| `compress` | `gunzipBase64ToUtf8`, `inflateBase64ToUtf8?`, `xorAndGunzipToUtf8(bytesBase64, keyUtf8)` | `GZIPInputStream`, `InflaterInputStream` (zlib deflate with raw-deflate fallback), XOR byte-by-byte modulo key length |
| `html` | `select(html, cssSelector)`, `selectOne(html, cssSelector)` | Jsoup (`Jsoup.parse(html).select(cssSelector)`) returning `{ tag, text, html, attrs }` |
| `cache` | `get(key)`, `getEntry(key)`, `set(key, value, ttlMs, staleWhileRevalidateMs)`, `delete(key)` | Room/SQLite table keyed by `(addonId, key)` storing `(value, storedAtMs, ttlMs, swrMs)`. `get` returns fresh only; `getEntry` returns `"fresh"` when `age <= ttlMs`, `"stale"` when `ttlMs < age <= ttlMs + swrMs`, else `null` |
| `mirrors` | `get(serviceId): string[]` | Background-synced OTA `mirrors.json` (respecting `ttlSeconds`), returning `[entry.primary, ...entry.fallbacks]` |
| `webview?` | `{ available: boolean, solveChallenge(url, { timeoutMs, userAgent, waitForCookie, waitForSelector }) }` | Headless `android.webkit.WebView` + `CookieManager` resolving Cloudflare `cf_clearance` cookies and returning `{ ok, status, url, userAgent, cookieHeader, cookies }` |
| `isCancelled` | `isCancelled(cancelToken): boolean` | Backed by Coroutine `Job.isActive` / `CancellationSignal` map |
| `log` | `log(level, message, data?)` | Structured logger (Timber / Logcat), filtered in release builds |

> **v1.1.0 Backward Compatibility:** `aesEncryptBase64`, `hkdfSha256Base64`, and `inflateBase64ToUtf8` are optional additions on `apiVersion: 1` (required by `gotaku`). Existing `apiVersion: 1` hosts continue loading all other addons seamlessly; implementing all three unlocks Gotaku's sealed API and unencrypted HLS playback.

---

## 2. Progressive Stream Sink (`ProgressiveSink`)

When invoking `resolveStreams(req)` or `resolveSubtitles(req)` from Kotlin:
1. Pass a host callback wrapper for `req.sink.emit(event)` that pushes deserialized `ProgressiveEvent`s into a Kotlin `Channel` / `MutableSharedFlow`.
2. Emit `source` events to the player queue immediately so Media3 can buffer the highest-`healthScore` healthy stream (minimum TTFS) while slower addons finish.
3. Cancel the addon's `cancelToken` and enforce `defaultTimeoutBudgetMs` via `withTimeoutOrNull` so a stalled upstream never blocks UI state.

---

## 3. Media3 + `ass-media` Header & Subtitle Contract

- **Exact Headers Only:** Construct `DefaultHttpDataSource.Factory().setDefaultRequestProperties(source.headers)` for each `StreamSource` and `SubtitleTrack`. Never inject default `Referer`, `Origin`, or app-level `User-Agent` headers that weren't declared by the addon.
- **Inline Playlists:** If `source.inlinePlaylist` is populated (e.g. XOR-decoded FlixCloud manifests), serve it to Media3 via an in-memory `DataSource` or local loopback URI while forwarding `source.headers` for media playlists and segments.
- **Presentation & Audio Switching:** Use `source.presentation` (`softsub` / `hardsub` / `dub` / `dual-audio` / `multi-audio` / `raw`), `source.audioLangs`, and `source.burnedInSubLang` to render accurate player badges and auto-select preferred audio tracks.
- **Subtitle Rendering (`ass-media` / libass):** Match `track.boundStreamId === activeSource.streamId` first for guaranteed sync, prefer `isExternal === false` over external tracks, prefer `.ass`/`.ssa` with `!isForced` for full dialogue styling, and preload `track.fontUrls` when present.
- **OTA Verification:** Before loading any downloaded `dist/<id>.mjs`, verify its SHA-256 digest against `manifest.json` and check `manifest.minHostApi <= 1`.
