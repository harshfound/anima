# Changelog

All notable changes to **Anima** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html)
and [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/).

## [Unreleased]

### Added
- **Player startup deadline:** Absolute tap-to-first-frame budget with a candidate cap and staged loading labels with escape actions, so a stalling source can no longer spin forever.
- **Reduced-motion support:** The design system now exposes the system "remove animations" setting, and press-scale feedback honours it.
- **Token lint gate:** `scripts/token_lint.py` counts raw colour/radius/font literals per feature against a baseline and fails only when a count increases.

### Changed
- **Home:** Continue Watching sits inside the first screenful for returning users, the hero no longer auto-rotates, rails are deduplicated, and Watch respects audio preference with an unreleased guard.
- **Details:** Primary action follows episode state (unreleased/resume/next/completed/movie), spoiler protection is on by default, and airing information shows date/time with a notify affordance.
- **Defaults:** Auto-skip intro is opt-in with cancel/undo, autoplay next can be cancelled from Up Next, metered playback caps at a balanced quality, downloads default to Wi-Fi only, and batch download pre-selects a few episodes with a size estimate.
- **Design tokens:** Muted text now passes WCAG AA on every app surface, semantic colours are deduplicated (one gold, one airing green), and radius/spacing/alpha scales are closed sets with an 11sp type floor.
- **Settings copy:** Marketing labels replaced with plain descriptions, including data-use notes on quality options.

### Fixed
- **Feedback and errors:** Player errors use in-player remedies (retry, switch source, switch audio, extensions) instead of toasts, and reversible actions offer Undo.
- **Subtitles:** Controls no longer cover subtitle lines; subtitle clearance follows the control stack.

### Security
- **Backups no longer export secrets:** The TMDB API key, credential-shaped add-on settings, and repo URLs with embedded credentials are excluded from backup files and stripped on import.
- **TMDB key handling:** No API key is hardcoded in source; the optional key is injected at build time via `TMDB_API_KEY` with a graceful no-key fallback, and a user-supplied key can be set in Settings.

## [0.15.0] - 2026-12-17

### Added
- **AniList Addon (`anilist@1.2.0`):** Multi-page airing schedule pagination (`getSchedule` automatically fetches up to 6 pages / 300 entries for multi-day queries) so full 14-day simulcast schedules populate across all dates.
- **Schedule Hub Overhaul:** Added a 14-day interactive calendar strip (`Yesterday`..`+12d`) with live episode counts & My List indicators, an interactive `DatePickerDialog` to jump to any date, live schedule search filtering, `All` / `My List` / `Upcoming` / `Aired` / `Dub` filters, `Morning / Afternoon / Evening / Late Night` time-of-day grouping, 12h/24h clock toggle, an `Airing Next` spotlight card, and 1-tap Watchlist bookmarking from schedule rows.
- **Library Hub & Downloads Center Overhaul:** Added cross-tab live Library search, status filter chips (`Watching`, `Planning`, `Completed`, `Paused`, `Dropped`), a `Progress` sort option, inline `+1` episode progress bumping, and a Watchlist Quick Action bottom sheet for editing watched episodes and tracking status; upgraded Downloads with real device storage telemetry (`StatFs`), batch `Pause All` / `Resume All` queue actions, and confirmation dialogs before destructive deletes.

### Changed
- Unified visual design of `ScheduleScreen`, `ScheduleRowCard`, `LibraryScreen`, `LibraryDownloadsSection`, `LibraryDownloadCards`, and `LibraryWatchlistCards` with Anima's translucent glass pills, hairline-bordered cards, and `tnum` typography.

## [0.14.0] - 2026-12-17

### Changed
- Redesigned Home Hero Spotlight action bar (`Watch Now` pill, translucent frosted glass `My List` and circular `Info` buttons with specular hairlines) and refined `AIRING NOW` / `FEATURED` eyebrow pills; unified frosted badge styling on `ContinueWatchingCard`.
- Restored balanced subtle surface cards on the Details screen (`DetailsHero` Quick Specs Ledger, `DetailsMoreInfoSheet` stats summary & metadata ledgers, and `DetailsSeasonsPage` season/range/franchise cards & episode jump controls).
- Stabilized season-switching Hero geometry by moving the conditional `Next Episode Airing` countdown out of the Hero metadata cluster into an inline `Upcoming Episode` schedule banner above the Episodes list while keeping a compact live status indicator inline.
- Unified Details action circles (`HeroCircleAction`) and full-screen modal back buttons with matching translucent glassmorphic styling.

### Fixed
- Eliminated the millisecond Details poster flash on Home-to-Details navigation by preserving canonical key visual posters in `HdArtworkResolver` and carrying cached artwork (`poster`, non-strip `banner`, `logoUrl`) through `AnimeDetailService` quick-meta emissions before HD enrichment completes.

## [0.13.0] - 2026-12-17

### Added
- Dynamic runtime wiring of `UserPreferences.doubleTapSeekSeconds` and `UserPreferences.hapticsEnabled` into `PlayerViewModel`, `PlayerGestureOverlay`, and `PlayerSeekBar` for customizable double-tap seek jumps and tactile scrubbing/2x feedback.
- Quick playback controls (`Auto-Skip Intro (OP)`, `Auto-Skip Outro (ED)`, stream source refresh, speed cycle button on the bottom action bar, and one-tap drawer tab switching across `Episodes`, `Sources`, `Audio & Subs`, and `Settings`) inside the Player UI.
- 16:9 thumbnail episode cards with duration badges, watch progress bars, and `Oldest` / `Newest` sorting across both landscape `EpisodeDrawerList` and portrait `PlayerPortraitFeed`.

### Changed
- Completely redesigned the Landscape Player chrome (`PlayerControlsOverlay`, `PlayerOverlayButtons`, `PlayerSeekBar`, `PlayerGestureHuds`, `PlayerSideDrawer`) in a strict Pure OLED aesthetic (`#000000` / `#0A0A0E` surfaces, monochrome `#F5F7F8` accent, capsule transport controls, skip-marker timeline indicators, and tap-to-toggle remaining duration).
- Overhauled all Player drawers and portrait sheets (`ServerPickerSheet`, `AudioSubsSheet`, `SettingsAndEpisodesSheet`, `PlayerPortraitScreen`, `PlayerPortraitRows`, `PlayerPortraitSheets`) in cohesive Pure OLED styling without colored cinematic backdrops.
- Restored balanced subtle surface cards on the Details screen (`DetailsHero` Quick Specs Ledger and airing pill, plus `DetailsMoreInfoSheet` Score/Members/Length summary strip, Next Episode banner, and metadata ledgers).

## [0.12.0] - 2026-12-17

### Changed
- Re-engineered `blendDominantBackdropTint` and `rememberDominantBackdropColor` (`DetailsArtworkBackdrop`, `DetailsBackground`) so poster-sampled `kmpalette` hues drive `Dominant Color` mode natively, removing the 200ms post-push delay flicker.
- Introduced a shared `DetailsAmbientSurface` wrapper used across `DetailsScreen`, `MoreDetailsSheet`, `SeasonsFullPage`, `EpisodeDownloadPickerSheet`, and `BatchDownloadSheet` so all Views follow the user's selected `Normal`, `Cinematic`, or `Dominant Color` background mode uniformly.
- Eliminated boxed-card clutter across Details Hero, `MoreDetailsSheet`, `SeasonsFullPage`, `EpisodeDownloadPickerSheet`, and `BatchDownloadSheet` in favor of borderless editorial typography, circular cast portraits, hairline-separated metadata ledgers, underline download tabs, and clean single-line stream specifications (`1080p · SUB · MP4 · 66 subs · 585.9 MB`).
- Upgraded `DetailsLoadingState` to a full-screen synchronized shimmer skeleton covering Hero artwork, title/CTAs, and episode rows.

### Fixed
- Fixed horizontal quality selector clipping (`080p`) in `BatchDownloadSheet` by separating Audio (`SUB`/`DUB`/`RAW`) and Quality (`1080p`/`720p`/`480p`) into dedicated rows.
- Fixed clipped scanning spinner bounds in `EpisodeDownloadPickerSheet` and `"1 Eps"` pluralization in `SeasonsFullPage`.

## [0.11.0] - 2026-12-17

### Added
- Three Details appearance modes in `UserPreferences.detailsBackgroundMode` and Settings (`Look & Feel -> Details Background`): `Normal`, `Cinematic` (default), and `Dominant Color`.
- Multi-pass blurred atmospheric backdrop renderer (`DetailsArtworkBackdrop`, `CinematicHeaderBackdrop`, `featherArtwork`) blending hero imagery organically into the full-screen canvas and scrolled floating header.

### Changed
- Redesigned `DetailsTopToolbar` into a minimal floating header matching clean ClearLogo sizing (`40dp` height, centered horizontally with a single transparent Back action at rest and zero Watchlist/Info clutter).
- Replaced Hero synopsis and boxed facts with overflow-aware `ExpandableSynopsisBlock`, cleaned `(Source: ...)` copy trimming, genre pills, and an interactive `EditorialQuickSpecsStrip`.
- Unified the Details `Seasons` selector (with toggleable artwork poster cards / pill chips + single consolidated `Episodes` toolbar), removing duplicate season titles above episode controls.
- Rebuilt `MoreDetailsSheet`, `SeasonsFullPage`, `EpisodeDownloadPickerSheet`, and `BatchDownloadSheet` from scratch as full-screen edge-to-edge OTT modals sharing the atmospheric `DetailsArtworkBackdrop` aesthetic, featuring deduplicated Studios vs. Producers, popularity/member stats, airing countdowns, external links, franchise relation cards, episode synopsis previews, and interactive download checklists.
- Scoped `hazeSource` in `AnimaNavHost` exclusively to top-level routes and deferred offscreen blur/palette work until push transitions settle for smoother screen navigation.

## [0.10.0] - 2026-12-17

### Added
- Inline 1-tap season selector pills inside `EpisodeHeaderControls` for glitch-free in-place season episode switching (`DetailsViewModel.selectSeason`) while keeping canonical Hero artwork and franchise title locked.
- Official Trailer preview card (`DetailsTrailerCard`) and horizontal Characters & Voice Cast rail (`DetailsCastRail`) on the Details screen (`DetailsCastAndTrailer`).
- Interactive multi-select episode checklist in `BatchDownloadSheet` showing per-episode offline download status badges, `Remaining` / `Next 5` / `Next 10` / `All Released` / `Clear` presets, and audio/quality selectors.

### Changed
- Replaced the container-zoom poster lift navigation with a synchronized 120fps depth-slide, scale, and fade transition (`AnimaNavHost`), eliminating poster jitter when opening or backing out of Details.
- Redesigned `DetailsTopToolbar` (atmospheric tinted header with centered `AnimaTitleLogo` and hairline bottom border), `DetailsCinemaHero` (smart HD non-banner backdrop selection, clean franchise title fallback, symmetrical Watch/Resume CTA + circular quick-action strip with long-press watchlist picker), and `DetailsStickyCtaBar`.
- Overhauled `EpisodeDownloadPickerSheet` and `DownloadStreamCandidateRow` with a cinematic episode preview strip card, live discovery progress bar, audio/quality filters, and a highlighted `BEST MATCH` stream card.
- Excluded `AnimeFormat.MOVIE` entries from main numbered season sequencing in `DetailsSeasonMapper` and guarded `EpisodeGuideMerger.buildPages()` so arc grouping only activates when all episodes carry mapped story arcs.

### Fixed
- Fixed Hero Spotlight slides rendering pure `#000000` black backgrounds on pager recycled slides (`BackdropFocusState` reveal alpha race removed) and preloaded all Hero Spotlight backdrops and ClearLogos into Coil's image cache.
- Fixed in-place season switching changing the Hero background poster or showing season suffixes (e.g., `Season 2`) in the pinned top toolbar.
- Fixed production info card displaying `AnimeStudio` object string representations instead of studio names (`detail.studios.joinToString { it.name }`).

## [0.9.0] - 2026-12-17

### Added
- Daily-curated Hero Spotlight rotation (`heroSpotlightEpochDay`) filtering out unreleased, cancelled, and non-series/film filler items while prioritizing high-rated, popular titles with HD artwork.
- Saliency-guided `BackdropFocusState` crop framing and smooth fade-in reveal for Hero Spotlight backdrops, plus `ContinueWatchingItem` "Up Next" progression and cached backdrop/episode-thumbnail enrichment.
- Fluid container-zoom poster-to-details navigation transition (`navigation/poster/*`, `PosterLift`) with background scale/fade/blur and synchronous `SeedCardCache` detail pre-seeding.
- Long-press quick-action bottom sheets (`ContinueWatchingActionSheet`, `PosterQuickActionSheet`), Trending rank badges (`#1`–`#10`), library saved indicators, and `See All` rail presets into Explore.

### Changed
- Redesigned `HomeHeroSpotlight` with infinite wrap-around paging, zero scroll-recomposition `graphicsLayer` providers, eyebrow status pill, crisp ClearLogo + shadowed editorial fallback, synopsis teaser, and symmetrical `48dp` geometric action bar.
- Upgraded `ShimmerPlaceholders` (`SkeletonAnimationProvider`) to a synchronized screen-wide shimmer wave matching exact Hero and card layouts, and hid Continue Watching skeletons when watch history is empty.
- Reduced cold-start churn by moving `OtaUpdateManager` directory setup off the main thread, extending `HomeCatalogService` silent revalidation to 30 minutes, and deferring background `DubInfoRepository` initialization.

### Fixed
- Fixed Picture-in-Picture auto-entering from Home/Details by resetting `PipHelper.updatePipParams(..., autoEnter = false)` on Player disposal, `MainActivity.onResume`, and non-player route changes.
- Improved `HdArtworkResolver` ClearLogo & backdrop reliability with parallel Metahub probes, `GET Range: bytes=0-0` fallback on `HEAD` rejections, 2-hour retry for missing logos, and background cached-spotlight hydration.

## [0.8.0] - 2026-12-16

### Changed
- Upgraded `Media3ExoPlayerFactory` with RAM-aware `DefaultLoadControl` (`32–96 MB` pooled 64 KB `DefaultAllocator`), faster startup/rebuffer thresholds (`800ms` / `2000ms`), and `SeekParameters.CLOSEST_SYNC` for instant scrubbing.
- Refined `PlayerControlsOverlay` (portrait aspect-ratio shortcut, crisp glassmorphic play/pause button, `180/150ms` fade transitions) and `PlayerPortraitRows` (`10dp` action tiles, `136dp` episode thumbnails with `8dp` corners and hairline borders).
- Redesigned `LibraryScreen` with an underline tab bar (`My List`, `Downloads`, `History`), compact sort/grid header controls, and a cleaner `Clear All` storage action in `LibraryDownloadsSection`.
- Added live stream count pill to `EpisodeDownloadPickerSheet`.

## [0.7.0] - 2026-12-16

### Fixed
- Eliminated `AnimaTitleLogo` fallback text flash by observing Coil `AsyncImagePainter.State` and reserving stable layout space during decode.
- Eliminated shared-element poster flicker between Home and Details by matching hardware-accelerated `AnimaAsyncImage` requests and sampling a lightweight 128px offscreen bitmap for `kmpalette` color extraction.
- Fixed Studio/Season/Status spacing in `DetailsCinemaHero` with proper column gaps.

### Changed
- Dynamically interleaved and shuffled `HomeCatalogService` hero spotlight items across Trending and Popular This Season, with an extended `6.5s` artwork/logo hydration window.
- Simplified `My List` to a 1-tap instant toggle (`Added` + filled bookmark) and streamlined `LibraryTab` into `My List`, `Downloads`, and `History`.
- Ordered `SeasonsFullPage` strictly by `Seasons`, `Episode Ranges`, `Movies`, and `OVAs & Specials`, and upgraded `More Like This` to a 3-column poster grid.
- Refined `AnimaNavHost` shared-element push/pop crossfades and `EpisodeDownloadPickerSheet` header hierarchy.

## [0.6.0] - 2026-12-16

### Added
- Integrated `kmpalette-core` (`rememberDominantColorState`) in `DetailsScreen` + `DetailsBackground` (`42%` dominant color blend) so every anime title gets a distinct, animated atmospheric backdrop color.

### Changed
- Completely redesigned `SeasonsFullPage` (`DetailsSeasonsPage.kt`) into a full-bleed edge-to-edge layout with hairline dividers, active left accent indicators, an inline episode-jump bar, and poster-backed `Movies, OVAs & Specials` rows.
- Redesigned `BatchDownloadSheet` with clean segmented Audio & Quality selectors and 2x2 selection scope tiles, and refined `UnderlineTabBar` and `EpisodeHeaderControls`.

## [0.5.0] - 2026-12-16

### Added
- Adaptive atmospheric backdrop tinting (`DetailsBackground.kt`) that extracts dominant cinema tones from anime artwork or accent metadata and smoothly washes the Details hero.
- Inline production facts strip (`Studio`, `Season`, `Status`) and quick action bar (`My List`, `Download`, `Trailer`, `Share`) directly inside `DetailsCinemaHero`.

### Changed
- Completely redrew `DetailsHero` and `DetailsChromeBars` with a full-width primary Watch/Resume CTA in the hero, scroll-triggered sticky bottom CTA bar, and bookmark quick action in the top toolbar (removing the redundant Info button).
- Enhanced `DetailsEpisodeRow` with `152dp` `8dp`-rounded thumbnails, hairline borders, bottom duration scrim, and crisper title typography.
- Unified modal sheet corners (`24dp`) across `DetailsWatchlistSheet`, `DetailsEpisodeDownloadSheet`, and `DetailsBatchDownloadSheet`.

## [0.4.1] - 2026-12-16

### Fixed
- Fixed Hero spotlight artwork bleed below the bottom gradient by strictly clipping the hero container and parallax image layer (`clipToBounds()` + rounded bottom corners).
- Centered `AnimaTitleLogo` alignment in `HomeHeroSpotlight` so title logos render centered above the metadata strip.

### Changed
- Replaced cluttered Hero pill boxes and PosterCard corner overlays with clean editorial typography, subtle inline `AIRING` / `SUB · DUB` indicators, and unobstructed poster artwork.
- Refined `SectionHeader` typography and `ContinueWatchingCard` proportions.

## [0.4.0] - 2026-12-16

### Added
- Original Graphite adaptive launcher icon (`ic_launcher`, `ic_launcher_round`, and Android 13+ `monochrome` themed icon) wired in `AndroidManifest.xml`.
- Dual-layer horizontal and vertical scroll parallax on the Home hero spotlight carousel.

### Changed
- Redesigned `HomeHeroSpotlight` with a luminous cinema scrim that preserves upper artwork clarity, centered ClearLogo composition, gold star rating capsule, `AIRING` indicator, split `SUB · DUB` audio badge, and Watch/List/Details action row.
- Refined `PosterCard`, `ContinueWatchingCard`, and `SectionHeader` with hairline borders, crisp rating/audio micro-badges, 3dp progress bar, and left accent bar hierarchy.

## [0.3.0] - 2026-12-16

### Changed
- Re-architected `feature/settings/` into clean modular pages (`PlaybackSettingsPage`, `SubtitleSettingsPage`, `StorageSettingsPage`, `MetadataSettingsPage`, `AboutSettingsPage`) replacing `SettingsSections.kt`.
- Replaced repetitive inline pill walls and stock Material 3 sliders with Nuvio-inspired `SettingsValueRow` + `SettingsOptionSheet` bottom-sheet pickers and tactile `SettingsStepperRow` (`-` / `+`) controls.
- Expanded `SubtitleSettingsPage` with full live-updating typography, outline, shadow, background opacity, bottom margin, ASS override mode, and Subtitles-on-Dub controls.

## [0.2.1] - 2026-12-16

### Added
- Live Subtitle Preview card in Settings > Subtitles & ASS reflecting live font size, color, font family, shadow, and background opacity.
- `Double-Tap Seek Step` (`5s`, `10s`, `15s`, `30s`) in Playback settings and `Haptic Feedback` toggle in Look & Feel (`UserPreferences` / `UserPreferencesStore`).

### Fixed
- Replaced harsh white tap flash in Settings cards with subtle edge-to-edge 7% OLED ripple (`AnimaSettingsRipple`) and full-bleed row padding inside `SettingsGroupCard`.

## [0.2.0] - 2026-12-16

### Added
- Spring-physics Jelly + Liquid Glass bottom navigation bar (`navigation/jelly/*`, `navigation/glass/*`) with draggable pill, velocity stretch/squash, rubber-band pull, clip-difference filled/outlined icon masking, haptic ticks, and API 33+ AGSL chromatic rim refraction.
- Scroll-aware navigation bar collapse/expand (`AnimaNavBarScrollState`), 4 `NavBarStyle` modes (`Adaptive Pill`, `Always Expanded`, `Compact Pill`, `Docked`), and `navBarGlowEnabled` preference in `UserPreferences` / `UserPreferencesStore`.
- Live interactive `NavigationBarSettingsSheet` with real-time `AnimaBottomBar` preview stage, style selector, and Liquid Glass Glow switch.
- Instant `SettingsSearchBar` and categorized OLED Settings Root Hub with animated drill-down sub-pages (`Playback`, `Subtitles & ASS`, `Metadata & Artwork`, `Downloads & Storage`, `About Anima`).
- Emphasized motion tokens (`AnimaMotionTokens`) in `AnimaMotion.kt`.

### Changed
- Upgraded `AnimaNavHost` `NavDisplay` transitions to crisp crossfades on top-level tab switches and emphasized directional slides on push/pop routes.
- Updated `MAP.md` and `BackupCodecAndPrefsTest` for the new navigation and settings modules.

## [0.1.0] - 2026-12-16

### Added
- Documented mandatory **Conventional Commits 1.0.0**, **Semantic Versioning 2.0.0**, and **Keep a Changelog 1.1.0** workflow rules in `AGENTS.md`, and created this `CHANGELOG.md`.
- Extracted 14 focused single-responsibility modules across core and feature layers:
  - Playback: `Media3ExoPlayerFactory`, `Media3PlayerCallbacks`, `Media3SourcePreparer`.
  - Downloads: `DownloadStorePersistence`, `DownloadEnqueueCoordinator`.
  - Player state: `PlayerProgressiveStreamResolver`, `PlayerStateObservers`.
  - Catalog & QuickJS engine: `AnimeDetailComposer`, `AddonVmExecutor`, `AddonRequestCodec`, `AddonResourceExecutor`.
  - Details UI: `DetailsContentBody`, `DetailsEpisodeActions`, `DetailsDownloadCandidateRow`.

### Changed
- Split `core/player/` (40 source files, 12 unit test files) into `core/playback/`, `core/subtitle/`, and `core/download/`, updating Koin `PlayerModule`, `AndroidManifest.xml`, and `proguard-rules.pro`.
- Organized `feature/player/` into `state/`, `landscape/`, `portrait/`, and `sheets/` subpackages while keeping `PlayerScreen` and `PlayerRouteEffects` at root, and renamed `*Content.kt` drawer panels to `ServerPickerSheet.kt`, `AudioSubsSheet.kt`, and `SettingsAndEpisodesSheet.kt`.
- Decomposed 10 oversized source files (`416–573` lines down to `222–332` lines) while preserving existing runtime behavior, Room v5 schemas (`app/schemas/`), and QuickJS addon contracts.
- Relocated `core/model/SuspendRunCatching.kt` to `core/common/CoroutineExt.kt` and updated `MAP.md` (`232` source `.kt` files, `27` unit test `.kt` files).

## [0.0.0] - 2026-12-16

### Added
- Initial baseline Android app (`com.anima.app`, `arm64-v8a`) built with Jetpack Compose, Material 3, Navigation 3, Koin, Room v5 (`app/schemas/`), and `DataStore<Preferences>`.
- Media3 playback stack with `ass-media` ASS/SSA subtitle rendering, loopback HLS proxy, parallel HLS/MP4 offline downloads (`AnimaDownloadService`), and Picture-in-Picture support.
- Sandboxed QuickJS extension runtime (`AnimaHost` bridge), SHA-256 OTA verification with 2-strike rollback, `SsrfGuard` private-IP protection, and WebView Cloudflare challenge solver.
- Bundled `anima-sdk` (`sdk/`) and core metadata/utility extensions (`anilist`, `anizip`, `aniskip`, `kitsu`, `opensubtitles`, `animefiller`).
- Initial `AGENTS.md`, `MAP.md`, `README.md`, and GitHub Actions APK release workflow (`.github/workflows/android-apk.yml`).
