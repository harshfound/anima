# Changelog

All notable changes to **Anima** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and adheres to [Semantic Versioning 2.0.0](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.2.0] - 2026-12-17

### Changed
- **AniList (`anilist@1.2.0`):** Updated `getSchedule` to paginate automatically across `hasNextPage` pages (up to 6 pages / 300 airing entries) for multi-day schedule queries so later days of 7-day and 14-day horizons populate completely.

## [1.1.1] - 2026-12-14

### Fixed
- **Miruro (`miruro@1.1.1`):** Fixed live `/api/v1/anime/:id/episodes/:ep/play` payload extraction to parse Miruro's actual `tracks: [{ track, providers: [{ provider, servers, subtitles, intro, outro, recap }] }]` wire format (while keeping legacy `providers` map fallback), unwrapped array-encoded `external_ids` in `/api/v1/anime`, passed explicit subtitle `format`, added `www.miruro.tv` fallback, avoided double-tripping circuit breakers on CF challenges, and increased timeout budget to 24s for interactive Turnstile clearance.
- **AnimeX (`animex@1.1.1`):** Scoped `zuna` (`hls.dramahot.top`) playlist/segment requests without `Referer` or `Origin` headers (eliminating HTTP 403 failures).
- **KickAssAnime (`kickassanime@1.1.1`):** Derived release `year` from `start_date` when `year` is absent, normalized malformed `https:////` protocol-relative URLs in `resolveUrl`, and increased transient circuit failure threshold to avoid prematurely locking out valid mirrors.
- **Gotaku (`gotaku@1.1.1`) & Re:Anime (`reanime@1.1.1`):** Reduced Gotaku embed concurrency to avoid anti-bot rate limits (now classified as `ANTI_BOT_REQUIRED`), added transient `HTTP 0` retry in FlixCloud embed fetches, and increased Re:Anime timeout budget to 18s.

## [1.1.0] - 2026-12-14

### Added
- **Locked 12-Addon Composable Mesh:**
  - **6 Core / Utility Addons:** `anilist`, `kitsu`, `anizip` *(with live `arm.haglund.dev` cross-ID failover)*, `aniskip` *(standalone OP/ED/recap timestamps with `api.introdb.app` IMDb fallback)*, `opensubtitles` *(standalone external subtitle provider via keyless OpenSubtitles v3 Stremio API)*, and `animefiller` *(standalone canon/mixed/filler/recap episode overlay via AniPM + AnimeFillerList fallback)*.
  - **6 Stream Addons:** `reanime` *(FlixCloud pure-QuickJS mini-WASM VM + PBKDF2/AES-CBC + XOR playlist + styled `.ass` fonts + chapters)*, `animex` *(1-hop AniList SvelteKit devalue + concurrent Nero/Yuki/Sora sub & dub extraction with strict Krussdomi Origin-only scoping)*, `gotaku` *(AES-256-GCM/HKDF `?k=11` sealed API + GotakuPlay unencrypted `remoteSource` HLS + skip markers)*, `anikoto` *(updated `anikototv.bz` primary origin, exhaustive multi-server extraction)*, `kickassanime` *(exhaustive multi-locale Krussdomi Cat-Player)*, and `miruro` *(preserved residential/WebView HTTP/2 core with zero server truncation)*.
- **First-Class Media Taxonomy & Zero-Loss Subtitle Pipeline:**
  - Added `StreamPresentation` (`softsub`, `hardsub`, `dub`, `dual-audio`, `multi-audio`, `raw`), `streamId`, `audioLangs`, `burnedInSubLang`, `bitrate`, `releaseTag`, and `AnimeCard.logoUrl` (Metahub logo hydration) to `sdk/types.ts`.
  - Added `sourceAddonId`, `boundStreamId`, and `isExternal` to `SubtitleTrack`, preserving all distinct tracks per language, keeping provider-native synced `.ass`/`.vtt` tracks ranked ahead of external subtitles, and attaching `fontUrls` for `ass-media`.
- **Backward-Compatible `AnimaHost` (`apiVersion: 1`) Crypto & Compression Extensions:** Added optional `crypto.aesEncryptBase64`, `crypto.hkdfSha256Base64`, and `compress.inflateBase64ToUtf8` to `sdk/bridge.ts`, `runtime/host.mjs`, and `runtime/sandbox.mjs`.
- **Orchestrator & Runtime Upgrades:** Added additive `animefiller` overlay onto primary episode guides, parallel standalone `aniskip` + `opensubtitles` fan-out, and `ttfsMs` (time-to-first-stream) tracking.

## [1.0.0] - 2026-12-13

### Added
- **Anima SDK (`sdk/`):** Clean, unversioned TypeScript contracts for composable anime addons (`catalog`, `meta`, `episodes`, `mappings`, `schedule`, `streams`, `subtitles`, `skip`), `CanonicalIds`, `AnimeIdentity`, `EpisodeRef`, `ProgressiveSink`, `StreamSource` (`healthScore` 0–1000), `SubtitleTrack` (`isForced`, `fontUrls`), and `AnimaHostBridge` (`apiVersion: 1`).
- **OTA Mirror Registry (`mirrors.json`):** Schema-validated live service origin and failover registry exposed to addons via `AnimaHost.mirrors.get(serviceId)` with baked-in fallback safety.
- **QuickJS-Pure Core (`src/lib/`):** Zero-dependency URL parser/resolver, UTF-8/Base64/HTML-entity codecs, per-origin circuit breakers, bounded concurrency, Chrome/134 header builder, base64-body Cloudflare detection & WebView clearance caching, SWR cache with singleflight coalescing, anime-aware season/cour/part/movie disambiguation, HLS master parser, health scoring, and subtitle normalization.
- **Shared Video-Host Extractors (`src/extractors/`):** MegaPlay (multi-origin fallback), Krussdomi Cat-Player (Astro island unwrapper + AES-256-CBC + strict Origin-only/no-Referer header scoping), and VidCache.
- **Core Addon Suite (`src/addons/`):**
  - `anilist` — Batched GraphQL discovery rails, metadata, and 7-day airing schedules.
  - `kitsu` — Alternate catalog, metadata, and episode guide addon.
  - `anizip` — Cross-ID graph (`anilist` ↔ `mal` ↔ `kitsu` ↔ `tvdb` ↔ `tmdb` ↔ `imdb` ↔ `anidb`), enriched episode metadata, AniSkip v2 skip markers, and AnimeFillerList tags.
  - `kickassanime` — Direct JSON API stream/subtitle addon with O(1) targeted pagination for 1000+ episode long-runners.
  - `anikoto` — Direct HTML/AJAX stream/subtitle addon via MegaPlay.
  - `miruro` — Preserved HTTP/2 multi-upstream core (`.cx`/`.bz`/`.to` failover, Chrome/134 headers, base64-body CF detection & stale `cf_clearance` force-refresh, XOR+GZIP decoding, Krussdomi Origin-only scoping) wired into Anima `v1.0.0` and `mirrors.json`.
- **Reference Runtime & Verification (`runtime/`, `tests/`):** Node.js `AnimaHost`, `quickjs-emscripten` WASM sandbox, esbuild purity pipeline, SHA-256 `manifest.json` generator, composable orchestrator with hard per-addon timeout isolation, strict header-only Media3/`ass-media` verifier, and unit/sandbox/composition/live test suites.
