# Anima

**Anima** (`v1.1.0`) is a composable, QuickJS-native anime addon platform engineered for Android (`quickjs-kt` ES2023 + OkHttp/Cronet HTTP/2 + Media3 + `ass-media`/libass) with OTA-distributed bundles and remote-updatable mirror routing.

Every capability—catalogs, metadata, airing schedules, cross-ID bridging, episode enrichment, filler tags, skip timestamps, subtitles, and exhaustive multi-server progressive streams—lives as an independent stateless addon that composes cleanly without tight coupling.

---

## Architecture & Data Flow

```text
  Catalog Addon (AniList / Kitsu)
         │  CanonicalId ("anilist:154587" | "kitsu:12")
         ▼
  Cross-ID & Enrichment (AniZip + ARM failover · AnimeFiller · Metahub Logos)
         │  Reconciled CanonicalIds + AnimeIdentity + EpisodeRef (seasonal & absolute)
         ▼
  Parallel Playback Fan-Out:
    · 6 Stream Addons (AnimeX · Re:Anime · Gotaku · KickAssAnime · Anikoto · Miruro)
    · Standalone Skip Addon (AniSkip + IntroDB IMDb fallback)
    · Standalone External Subtitles (OpenSubtitles v3 Stremio API)
         │  Exhaustive multi-server · Hard budgets · cancelToken · ProgressiveSink (TTFS)
         ▼
  Media3 + ass-media Playback (Strict header-only playlists, segments & zero-loss .ass/.vtt tracks)
```

### What Makes Anima Different
- **Exhaustive Multi-Server Extraction:** Stream addons never stop at the first working server. Every available server and audio variant (`softsub`, `hardsub`, `dub`, `dual-audio`, `multi-audio`, `raw`) is resolved concurrently with independent per-server fault isolation.
- **Zero-Loss Subtitle Pipeline:** Distinct tracks sharing the same language (e.g. Full `.ass` + Signs & Songs `.ass` + `.vtt` + external OpenSubtitles) are preserved side-by-side. Provider-native synced tracks rank ahead of `isExternal: true` tracks, English dialogue ahead of forced/signs, and `.ass`/`.ssa` (with `fontUrls`) ahead of `.vtt`/`.srt`, each carrying `boundStreamId`.
- **Airtight Identity Handoff:** `CanonicalIds` (`anilist` ↔ `mal` ↔ `kitsu` ↔ `tmdb` ↔ `tvdb` ↔ `imdb` ↔ `anidb`) reconciled via AniZip + ARM failover, anime-aware season/cour/part/movie disambiguation, and `EpisodeRef` coordinates eliminate blind guessing.
- **OTA Mirror Registry (`mirrors.json`):** Live primary origins and ordered failover mirrors are served via `AnimaHost.mirrors.get(serviceId)` with baked-in fallbacks—dead domains can be hot-swapped without rebuilding addon bundles.
- **Strict QuickJS Purity & Header Truthfulness:** Every bundle in `dist/*.mjs` is statically scanned and booted inside real QuickJS WASM with zero Node/browser globals. Streams and subtitles are verified using *only* the exact HTTP headers declared by the addon.

---

## Repository Layout

```text
├── sdk/                 # Public TypeScript contracts (types, AnimaHost bridge, addon API)
├── src/
│   ├── lib/             # QuickJS-pure primitives (net, host/SWR, identity, media, envelope)
│   ├── extractors/      # Shared extractors (FlixCloud WASM VM, GotakuPlay, Krussdomi, MegaPlay, VidCache)
│   └── addons/          # 12 self-contained OTA addons (addon.json + index.ts)
├── runtime/             # Reference Node.js AnimaHost, QuickJS WASM sandbox, build, orchestrator, verifier, CLI
├── tests/               # Unit, QuickJS sandbox/purity, offline composition, and live E2E suites
├── docs/                # Architecture, Android Kotlin HostBridge spec, Addon Authoring Guide
├── mirrors.json         # OTA service mirror registry (schemaVersion 1)
├── manifest.json        # Generated SHA-256 verified OTA addon index (schemaVersion 1)
└── dist/                # Generated minified QuickJS-pure ESM bundles
```

---

## Locked 12-Addon Matrix (`v1.1.0`)

### 6 Core / Utility Addons
| Addon | Resources | ID Prefixes | Health Tier | Notes |
| --- | --- | --- | --- | --- |
| `anilist` | `catalog`, `meta`, `schedule` | `anilist:`, `mal:` | `verified` | Batched GraphQL home rails, rich metadata, 7-day airing calendar |
| `kitsu` | `catalog`, `meta`, `episodes` | `kitsu:` | `verified` | Alternate discovery & episode metadata (JSON:API) |
| `anizip` | `mappings`, `episodes` | `anilist:`, `mal:`, `kitsu:`, `anidb:`, `imdb:`, `tmdb:`, `tvdb:` | `verified` | Cross-ID graph with live `arm.haglund.dev` failover + 16:9 TVDB episode guides |
| `aniskip` | `skip` | `anilist:`, `mal:`, `kitsu:`, `imdb:`, `tvdb:`, `tmdb:` | `verified` | Standalone OP/ED/recap timestamps via AniSkip v2 + IntroDB IMDb fallback |
| `opensubtitles` | `subtitles` | `anilist:`, `mal:`, `kitsu:`, `imdb:`, `tmdb:`, `tvdb:` | `verified` | Standalone external multi-language subtitles via keyless OpenSubtitles v3 Stremio API |
| `animefiller` | `episodes` | `anilist:`, `mal:`, `kitsu:`, `animeplanet:` | `verified` | Additive canon/mixed/filler/recap overlay via AniPM API + AnimeFillerList HTML fallback |

### 6 Stream Addons
| Addon | Resources | Transport | Health Tier | Notes |
| --- | --- | --- | --- | --- |
| `animex` | `streams`, `subtitles`, `skip` | HTTPS | `verified` | Direct 1-hop AniList lookup resolving Nero, Yuki & Sora (sub + dub) with strict Krussdomi Origin-only scoping |
| `reanime` | `streams`, `subtitles`, `skip` | HTTPS | `verified` | Direct AniList/MAL lookup via FlixCloud pure-JS WASM VM (dual-audio, softsub, hardsub, styled `.ass` + fonts, chapters) |
| `gotaku` | `streams`, `skip` | HTTPS | `verified` | AES-256-GCM/HKDF `?k=11` sealed API + GotakuPlay unencrypted `remoteSource` HLS (`soft_sub`, `hard_sub`, `dub`) |
| `kickassanime` | `streams`, `subtitles` | HTTPS | `verified` | JSON API + Krussdomi Cat-Player across all locales with O(1) targeted pagination for 1000+ ep shows |
| `anikoto` | `streams`, `subtitles` | HTTPS | `verified` | HTML/AJAX catalog (`anikototv.bz`) + exhaustive MegaPlay softsub/hardsub/dub extraction |
| `miruro` | `streams`, `subtitles` | HTTP/2 | `residential_only` | Multi-upstream aggregator, XOR+GZIP wire decoding, residential IP / Android WebView CF clearance |

---

## Quickstart

```bash
npm install
npm run verify              # Typecheck + build + QuickJS WASM purity + offline tests + doctor
npm run test:live           # Live 12-addon E2E inside QuickJS WASM (Frieren, One Piece, Spirited Away, Media3 bytes)
npm run cli -- doctor       # Verify manifest.json SHA-256 & QuickJS boot for every bundle
npm run cli -- mirrors      # Inspect active OTA mirrors.json endpoints
npm run cli -- compose anilist:154587 --ep=1 --streams --verify
```

---

## Documentation

- [Mobile App Integration & Anima SDK Complete Guide (`v1.0.0` → `v1.1.0`)](docs/MOBILE_APP_INTEGRATION_GUIDE.md)
- [Architecture & Composition Pipeline](docs/ARCHITECTURE.md)
- [Android Kotlin `AnimaHost` Bridge Contract](docs/HOST_BRIDGE.md)
- [Addon Authoring Guide](docs/AUTHORING.md)
- [Changelog](CHANGELOG.md)
