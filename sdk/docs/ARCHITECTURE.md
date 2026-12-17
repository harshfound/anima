# Anima Architecture & Composition Pipeline

Anima separates **addon logic** (stateless ES2022/ES2023 modules executed inside isolated QuickJS VMs) from **native host capabilities** (HTTP/2, crypto, compression, HTML DOM, SWR cache, OTA mirrors, cancellation, WebView, and Media3 playback).

---

## 1. Composable Resource Model

Every addon declares one or more capabilities in `addon.json` (`resources`) and exports a default `AnimaAddon` (`apiVersion: 1`):

| Resource | Method | Purpose |
| --- | --- | --- |
| `catalog` | `getCatalog`, `getCatalogBatch`, `getCatalogs` | Home discovery rails, seasonal lists, genres, and search |
| `schedule` | `getSchedule` | Weekly airing calendar grouped by `DayOfWeek` |
| `meta` | `getMeta` | Rich series details, relations, characters, studios, trailer, Metahub `logoUrl` |
| `mappings` | `resolveMappings` | Cross-ID reconciliation (`anilist` ↔ `mal` ↔ `kitsu` ↔ `tmdb` ↔ `tvdb` ↔ `imdb` ↔ `anidb`) with ARM failover |
| `episodes` | `getEpisodes` | Primary 16:9 episode guides (`anizip`/`kitsu`) + additive filler/canon/recap overlay (`animefiller`) |
| `skip` | `getSkipMarkers` | Standalone OP/ED/recap timestamp intervals (`aniskip` + IntroDB fallback) & stream-native chapters |
| `streams` | `resolveStreams` | Exhaustive multi-server HLS/MP4/DASH `StreamSource`s + bundled subtitles & chapters via `ProgressiveSink` |
| `subtitles` | `resolveSubtitles` | Standalone external `.ass`/`.ssa`/`.vtt`/`.srt` tracks (`opensubtitles`, `isExternal: true`) |

`manifest.json` pre-computes `resourceIndex` (ordered by addon `priority`) so the Android host routes requests in O(1) without booting unrelated VMs.

---

## 2. The Catalog → Identity → Playback Seam

1. **Discovery (`catalog`):** Any catalog addon emits `AnimeCard` items carrying a prefixed `CanonicalId` (e.g., `anilist:154587` or `kitsu:12`) and initial `CanonicalIds`.
2. **Reconciliation (`mappings` + `meta` + `episodes` + `animefiller`):** When the user opens a title, the orchestrator calls `mappings` first (`anizip` with live ARM v2 failover), merges all known namespaces into a single `CanonicalIds` object, fetches `meta` and primary `episodes` in parallel, hydrates `meta.logoUrl` from Metahub when `ids.imdb` is present, and overlays `fillerStatus`/`isFiller`/`isRecap` additively from `animefiller` without overwriting titles or thumbnails.
3. **Episode Coordinates (`EpisodeRef`):** Selecting an episode constructs an `EpisodeRef` carrying `{ number, absoluteNumber, seasonNumber, seasonEpisodeNumber, kind, durationSeconds }`. Stream addons match against `number`, falling back to `absoluteNumber` and `seasonEpisodeNumber`, while long-runners (e.g., *One Piece* ep 1085) jump straight to the target page (`Math.ceil(ep / 100)`).
4. **Parallel Playback Fan-Out:** `resolvePlayback` fans out concurrently to all enabled stream addons (`animex`, `reanime`, `gotaku`, `kickassanime`, `anikoto`, `miruro`), standalone `aniskip`, and standalone `opensubtitles`, tracking `ttfsMs` (time-to-first-stream) via `ProgressiveSink`.

---

## 3. Media Taxonomy & Zero-Loss Pipelines

- **First-Class `StreamPresentation`:** Every `StreamSource` declares `streamId`, `presentation` (`softsub` | `hardsub` | `dub` | `dual-audio` | `multi-audio` | `raw`), `audioLangs`, optional `burnedInSubLang`, `bitrate`, `codec`, and `releaseTag`.
- **Exhaustive Multi-Server Extraction:** Stream addons never short-circuit on the first working server. Every server and audio variant resolves concurrently with per-server fault isolation so a single dead CDN never drops working sibling servers.
- **Zero-Loss Subtitle Merging:** Subtitles dedupe strictly by normalized URL (never collapsing distinct tracks sharing `language === "en"`). Ranking order:
  1. Provider-native synced tracks (`isExternal: false`) ahead of external tracks (`isExternal: true`, e.g. OpenSubtitles)
  2. English full dialogue → English forced/signs → other languages
  3. Styled `.ass` → `.ssa` → `.vtt` → `.srt` (preserving `fontUrls` and `boundStreamId` for `ass-media`)

---

## 4. Stream Health Scoring & Header Discipline

- **Transparent `healthScore` (0–1000, higher is better):** Combines resolution (4K → 360p), container preference (HLS > MP4 > DASH), presentation fidelity (`softsub` / `dual-audio` / `multi-audio` > `dub` > `hardsub` > `raw`), styled `.ass` subtitle bonus, multi-audio bonus, provider/server bias, and measured latency penalty.
- **Strict Header Truthfulness:** Every `StreamSource` and `SubtitleTrack` carries its exact `headers` dictionary. Players (Media3 & `ass-media`) forward *only* those headers—for example, Krussdomi requires `Origin` and actively rejects `Referer`, which is enforced both in extractors and in `runtime/verifier.mjs`.
