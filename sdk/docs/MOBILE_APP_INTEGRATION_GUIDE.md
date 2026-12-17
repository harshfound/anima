# Anima SDK & Mobile App Integration Guide (`v1.0.0` → `v1.1.0`)

> **Target Audience:** Mobile Application Engineers (Android Kotlin / Jetpack Compose / Media3 / `quickjs-kt` / `ass-media`) building a production anime streaming app powered by **Anima**.
>
> **Canonical Repository:** `https://github.com/rawsilex/anima-sdk` (`main` branch)
> **Current Platform Version:** `v1.1.0` · **Host Bridge Contract:** `apiVersion: 1` · **Manifest Schema:** `schemaVersion: 1`

---

## Table of Contents

1. [What Is Anima? (Core Philosophy & Strict App Boundary)](#1-what-is-anima-core-philosophy--strict-app-boundary)
2. [OTA Distribution Endpoints (`rawsilex/anima-sdk`)](#2-ota-distribution-endpoints-rawsilexanima)
3. [Technical Evolution: Everything Built in `v1.0.0` & `v1.1.0`](#3-technical-evolution-everything-built-in-v100--v110)
4. [The Locked 12-Addon Composable Mesh (`v1.1.0`)](#4-the-locked-12-addon-composable-mesh-v110)
5. [How Anima Works Under the Hood (QuickJS VM & Host Bridge)](#5-how-anima-works-under-the-hood-quickjs-vm--host-bridge)
6. [Complete `globalThis.AnimaHost` (`apiVersion: 1`) Android Implementation Spec](#6-complete-globalthisanimahost-apiversion-1-android-implementation-spec)
7. [SDK Data Contracts & End-to-End App Screen Flows](#7-sdk-data-contracts--end-to-end-app-screen-flows)
8. [Media3 (ExoPlayer) + `ass-media` (libass) Playback Contract](#8-media3-exoplayer--ass-media-libass-playback-contract)
9. [Diagnostics, Health Scoring & Error Handling](#9-diagnostics-health-scoring--error-handling)
10. [Principal Architect Blueprint: Native Features to Build in the Mobile App](#10-principal-architect-blueprint-native-features-to-build-in-the-mobile-app)

---

## 1. What Is Anima? (Core Philosophy & Strict App Boundary)

**Anima** is a composable, QuickJS-native anime addon platform. Instead of hardcoding anime scrapers, API parsers, or domain names inside your APK (which break every time an upstream site rotates a domain or changes an embed obfuscator), Anima packages every data/media provider as a tiny, stateless, minified **ES2022/ES2023 ESM bundle (`dist/<id>.mjs`)** delivered Over-The-Air (OTA) and executed inside an isolated **QuickJS** VM (`quickjs-kt`).

### Strict Responsibility Boundary

| Layer | Owned By | Responsibilities |
| --- | --- | --- |
| **Stateless Data & Media Providers** | **Anima (`dist/*.mjs`)** | Catalog rails, search, rich metadata, 7-day airing schedule, cross-ID reconciliation (`anilist` ↔ `mal` ↔ `kitsu` ↔ `tmdb` ↔ `tvdb` ↔ `imdb` ↔ `anidb`), episode guides, filler tags, OP/ED/recap skip timestamps, multi-server stream extraction, native & external subtitle resolution. |
| **Native Capabilities & Persistence** | **Mobile Host App (Android Kotlin)** | `AnimaHost` bridge (OkHttp/Cronet HTTP/2, `javax.crypto`, `java.util.zip`, Jsoup, Room SWR cache, OTA `manifest.json`/`mirrors.json` sync, headless/interactive WebView CF clearance), **Media3** video playback, **`ass-media` (libass)** styled subtitle rendering, **Offline Downloads**, **Continue Watching / Room History**, **OAuth Tracker Sync (AniList/MAL/Kitsu)**, **WorkManager Airing Alerts**, and UI/UX. |

> **Why this boundary matters:** Anima addons have **zero** user accounts, **zero** local database ownership, and **zero** Node.js or browser globals. All persistent user state lives cleanly in your app's Room database keyed by Anima's `CanonicalIds`, so users never lose watch history or downloads when they switch stream providers or update addons OTA.

---

## 2. OTA Distribution Endpoints (`rawsilex/anima-sdk`)

All generated artifacts are hosted directly in the repository with **jsDelivr CDN mirrors** as automatic failover:

| Artifact | Primary URL (GitHub Raw) | CDN Failover Mirror (jsDelivr) |
| --- | --- | --- |
| **Addon Manifest** | `https://raw.githubusercontent.com/rawsilex/anima-sdk/main/manifest.json` | `https://cdn.jsdelivr.net/gh/rawsilex/anima-sdk@main/manifest.json` |
| **Mirror Registry** | `https://raw.githubusercontent.com/rawsilex/anima-sdk/main/mirrors.json` | `https://cdn.jsdelivr.net/gh/rawsilex/anima-sdk@main/mirrors.json` |
| **Addon Bundle** | `https://raw.githubusercontent.com/rawsilex/anima-sdk/main/dist/<id>.mjs` | `https://cdn.jsdelivr.net/gh/rawsilex/anima-sdk@main/dist/<id>.mjs` |
| **Addon Logo (PNG)** | `https://raw.githubusercontent.com/rawsilex/anima-sdk/main/assets/logos/<id>.png` | `https://cdn.jsdelivr.net/gh/rawsilex/anima-sdk@main/assets/logos/<id>.png` |

### Mandatory OTA Security & Compatibility Check on App Startup
1. Fetch `manifest.json` (respect ETag / `If-None-Match` and cache locally in app storage).
2. Verify `manifest.schemaVersion == 1` and `manifest.minHostApi <= 1` before applying updates.
3. For each enabled addon whose `sha256` differs from the locally cached bundle:
   - Download `addon.url` (fallback to `addon.mirrors[0]` on failure/timeout).
   - Compute SHA-256 of the downloaded bytes and verify **exact hex equality** against `addon.sha256` before saving to internal storage (`filesDir/anima/bundles/<id>.mjs`). Never evaluate an unverified bundle.
4. Fetch `manifest.mirrorsUrl` (`mirrors.json`) on a background schedule respecting `mirrors.ttlSeconds` (default `3600s` / 1 hour). Hot-swapping a dead upstream domain in `mirrors.json` fixes addons immediately **without** rebuilding or re-downloading `dist/*.mjs`.

---

## 3. Technical Evolution: Everything Built in `v1.0.0` & `v1.1.0`

### What `v1.0.0` Established (Core Foundation)
1. **Unversioned Public SDK (`sdk/`):**
   - `sdk/types.ts`: Canonical domain contracts (`CanonicalId`, `CanonicalIds`, `AnimeCard`, `AnimeMeta`, `AnimeIdentity`, `EpisodeRef`, `EpisodeMeta`, `EpisodeGuide`, `SchedulePage`, `StreamSource`, `SubtitleTrack`, `SkipMarker`, `DiagnosticEvent`, `ResourceEnvelope`).
   - `sdk/bridge.ts`: Strict `globalThis.AnimaHost` (`apiVersion: 1`) native bridge contract.
   - `sdk/addon.ts`: Composable `AnimaAddon` interface covering 8 independent resources (`catalog`, `meta`, `episodes`, `mappings`, `schedule`, `streams`, `subtitles`, `skip`), `ProgressiveSink`, `SettingField` schemas, `ManifestAddon`, and `MirrorRegistry`.
2. **QuickJS-Pure Primitive Library (`src/lib/`):**
   - `net.ts`: Zero-dependency URL parser & resolver, UTF-8/Base64/Base64URL/HTML-entity codecs, per-origin circuit breakers, bounded concurrency executor.
   - `host.ts`: Chrome/134 `Sec-CH-UA*` / `Sec-Fetch-*` header builder, **base64-body Cloudflare challenge detector**, cached WebView `cf_clearance` helper with `forceRefresh`, SWR cache with singleflight request coalescing, OTA mirror lookup (`resolveMirrors`), cooperative `cancelToken` checks.
   - `identity.ts`: Cross-namespace `CanonicalIds` reconciliation, anime-aware title/season/cour/part/OVA/movie disambiguator, and `EpisodeRef` coordinate matcher (`number`, `absoluteNumber`, `seasonEpisodeNumber`).
   - `media.ts`: HLS master playlist parser & relative URI rewriter, transparent `0–1000` `healthScore` ranking engine, subtitle language normalizer, forced Signs & Songs detection, and skip marker helpers.
   - `envelope.ts`: Standardized `ResourceEnvelope<T>` + `StreamCollector` with live `ProgressiveSink` emission.
3. **OTA Mirror Registry (`mirrors.json`) & Automated Build Pipeline (`runtime/build.mjs`):**
   - esbuild ESM minification + static QuickJS purity scanner (hard-rejects Node built-ins and forbidden browser/Node globals) + real QuickJS WASM boot & method conformance verification + SHA-256 `manifest.json` generation.
4. **Initial Addons & Extractors:**
   - Core addons (`anilist`, `kitsu`, `anizip`) and initial stream addons (`kickassanime`, `anikoto`, `miruro`) plus shared extractors (`MegaPlay`, `Krussdomi`, `VidCache`).
   - **Miruro Sacred Core:** `.cx` / `.bz` / `.to` failover, Chrome/134 HTTP/2 headers, base64 Cloudflare detection + stale `cf_clearance` `forceRefresh`, XOR(`"miruro/catalog"`) + GZIP wire decoding, `/api/v1/anime?q=...&limit=15`, and strict Krussdomi `Origin`-only / no-`Referer` header scoping.

### What `v1.1.0` Elevated (Flagship Production Release)
1. **Locked 12-Addon Composable Mesh (6 Core/Utility + 6 Stream):**
   - Split monolithic utility responsibilities into clean, swappable standalone addons:
     - **`anizip`** focused purely on `mappings` + `episodes`, upgraded with live **`arm.haglund.dev`** cross-ID failover when AniZip lacks a mapping.
     - **`aniskip`** split out as a standalone `skip` addon with **`api.introdb.app`** IMDb intro fallback.
     - **`opensubtitles`** added as a standalone `subtitles` addon using the keyless OpenSubtitles v3 Stremio API (`isExternal: true`).
     - **`animefiller`** added as a standalone additive `episodes` overlay (AniPM JSON API + AnimeFillerList HTML fallback) that tags `canon` / `mixed` / `filler` / `recap` episodes without clobbering AniZip/Kitsu titles or thumbnails.
   - Expanded stream lineup from 3 to **6 flagship stream addons**:
     - Added **`animex`** (1-hop direct AniList lookup, concurrent Nero/Yuki/Sora sub+dub extraction, built-in subtitles & chapters).
     - Added **`reanime`** (direct AniList/MAL API + **FlixCloud pure-QuickJS mini-WASM i32 stack VM**, PBKDF2/AES-CBC, XOR-decoded playlists with decrypted child HLS playlists, styled `.ass` subtitles + `fontUrls`, dual-audio/softsub/hardsub, chapters).
     - Added **`gotaku`** (AES-256-GCM + HKDF-SHA256 `?k=11` sealed API + GotakuPlay unencrypted `remoteSource` HLS across `soft_sub`, `hard_sub`, `dub` + built-in skip times + HTTP 429 rate-limit reporting & capped embed concurrency).
     - Hardened **`anikoto`** (`anikototv.bz` primary origin, exhaustive multi-server MegaPlay extraction), **`kickassanime`** (all locales & servers concurrently, O(1) targeted pagination for 1000+ ep anime), and **`miruro`** (zero server truncation).
2. **Zero-Loss Exhaustive Multi-Server Extraction:**
   - Eliminated "stop at first working server" shortcuts across all 6 stream addons.
   - Every active server and audio variant resolves concurrently with **per-server fault isolation** and streams results immediately through `ProgressiveSink` (minimizing TTFS — Time To First Stream).
3. **First-Class Media Taxonomy & Zero-Loss Subtitle Pipeline:**
   - Added `StreamPresentation` (`softsub` | `hardsub` | `dub` | `dual-audio` | `multi-audio` | `raw`), deterministic `streamId`, `audioLangs`, `burnedInSubLang`, `bitrate`, `codec`, and `releaseTag` to `StreamSource`.
   - Added `sourceAddonId`, `boundStreamId`, and `isExternal` to `SubtitleTrack`.
   - Subtitles deduplicate strictly by normalized URL (never collapsing multiple English tracks like Full Dialogue `.ass` + Signs & Songs `.ass` + `.vtt` + OpenSubtitles).
   - Added `AnimeCard.logoUrl` hydrated automatically via Metahub (`https://images.metahub.space/logo/medium/<imdb>/img`) when IMDb ID is reconciled.
4. **Backward-Compatible `AnimaHost` (`apiVersion: 1`) Extensions:**
   - Added 3 optional methods to `sdk/bridge.ts` without breaking `apiVersion: 1`:
     - `crypto.aesEncryptBase64(plainBase64, keyBase64, ivBase64, mode?)`
     - `crypto.hkdfSha256Base64(ikmBase64, saltBase64, infoUtf8, keyLengthBytes)`
     - `compress.inflateBase64ToUtf8(bytesBase64)`
   - Required by **`gotaku`**; all other 11 addons work even if a host hasn't implemented them yet.
5. **Repo-Hosted Addon Logos & User-Facing Copy:**
   - Added clean 1254×1254 PNG logos for all 12 addons under `assets/logos/<id>.png`, exposed in `manifest.json` via `logoPath`, `logo` (GitHub raw), and `logoMirrors` (jsDelivr CDN).
   - Rewrote all 12 addon descriptions to clear, jargon-free copy suitable for direct display in the app's Addon Store / Settings UI.

---

## 4. The Locked 12-Addon Composable Mesh (`v1.1.0`)

`manifest.json` pre-computes `resourceIndex` sorted by `priority` (ascending = higher precedence), allowing O(1) capability routing without booting unrelated VMs.

### A. 6 Core / Utility Addons

| ID | Name | Resources | ID Prefixes | Priority | Budget | Health Tier | Technical Role & Upstream |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `anilist` | AniList | `catalog`, `meta`, `schedule` | `anilist:`, `mal:` | `10` | `6000ms` | `verified` | Primary catalog & metadata. Supports `getCatalogBatch` (1 GraphQL round-trip for 4+ home rails), 7 catalogs (`trending`, `seasonal`, `top_rated`, `popular`, `upcoming`, `movies`, `search`), and 7-day airing calendar. |
| `anizip` | AniZip | `mappings`, `episodes` | `anilist:`, `mal:`, `kitsu:`, `tmdb:`, `tvdb:`, `imdb:`, `anidb:` | `12` | `6000ms` | `verified` | Cross-ID reconciliation (`api.ani.zip` + live `arm.haglund.dev` failover) & 16:9 TVDB episode guides with titles, thumbnails, air dates, and absolute/seasonal numbering. |
| `aniskip` | AniSkip | `skip` | `anilist:`, `mal:`, `kitsu:`, `imdb:`, `tvdb:`, `tmdb:` | `14` | `4500ms` | `verified` | Standalone OP/ED/recap intervals (`api.aniskip.com` v2 via MAL ID + `api.introdb.app` fallback via IMDb ID). |
| `kitsu` | Kitsu | `catalog`, `meta`, `episodes` | `kitsu:` | `20` | `6000ms` | `verified` | Secondary catalog, metadata & episode guide via Kitsu JSON:API (`kitsu.io` + `kitsu.app` failover). |
| `opensubtitles` | OpenSubtitles | `subtitles` | `anilist:`, `mal:`, `kitsu:`, `imdb:`, `tmdb:`, `tvdb:` | `25` | `5500ms` | `verified` | Standalone external subtitle fallback (`isExternal: true`) across 14+ languages via keyless OpenSubtitles v3 Stremio API (`tt<imdb>:<season>:<ep>.json`). |
| `animefiller` | AnimeFiller | `episodes` | `anilist:`, `mal:`, `kitsu:`, `animeplanet:` | `30` | `4500ms` | `verified` | Additive episode badge overlay (`canon`, `mixed`, `filler`, `recap`) via AniPM JSON API + AnimeFillerList HTML fallback. |

### B. 6 Stream Addons

| ID | Name | Resources | ID Prefixes | Priority | Budget | Transport | Health Tier | WebView | Technical Architecture |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `animex` | AnimeX | `streams`, `subtitles`, `skip` | `anilist:` | `10` | `14000ms` | `https` | `verified` | No | 1-hop AniList lookup (`plyr.animex.one` SvelteKit devalue + `pp.animex.one` API) resolving **Nero**, **Yuki**, and **Sora** (sub & dub). Strict Krussdomi `Origin`-only headers on Sora; scoped `megaplay.buzz` headers on `mysubsplay.com` subtitles. |
| `miruro` | Miruro | `streams`, `subtitles` | `anilist:`, `mal:`, `kitsu:`, `miruro:` | `10` | `16000ms` | `http2` | `residential_only` | **Yes** | Multi-upstream aggregator (`.cx` / `.bz` / `.to`) using Chrome/134 HTTP/2, XOR+GZIP decoding, and Android WebView `cf_clearance` solving. Works reliably on residential mobile IPs; blocked on cloud datacenter IPs. |
| `reanime` | Re:Anime | `streams`, `subtitles`, `skip` | `anilist:`, `mal:` | `12` | `15000ms` | `https` | `verified` | No | Direct AniList/MAL API backed by **FlixCloud** (pure-JS mini-WASM VM + PBKDF2/AES-CBC + XOR playlist decryption). Emits `inlinePlaylist` HLS, dual-audio/softsub/hardsub, styled `.ass` subtitles + `fontUrls`, and chapter skips. |
| `gotaku` | Gotaku | `streams`, `skip` | `anilist:`, `mal:`, `kitsu:`, `gotaku:` | `14` | `15000ms` | `https` | `verified` | No | Sealed `?k=11` API (HKDF-SHA256 + AES-256-GCM + zlib inflate) + GotakuPlay unencrypted `remoteSource` HLS across `soft_sub`, `hard_sub`, and `dub`, plus native skip markers. |
| `kickassanime` | KickAssAnime | `streams`, `subtitles` | `anilist:`, `mal:`, `kitsu:`, `kaa:` | `14` | `14000ms` | `https` | `verified` | No | Direct JSON API (`kaa.lt` / `kaa.mx` / `kickassanime.am`) + Krussdomi Cat-Player across all locales with O(1) targeted pagination (`Math.ceil(ep / 100)`) for 1000+ ep anime. |
| `anikoto` | Anikoto | `streams`, `subtitles` | `anilist:`, `mal:`, `kitsu:`, `anikoto:` | `18` | `14000ms` | `https` | `verified` | No | HTML/AJAX catalog (`anikototv.bz` + `.cz`/`.to`/`.bz` mirrors) with exhaustive MegaPlay multi-server extraction across softsub, hardsub, and dub. |

---

## 5. How Anima Works Under the Hood (QuickJS VM & Host Bridge)

### Hard Sandbox Invariants
Every `dist/<id>.mjs` bundle is guaranteed by CI (`npm run verify`) to be **100% QuickJS-pure**:
- **Zero external `import`s** (self-contained single-file ESM bundle with `export default { apiVersion: 1, ... }`).
- **Zero Node/browser globals** (`fetch`, `URL`, `URLSearchParams`, `Buffer`, `process`, `TextEncoder`, `TextDecoder`, `atob`, `btoa`, `WebAssembly`, `window`, `document` are never referenced).
- **All I/O** passes through `globalThis.AnimaHost` (`apiVersion: 1`).

### Recommended `quickjs-kt` VM Boot & Invocation Pattern (Android Kotlin)

Mirroring `runtime/sandbox.mjs`, follow this exact lifecycle per addon VM:

1. **Create an Isolated QuickJS Context:**
   - Memory limit: `64–128 MB` per context (or shared runtime with `256 MB` cap).
   - Max stack size: `2 MB`.
   - Disable arbitrary filesystem/module resolution (only load the verified `dist/<id>.mjs` string).
2. **Inject Native Host Functions + `globalThis.AnimaHost` Bootstrap:**
   - Register low-level Kotlin host functions (`__anima_http_request`, `__anima_crypto_*`, `__anima_compress_*`, `__anima_html_*`, `__anima_cache_*`, `__anima_mirrors_get`, `__anima_webview_solve`, `__anima_is_cancelled`, `__anima_log`, `__anima_emit_sink`).
   - Pass complex objects across JNI as JSON strings (`JSON.stringify` / `kotlinx.serialization.json`) to avoid fragile deep object marshalling and JNI reference leaks.
   - Evaluate the thin JS bootstrap script that constructs `globalThis.AnimaHost` wrapping those native functions.
3. **Evaluate the Addon Module & Introspect Once:**
   - Load `dist/<id>.mjs` as an ES module and bind its default export to `globalThis.__ANIMA_ADDON__`.
   - Verify `apiVersion === 1`, `id`, `version`, and read `getSettingsSchema()` / `getCatalogs()` if present.
4. **Invoke Methods Asynchronously with Hard Budgets & Cancellation:**
   - Every addon method returns a JS `Promise<ResourceEnvelope<T>>`.
   - Always run QuickJS calls on a dedicated single-threaded dispatcher per VM instance (QuickJS contexts are **not** thread-safe; suspend native I/O on `Dispatchers.IO` and resume the JS promise back on the VM's single thread!).
   - Wrap every invocation in Kotlin's `withTimeoutOrNull(addon.defaultTimeoutBudgetMs)`:
     - On timeout or user navigation back, mark the `cancelToken` cancelled so in-flight OkHttp calls abort immediately (`499`) and the addon short-circuits cleanly.
   - For `resolveStreams` / `resolveSubtitles`, strip the Kotlin `sink` callback from the JSON argument, register a `sinkId`, and inject `{ emit: (ev) => __anima_emit_sink(sinkId, JSON.stringify(ev)) }` inside JS before calling the method.
5. **Drain Jobs & Dispose Cleanly:**
   - Always drain QuickJS pending microtasks after resolving/rejecting async host promises.
   - Keep an **LRU pool of 3–4 warm VMs** (never boot all 12 simultaneously on cold start) and call `close()`/`dispose()` when evicted or when the app backgrounds under memory pressure.

---

## 6. Complete `globalThis.AnimaHost` (`apiVersion: 1`) Android Implementation Spec

Your Kotlin bridge MUST match these exact method signatures and edge-case behaviors (verified against `sdk/bridge.ts` and `runtime/host.mjs`):

### 6.1 `AnimaHost.capabilities`
```json
{
  "apiVersion": 1,
  "platform": "android-quickjs",
  "supportsHttp2": true,
  "supportsSwrCache": true,
  "supportsMirrors": true,
  "supportsWebView": true,
  "supportsProgressiveSinks": true
}
```

### 6.2 `AnimaHost.http.request(url, options?)`
- **Request (`HostHttpRequest`):**
  - `method`: `"GET" | "POST" | "PUT" | "PATCH" | "DELETE" | "HEAD"` (default `"GET"`).
  - `headers`: `Record<string, string>` — send **exact headers** provided; do not silently overwrite `User-Agent`, `Referer`, or `Origin`.
  - `body`: optional UTF-8 string.
  - `timeoutMs`: clamp strictly to `[500, 30_000]` ms (default `10_000`).
  - `followRedirects`: boolean (default `true`).
  - `transport`: `"auto" | "http1" | "http2"`. Use **OkHttp 5** or **Cronet** with HTTP/2 ALPN enabled (mandatory for `miruro`).
  - `responseType`: `"utf8"` (default) or `"base64"`.
  - `cancelToken`: check `isCancelled(cancelToken)` before firing and attach an OkHttp `Call.cancel()` listener.
- **Response (`HostHttpResponse`):**
  - `ok`: `status in 200..299`
  - `status`: HTTP status code; return **`499`** if cancelled, **`504`** on timeout, **`0`** on DNS/TLS/network error. **Never throw** for HTTP 4xx/5xx responses—addons inspect `status` and `headers` (e.g., `403` + `cf-mitigated: challenge`, `429` rate limit).
  - `url`: final URL after redirects.
  - `headers`: **all keys lower-cased**. If multiple `Set-Cookie` headers arrive, join them with `"\n"` (`headers["set-cookie"]`).
  - `body`: UTF-8 string when `responseType === "utf8"`, else `""`.
  - `bodyBase64`: standard Base64 string (no line wraps! Use `Base64.NO_WRAP`) when `responseType === "base64"`, else `""`.
  - `elapsedMs`: integer duration in ms.

### 6.3 `AnimaHost.crypto`
Implement with `javax.crypto` + `java.security` + `android.util.Base64.NO_WRAP`:

| Method | Exact Behavior & Pitfalls |
| --- | --- |
| `aesDecryptUtf8(cipherB64, keyB64, ivB64, mode = "AES-CBC")` | Decrypts and returns UTF-8 string. Modes: `"AES-CBC"` → `AES/CBC/PKCS5Padding`; `"AES-GCM"` → `AES/GCM/NoPadding` with `GCMParameterSpec(128, iv)` (**16-byte auth tag is appended to the end of `cipherB64`**, which Android's `AES/GCM/NoPadding` consumes natively); `"AES-CTR"` → `AES/CTR/NoPadding`. |
| `aesDecryptBase64(cipherB64, keyB64, ivB64, mode = "AES-CBC")` | Same as above, returns Base64 (`NO_WRAP`). |
| `aesEncryptBase64(plainB64, keyB64, ivB64, mode = "AES-GCM")` | **v1.1.0 (required by `gotaku`).** Encrypts `plainB64`; for `AES-GCM`, output MUST be `ciphertext || 16-byte authTag` (which `Cipher("AES/GCM/NoPadding")` produces natively on Android). |
| `hashUtf8(alg, inputUtf8, encoding = "hex")` | `alg`: `"SHA-256"` / `"SHA-1"` / `"MD5"`. `encoding`: `"hex"` (lowercase), `"base64"` (`NO_WRAP`), `"base64url"` (`URL_SAFE or NO_PADDING or NO_WRAP`). |
| `hashBase64(alg, inputB64, encoding = "hex")` | Same over decoded Base64 bytes. |
| `hmacSha256(secretUtf8, messageUtf8, encoding = "hex")` | `Mac.getInstance("HmacSHA256")`. |
| `pbkdf2Sha256Base64(pwB64, saltB64, iterations, keyLenBytes)` | **Critical:** `passwordBase64` may be arbitrary raw bytes (not just ASCII characters—used by FlixCloud!). If `SecretKeyFactory("PBKDF2WithHmacSHA256")` rejects non-UTF8 `CharArray`, implement RFC 2898 PBKDF2-HMAC-SHA256 directly in ~25 lines using `Mac("HmacSHA256")` over raw `ByteArray`! |
| `hkdfSha256Base64(ikmB64, saltB64, infoUtf8, keyLenBytes)` | **v1.1.0 (required by `gotaku`).** Standard RFC 5869 HKDF-SHA256: Extract (`salt` empty → 32 zero bytes) + Expand using `HmacSHA256` (~20 lines in Kotlin). |
| `base64EncodeUtf8(utf8)` / `base64DecodeToUtf8(b64)` | Always `Base64.NO_WRAP` and `Charsets.UTF_8`. |

### 6.4 `AnimaHost.compress`
| Method | Exact Behavior |
| --- | --- |
| `gunzipBase64ToUtf8(bytesBase64)` | `GZIPInputStream(ByteArrayInputStream(bytes))` → UTF-8 string. |
| `xorAndGunzipToUtf8(bytesBase64, keyUtf8)` | XOR each decoded byte `i` with `keyBytes[i % keyBytes.size]` FIRST, then `GZIPInputStream` → UTF-8 string (used by `miruro`). |
| `inflateBase64ToUtf8(bytesBase64)` | **v1.1.0 (required by `gotaku`).** `InflaterInputStream` (zlib-wrapped deflate); catch `ZipException` and fall back to raw deflate `Inflater(/* nowrap = */ true)`. |

### 6.5 `AnimaHost.html`
- Backed by **Jsoup** (`org.jsoup:jsoup`).
- `select(html, cssSelector)` → `Array<{ tag: string, text: string, html: string, attrs: Record<string, string> }>` (`tag` lower-cased, `text` = `el.text()`, `html` = `el.html()`, `attrs` = map of attribute key → value).
- `selectOne(html, cssSelector)` → first matching node or `null`.

### 6.6 `AnimaHost.cache` (Room / SQLite Stale-While-Revalidate Cache)
- Scope every key automatically by `addonId` (`PRIMARY KEY (addonId, cacheKey)`).
- Columns: `addonId TEXT, cacheKey TEXT, value TEXT, storedAtMs LONG, ttlMs LONG, swrMs LONG`.
- `getEntry(key)` logic:
  - `ageMs = nowMs - storedAtMs`
  - If `ageMs > ttlMs + swrMs`: delete row and return `null`.
  - Return `{ value, storedAtMs, ttlMs, staleWhileRevalidateMs: swrMs, state: ageMs <= ttlMs ? "fresh" : "stale", ageMs }`.
- `get(key)`: returns `entry.value` **only** if `entry.state == "fresh"`, otherwise `null`.
- `set(key, value, ttlMs, swrMs = 0)` & `delete(key)`.
- Run periodic LRU/TTL pruning (e.g., cap at 5,000 rows or 50 MB).

### 6.7 `AnimaHost.mirrors`
- `get(serviceId)`: reads locally synced `mirrors.json` and returns `[entry.primary, ...entry.fallbacks]` (or `[]` if unknown).

### 6.8 `AnimaHost.webview` (Cloudflare Clearance for `miruro`)
- Required for addons with `requiresWebView: true` (`miruro`).
- `solveChallenge(url, { timeoutMs, userAgent, waitForCookie, waitForSelector })`:
  1. Launch an off-screen `android.webkit.WebView` on the main thread with JavaScript & DOM storage enabled and `settings.userAgentString = options.userAgent` (if supplied).
  2. Load `url`. Poll `CookieManager.getInstance().getCookie(url)` every 300ms until `waitForCookie` (e.g. `cf_clearance`) appears and page title is no longer `"Just a moment..."`.
  3. **Pro Tip for Turnstile Interactive Challenges:** If `cf_clearance` hasn't appeared after 4–5 seconds and Cloudflare Turnstile is detected, surface the WebView inside a clean BottomSheet/Dialog ("Verify you are human to unlock Miruro") so the user can tap the checkbox once, then auto-dismiss as soon as `cf_clearance` is captured!
  4. Return `{ ok: true, status: 200, url: currentUrl, userAgent: actualWebViewUA, cookieHeader, cookies: parsedMap }`.
  5. **Critical:** Always return the **exact `userAgent`** that the WebView used—Cloudflare binds `cf_clearance` to both IP and `User-Agent`.

### 6.9 `AnimaHost.isCancelled(cancelToken)` & `AnimaHost.log(level, message, data?)`
- `isCancelled`: reads a `ConcurrentHashMap<String, Boolean>` toggled by Coroutine cancellation.
- `log`: forward to Timber / Logcat; suppress `"debug"` in release builds.

---

## 7. SDK Data Contracts & End-to-End App Screen Flows

### Flow 1: Home Screen (Instant SWR Paint)
```text
1. Find primary catalog addon via manifest.resourceIndex.catalog[0] ("anilist").
2. If addon.supportsBatchCatalog === true:
     call anilist.getCatalogBatch({
       catalogIds: ["trending", "seasonal", "popular", "movies"],
       limit: 12,
       filter: { sfw: userSettings.sfw },
       allowStale: true
     })
   Else:
     call getCatalog(...) in parallel for each rail.
3. Render AnimeCard rails immediately (poster, banner, title, score, format, nextAiring).
4. If envelope.cache?.status === "stale", silently trigger a background refresh with allowStale: false.
```

### Flow 2: Search & Discovery
- Read `addon.catalogs` from `manifest.json` (no VM boot required to render tabs/chips!).
- Call `getCatalog({ catalogId: "search", page, limit: 20, filter: { query, season, year, format, status, genre, genres, sort, sfw } })`.
- Users can toggle between `anilist` and `kitsu` catalogs seamlessly because both return `AnimeCard` with `CanonicalId`.

### Flow 3: Weekly Airing Schedule Screen
- Lookup `manifest.resourceIndex.schedule[0]` (`"anilist"`).
- Call `getSchedule({ startUnix, endUnix, sfw: true })`.
- Render the 7-day tabs directly from `SchedulePage.byDay["MON" | "TUE" | ... | "SUN"]`.

### Flow 4: Anime Detail Screen (`composeAnimeDetail`)
Mirror `runtime/orchestrator.mjs` exactly:
```text
Step 1 — Cross-ID Reconciliation:
  Call anizip.resolveMappings({ id: card.id, ids: card.ids, allowStale: true })
  Merge returned CanonicalIds (anilist, mal, kitsu, tmdb, tvdb, imdb, anidb).

Step 2 — Parallel Metadata + Primary Episode Guide:
  Parallel:
    a) metaAddon.getMeta({ id: matchedId, ids: reconciledIds, allowStale: true })
    b) primaryEpAddon.getEpisodes({ id: matchedId, ids: reconciledIds, includeSpecials: true, includeFillerTags: false })
  Merge any extra IDs returned by meta/episodes.

Step 3 — Transparent Title Logo Hydration:
  If !meta.logoUrl && reconciledIds.imdb matches /^tt\d+$/:
    meta.logoUrl = "https://images.metahub.space/logo/medium/${reconciledIds.imdb}/img"

Step 4 — Additive Filler Overlay (Non-Blocking):
  Call animefiller.getEpisodes({ id: matchedId, ids: reconciledIds, animeTitle: meta.title, includeFillerTags: true })
  Match episodes by ep.number (or ep.absoluteNumber) and attach:
    fillerStatus ("canon" | "mixed" | "filler" | "recap"), isFiller, isRecap
  NEVER overwrite AniZip/Kitsu episode titles, thumbnails, or synopses!

Step 5 — Build AnimeIdentity:
  Construct AnimeIdentity { id, ids: reconciledIds, title, titles, format, year, season, episodeCount }
  and pass it downstream to the Player Screen.
```

### Flow 5: Episode Playback Screen (`resolvePlayback`)
```text
Step 1 — Construct EpisodeRef:
  From the selected EpisodeMeta, construct:
  EpisodeRef { number, absoluteNumber, seasonNumber, seasonEpisodeNumber, kind, durationSeconds }

Step 2 — Filter Enabled Addons via manifest.resourceIndex:
  - Stream addons: resourceIndex.streams filtered by user-enabled & matching idPrefixes.
  - Standalone skip addons: resourceIndex.skip NOT in streamAddons (i.e. "aniskip").
  - Standalone external subtitle addons: resourceIndex.subtitles without "streams" (i.e. "opensubtitles").

Step 3 — Parallel Fan-Out with ProgressiveSink (Minimum TTFS):
  Launch all coroutines in parallel with per-addon withTimeoutOrNull(addon.defaultTimeoutBudgetMs):
  - streamAddon.resolveStreams({ anime: identity, episode: episodeRef, category: "all" | "sub" | "dub", settings, sink })
  - aniskip.getSkipMarkers({ id, ids, episodeNumber, episodeLengthSeconds })
  - opensubtitles.resolveSubtitles({ anime: identity, episode: episodeRef, preferredLanguages })

Step 4 — React to Live ProgressiveSink Events:
  - "source":     Deduplicate by (url|addonId|server|presentation|category|quality).
                  As soon as the first healthy source matching user's sub/dub preference arrives,
                  start Media3 playback immediately while remaining servers populate the server drawer!
  - "subtitle":   Add to live subtitle picker (re-sorted by zero-loss ranking).
  - "skip":       Feed directly into player skip-button overlay.
  - "diagnostic": Log/inspect for troubleshooting or WebView fallback triggers.
  - "progress":   Update subtle server-discovery progress indicator in the source picker sheet.
```

---

## 8. Media3 (ExoPlayer) + `ass-media` (libass) Playback Contract

Getting these 5 rules right is the difference between a rock-solid player and random `403 Forbidden` / broken subtitle failures:

### Rule 1: Strict Header Truthfulness (CRITICAL)
- Create a dedicated `DefaultHttpDataSource.Factory()` per `StreamSource` and per `SubtitleTrack` with **exact** `source.headers` / `subtitle.headers`:
  ```kotlin
  val dataSourceFactory = DefaultHttpDataSource.Factory()
      .setDefaultRequestProperties(source.headers)
      .setAllowCrossProtocolRedirects(true)
  ```
- **NEVER inject a default `Referer`, `Origin`, or app-level `User-Agent`** that was not declared in `source.headers`!
  - *Why?* **Krussdomi** (`kickassanime`, `animex` Sora, `miruro`) requires `Origin: https://krussdomi.com` and **actively returns HTTP 403 if a `Referer` header is sent**.
  - *Why?* **AnimeX** subtitles on `mysubsplay.com` require `Referer: https://megaplay.buzz/` (already provided in `subtitle.headers`).
- If `source.headers["User-Agent"]` exists, pass it via `.setUserAgent(ua)` (don't let Media3 overwrite it with `ExoPlayerLib/...`).

### Rule 2: `inlinePlaylist` & `data:` URI HLS Support (CRITICAL for `reanime` / FlixCloud)
- Some extractors (notably **`reanime` / FlixCloud**) XOR-decrypt the HLS master playlist and child video/audio playlists inside QuickJS and place the decrypted `#EXTM3U` text in `source.inlinePlaylist` (with child playlists embedded as `data:application/vnd.apple.mpegurl;base64,...` URIs pointing to real HTTPS `.ts`/`.m4s` segment URLs).
- **How to feed this to Media3 cleanly:**
  - **Best Pattern (Local Loopback HTTP Server on `127.0.0.1`):**
    1. When `source.inlinePlaylist != null`, register the playlist under an ephemeral localhost route (e.g. `http://127.0.0.1:<port>/anima/<streamId>/master.m3u8`).
    2. Rewrite any `data:application/vnd.apple.mpegurl;base64,<b64>` lines inside `inlinePlaylist` into sibling localhost URLs (`/anima/<streamId>/child_0.m3u8`) served by the same loopback handler (Media3's `HlsMediaSource` handles `http://127.0.0.1` natively with zero `DataUri` quirks!).
    3. Keep all actual media segment URLs (`https://...`) untouched so Media3 fetches segment bytes directly over HTTPS using `source.headers`.
  - Clear ephemeral playlist entries when playback ends.

### Rule 3: First-Class `StreamPresentation` UI & Auto-Selection
Every `StreamSource` declares:
- `presentation`: `"softsub"` | `"hardsub"` | `"dub"` | `"dual-audio"` | `"multi-audio"` | `"raw"`
- `audioLangs`: e.g. `["ja"]`, `["en"]`, `["ja", "en"]`
- `burnedInSubLang`: e.g. `"en"` when `presentation == "hardsub"`
- `quality`: `"4K"` | `"1440p"` | `"1080p"` | `"720p"` | `"480p"` | `"360p"` | `"auto"`
- `healthScore`: `0–1000` (higher is better)

**Player Behavior:**
- Group or badge servers cleanly using `addonId`, `server`, `presentation`, `quality`, and `codec`/`releaseTag`.
- For `"dual-audio"` / `"multi-audio"` streams, auto-select the user's preferred audio track (`"ja"` for Sub mode, `"en"` for Dub mode) via Media3's `TrackSelectionParameters.setPreferredAudioLanguage(...)`.
- For `"hardsub"` streams where `burnedInSubLang` matches the user's subtitle language, **disable** overlay soft subtitles by default so subtitles don't double-render on top of burned-in text!

### Rule 4: Zero-Loss Subtitle & `ass-media` (libass) Integration
Never collapse multiple tracks sharing the same language. Apply Anima's exact priority when auto-selecting the default track for an active `StreamSource`:
1. **Exact Stream Binding:** Prefer tracks where `track.boundStreamId == activeSource.streamId` (guaranteed frame-accurate sync with that server's video cut).
2. **Native Over External:** Prefer `track.isExternal == false` (provider-native) over `isExternal == true` (OpenSubtitles fallback).
3. **Full Dialogue Over Forced:** Prefer `track.language == userLang && !track.isForced` over `isForced == true` (Signs & Songs tracks—auto-enable forced S&S only when the user is watching in **Dub** mode!).
4. **Styled Format Priority:** `.ass` > `.ssa` > `.vtt` > `.srt`.
5. **libass Font Preloading (`fontUrls`):** When `track.fontUrls` is non-empty (e.g. `reanime` styled `.ass`), download and attach those fonts to `ass-media` / libass before rendering frames so anime typesetting, signs, and karaoke display with original typography.
6. Always fetch subtitle files & fonts with `track.headers`.

### Rule 5: Skip Markers & Mid-Stream Expiry Recovery
- **Skip Markers (`SkipMarker`):** Show a non-intrusive `"Skip Intro"` / `"Skip Outro"` / `"Skip Recap"` pill when `player.currentPosition` enters `[startSeconds * 1000, endSeconds * 1000]` (or auto-seek to `endSeconds * 1000` if user enabled Auto-Skip).
- **Token Expiry (`expiresAtMs`) & Automatic Failover:**
  - If `source.expiresAtMs != null && System.currentTimeMillis() > source.expiresAtMs`, re-resolve the addon before playing.
  - If Media3 hits an unrecoverable HTTP `403` / `404` / `410` / `5xx` during initial buffering, **silently fail over** to the next highest-`healthScore` source in the queue before surfacing an error to the user.

---

## 9. Diagnostics, Health Scoring & Error Handling

### Transparent `healthScore` Formula (`0–1000`, higher = better)
Computed in `src/lib/media.ts`:
- **Resolution base:** `4K` (620) · `1440p` (580) · `1080p` (540) · `auto` (490) · `720p` (440) · `480p` (360) · `360p` (280)
- **Presentation bonus:** `softsub` (+110) · `dual-audio`/`multi-audio` (+105) · `dub` (+85) · `hardsub` (+55) · `raw` (+45)
- **Container bonus:** `hls` (+70) · `mp4` (+45) · `dash` (+35)
- **Extra bonuses:** Styled `.ass` subtitles (+35), multi-audio tracks (+25), provider/server preference bias, minus measured latency penalty.

### How the Mobile App Should React to `DiagnosticCode`

| `DiagnosticCode` | Meaning | Recommended Mobile App Action |
| --- | --- | --- |
| `CLOUDFLARE_CHALLENGE` / `ANTI_BOT_REQUIRED` | Upstream requested JS/Turnstile verification (e.g. `miruro`). | Trigger `AnimaHost.webview.solveChallenge(...)` (headless first, interactive dialog if Turnstile blocks). |
| `RATE_LIMITED` | Upstream returned HTTP `429` (e.g. `gotaku` burst). | Back off silently; let sibling stream addons serve playback; show "Temporarily rate-limited" in diagnostics drawer if user inspects. |
| `BUDGET_EXCEEDED` / `TIMEOUT` | Addon didn't finish within `defaultTimeoutBudgetMs`. | Cancel `cancelToken`, keep already-emitted `ProgressiveSink` streams, don't block player. |
| `CIRCUIT_OPEN` | Per-origin circuit breaker tripped after repeated failures. | Skip origin temporarily; surface retry button only if ALL stream addons failed. |
| `KEY_EXPIRED` / `SEGMENT_BLOCKED` | Signed CDN URL expired or rejected headers. | Auto-failover to next `StreamSource` or re-run `resolveStreams` once with `allowStale: false`. |
| `NO_MATCH` / `NO_EPISODES` / `NO_SERVERS` | Addon doesn't carry that anime/episode yet. | Ignore silently when other addons returned streams; show empty state only if total `sources.isEmpty()`. |
| `ID_UNMAPPED` | Cross-ID missing (e.g. brand-new show lacks IMDb for OpenSubtitles). | Graceful degradation (skip external subtitles without error banner). |
| `EXTRACTOR_BROKEN` / `UPSTREAM_DOWN` | Upstream site changed structure or returned 5xx. | Trigger background check for fresh `mirrors.json` / `manifest.json` OTA update! |

---

## 10. Principal Architect Blueprint: Native Features to Build in the Mobile App

Since Anima deliberately keeps user persistence, downloads, and trackers out of addons, here is the recommended production architecture for the Android mobile app built on top of Anima:

### 10.1 Offline Episode Downloads (HLS + Subtitles + Fonts + Resume)
Downloading anime from multi-server HLS addons has 4 specific gotchas—design around them from day one:
1. **Use Media3 `DownloadManager` + `HlsDownloader` backed by `StandaloneDatabaseProvider` & `SimpleCache`:**
   - Pass a custom `DataSource.Factory` that injects the exact `source.headers` stored alongside the download job.
   - **Handling `inlinePlaylist` (Re:Anime / FlixCloud):** Feed the localhost loopback master/child `.m3u8` URL (from Section 8 Rule 2) into `DownloadHelper.forMediaItem(...)`, or write a small custom Kotlin HLS segment downloader that parses the decrypted `#EXTM3U`, downloads `.ts`/`.m4s` segments concurrently (4 threads) to `filesDir/downloads/<canonicalId>/<ep>/`, and rewrites the local `.m3u8` with relative local file paths (`seg_0001.ts`).
   - *Advantage of local rewritten `.m3u8` + folder:* Zero risk of `SimpleCache` eviction corrupting long downloads, works identically for both regular HTTPS HLS and FlixCloud `inlinePlaylist` streams, and makes deleting an episode an atomic `dir.deleteRecursively()`.
2. **Bundle Subtitles & `.ass` Fonts Inside the Episode Folder:**
   - Whenever a user downloads an episode, download the selected (and default English) `SubtitleTrack` files using `track.headers` plus all `track.fontUrls` into the same episode directory, storing local paths in Room (`DownloadedEpisodeEntity`).
   - That way offline playback retains full `ass-media` styled subtitles with zero internet required.
3. **Handling Expiring Tokens (`expiresAtMs`) on Paused/Resumed Downloads:**
   - Save `(animeIdentityJson, episodeRefJson, addonId, server, presentation, quality)` in `DownloadJobEntity`.
   - If a download pauses overnight and resumes with HTTP `403`/`410`, automatically re-invoke `addon.resolveStreams(...)` for that exact `addonId`/`server`/`presentation`, refresh the segment URLs + headers, and resume from the last completed segment index!
4. **Foreground Service + Constraints:**
   - Run downloads via Android `WorkManager` / `DownloadService` (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) with user toggles for Wi-Fi-only, max parallel downloads (recommend `2`), and default quality (`1080p` / `720p`).

### 10.2 Continue Watching, History & Library (Room DB)
- **Key Everything on `CanonicalIds`, Never on Provider Slugs:**
  - Store `primaryId` (e.g. `anilist:154587`), plus indexed columns `anilistId`, `malId`, `kitsuId`, `imdbId`.
  - When a user watches Ep 1 on `animex` and Ep 2 on `reanime` or `gotaku`, progress stays 100% unified.
- **Per-Anime Playback Memory (`AnimePlaybackPrefsEntity`):**
  - Remember the user's last chosen `(addonId, server, presentation, audioLang, subtitleLang)` per anime so Episode 2 auto-selects their preferred source/audio/sub instantaneously.
- **Smart Completion Logic:**
  - Mark episode watched when `positionMs >= durationMs * 0.85` OR when the user reaches an `"outro"` `SkipMarker.startSeconds`.
  - Record `lastPositionMs` every 5 seconds and on `onPause` / `onStop` (debounced to Room).

### 10.3 OAuth Tracker Sync (AniList · MyAnimeList · Kitsu)
- Implement OAuth2 PKCE natively using AndroidX Browser (`CustomTabsIntent`) + deep link redirect URI, storing tokens in `EncryptedSharedPreferences` / Android Keystore.
- Because every Anima `AnimeDetail` already reconciles `CanonicalIds` (`anilist`, `mal`, `kitsu`) via `anizip` + `arm`, updating progress after watching an episode is a single native API mutation—no fragile title-matching needed.
- Queue tracker mutations in a Room `SyncOutboxEntity` drained by `WorkManager` (`NetworkType.CONNECTED`) so offline watches sync automatically once back online.

### 10.4 Airing Notifications & Seasonal Watchlist Alerts
- Schedule a `PeriodicWorkRequest` (every 6–12 hours, `NetworkType.CONNECTED`, battery-not-low) that calls `anilist.getSchedule(...)` inside QuickJS, cross-references with the user's "Currently Watching" Room table (`anilistId`), and schedules exact `WorkManager` / `AlarmManager` notifications using `ScheduleEntry.airingAtUnix` (`"Frieren Episode 12 is now airing!"` → deep-links directly to detail/player).

### 10.5 Addon Store, Health Badges & Dynamic Settings UI
- Build your **Extensions / Addons** screen purely data-driven from `manifest.json`:
  - Render each addon's `logo` (with `logoMirrors[0]` Coil/Glide fallback), `name`, `version`, `description`, `resources`, and `healthTier` badge (`verified` = green, `residential_only` = amber note "Uses on-device browser check when needed").
  - Allow users to **enable/disable** individual addons and **reorder priority** (override `manifest.json` priority locally so a user's favorite provider starts first).
  - Call `addon.getSettingsSchema()` and auto-generate a Material 3 preference screen from `SettingField` (`select`, `toggle`, `text`, `number`, grouped by `field.group`), persisting values in DataStore and passing them into `req.settings` on every call.

### 10.6 Mobile Performance, Memory & Battery Guardrails
- **Cold Start Speed (< 300ms Home Paint):** Load cached Room SWR data (`allowStale = true`) before booting any QuickJS VM; boot `anilist` lazily on a background thread.
- **Bounded QuickJS Pool:** Never instantiate all 12 QuickJS VMs at once. Keep an LRU pool of max `4` warm VMs (stream addons take ~30–70 KB of JS each, ~5–15 MB QuickJS heap).
- **Aggressive Cancellation:** Tie every screen's `viewModelScope` to a Anima `cancelToken`. If the user taps Back while 6 stream addons are still extracting, immediately cancel all in-flight OkHttp calls and reject pending host promises to save battery and data.
- **OkHttp Connection Pooling & DNS:** Share a single `OkHttpClient` singleton across `AnimaHost.http` (and a separate client or custom header interceptor for Media3 so player headers never leak into addon API calls), with optional Cloudflare/Google DoH (`okhttp-dnsoverhttps`) to bypass ISP DNS blocks on anime domains.
- **Pre-Warm Next Episode:** When playback passes 75% of Episode `N`, optionally prefetch `resolvePlayback(identity, N + 1)` with low priority so tapping **"Next Episode"** achieves near-instant `< 200ms` TTFS!

---

## Quick Verification Commands (For Reference & Testing)

If the mobile team wants to test real addon outputs, inspect exact JSON envelopes, or verify Media3 segment headers on a laptop before coding Kotlin parsers:

```bash
npm install
npm run verify                                        # Typecheck + build + QuickJS purity + 24 unit/sandbox/compose tests + doctor
npm run test:live                                     # Live 12-addon E2E inside QuickJS WASM + real Media3 segment verification
npm run cli -- compose anilist:154587 --ep=1 --streams --verify
npm run cli -- mirrors                                # Inspect live OTA mirrors.json endpoints
npm run dev                                           # Local OTA server & QuickJS inspector UI on http://localhost:3000
```
