# Anima (`com.anima.app`) — Open-Source Standard Architecture & Refactor Specification

> **Stack:** Kotlin • Jetpack Compose • Material 3 • Navigation 3 • Koin • Room (v5) • Media3/ExoPlayer • QuickJS • `ass-media` (libass) • Coil 3 • Cronet/OkHttp  
> **Scope:** Full-repo architectural normalization, AI-slop elimination, bug fixing, concurrency hardening, and Compose performance optimization across `~250` Kotlin files.

---

## 1. Hard Invariants (Zero-Regression Contract)

1. **Room Database (`v5`) Lock:** Never alter existing `@Entity` table/column names, `app/schemas/` JSON files, or `MIGRATION_3_4` / `MIGRATION_4_5`.
2. **QuickJS `AnimaHost` v1 Contract:** Preserve all `globalThis.AnimaHost` bridge signatures, JSON payloads, and bundled `.mjs` asset behavior.
3. **Koin DI Graph Integrity:** Every moved, renamed, merged, or split class must be updated immediately in `di/` (`CoreModule`, `EngineModule`, `DataModule`, `PlayerModule`, `UiModule`).
4. **Full Feature Parity:** Media3 playback, libass (`ass-media`) ASS/SSA + SRT/VTT subtitles, parallel HLS/MP4 downloads, Cloudflare Turnstile WebView solver, PiP, OTA updates, and `anima://add-repo` deep links must remain 100% functional.

---

## 2. Open-Source Naming Conventions & Package Boundaries

### A. Canonical Naming Rules

| Artifact | Pattern | Example | Rule |
|---|---|---|---|
| **Screen Entry** | `<Feature>Screen.kt` | `DetailsScreen.kt` | Stateless UI + thin ViewModel wiring; `<250` lines |
| **ViewModel** | `<Feature>ViewModel.kt` | `DetailsViewModel.kt` | Exposes `StateFlow<*UiState>`; zero `Context`/`View` refs |
| **UI State / Models** | `<Feature>UiModels.kt` | `DetailsUiModels.kt` | `@Immutable` data classes; immutable `List`/`Map` only |
| **Feature UI Parts** | `<Feature><Role>.kt` | `DetailsHeroSection.kt` | Single visual responsibility; `<250` lines |
| **Sheets / Dialogs** | `<Feature><Role>Sheet.kt` | `DetailsWatchlistSheet.kt` | Placed in `feature/<name>/sheets/` when feature >5 files |
| **Coordinators** | `<Domain><Role>Coordinator.kt` | `PlayerStreamSessionCoordinator.kt` | Pure state/coroutine orchestration; injected `AppDispatchers` |
| **Repositories** | `<Domain>Repository.kt` | `WatchProgressRepository.kt` | Single source of truth; zero 1-to-1 pass-through wrappers |
| **Services / Resolvers** | `<Domain><Role>Service.kt` | `HomeCatalogService.kt` | Focused business logic; stateless where possible |
| **Design System** | `Anima<Component>.kt` | `AnimaIcons.kt`, `AnimaGlass.kt` | Shared UI primitives always prefixed with `Anima` |
| **Common Utils** | `<Domain>Ext.kt` / `Formatters.kt` | `StringExt.kt`, `Formatters.kt` | Pure Kotlin; zero Android UI imports |

### B. Strict Dependency Matrix

- `core/common/`, `core/model/` $\rightarrow$ **Zero imports** from other `com.anima.app.*` packages.
- `core/designsystem/` $\rightarrow$ Imports only `core/common/`, `core/model/`. **Never** imports `core/data/`, `core/engine/`, or `feature/*`.
- `core/playback/`, `core/subtitle/`, `core/download/`, `core/engine/`, `core/network/` $\rightarrow$ Domain-pure. **Never** imports `feature/*` or `navigation/*`.
- `feature/<A>/` $\rightarrow$ Imports `core/*` and `navigation/AnimaRoute`. **Never** imports `feature/<B>/`.
- `di/`, `navigation/` $\rightarrow$ App-level wiring layer.

---

## 3. Code Quality, AI-Slop Elimination & Performance Standards

### A. AI-Slop Removal Checklist (Apply to Every Touched File)
- Delete redundant wrapper functions that only forward arguments 1-to-1.
- Delete obvious/noisy comments (`// Set title`, `// Loop through items`) and commented-out code blocks.
- Delete unused imports, unused parameters, unused private helpers, and dead `when`/`if` branches.
- Flatten 3+ levels of nested `if/else` using early returns (`guard` clauses).
- Replace every `!!` with safe calls (`?.`), Elvis (`?: return`), or `requireNotNull(x) { "reason" }`.
- Enforce `<250–300` lines per file (split by responsibility, never arbitrarily).

### B. Coroutines & Concurrency Safety
- **Never swallow `CancellationException`:** Replace `try { ... } catch (e: Exception)` in `suspend` functions with `suspendRunCatching { ... }` or explicitly `catch (e: CancellationException) { throw e }`.
- **Prevent Race Conditions:** Cancel prior `Job?` (or use `collectLatest`/`flatMapLatest`) on reload/search/episode-switch in ViewModels and Coordinators.
- **Injectable Dispatchers:** Use `appDispatchers.io` / `appDispatchers.default`, never hardcoded `Dispatchers.IO`.
- **Resource Hygiene:** Always close streams, temp files, QuickJS sessions, and `LoopbackHlsServer` via `.use {}` or `try / finally`.

### C. Jetpack Compose Performance
- **Lifecycle-Aware Collection:** Always use `collectAsStateWithLifecycle()`, never `collectAsState()`.
- **Stable Lazy Lists:** Every `LazyColumn`/`LazyRow`/`LazyVerticalGrid` `items(...)` call must define a stable `key = { ... }` and `contentType = { ... }`.
- **Scroll/Pager Math:** Wrap scroll-derived alpha/scale/visibility calculations in `remember { derivedStateOf { ... } }`.
- **Zero Heavy Work in Composition:** Move regex, sorting, date parsing, and formatting out of `@Composable` bodies into ViewModels/mappers or `remember(key)`.

---

## 4. Exact Bugs & Duplicates Registry

| # | Defect / Duplicate | Current Locations | Canonical Fix |
|---|---|---|---|
| 1 | Broken `ic_player_*` drawables | `LibraryDownloadCards`, `ExtensionsAddonCards`, `SettingsScreen`, `MetadataSettingsPage`, `DetailsEpisodeActions` | Audit all `R.drawable.ic_*`, route all UI icons through `core/designsystem/components/AnimaIcons.kt` |
| 2 | Duplicate glass icon buttons | `LibraryGlassIconButton`, `ScheduleGlassIconButton` | Unify into `AnimaGlassIconButton` in `core/designsystem/components/AnimaGlass.kt` |
| 3 | Duplicate chips & meta dots | `LibraryFilterChip`, `ScheduleFilterChip`, `AddonFilterChip`, `HeroMetaDot`, `MetaDot` | Unify into `AnimaFilterChip` & `MetaDotRow` in `AnimaChips.kt` |
| 4 | Duplicate `formatBytes` | `OfflineDownloadHelper`, `StreamSizeProber` | Move to `core/common/Formatters.kt` |
| 5 | Duplicate time formatters | `DateFormatters`, `ScheduleTimeFormatter` | Merge into `core/common/DateFormatters.kt` |
| 6 | Duplicate `formatMetaLine` | `DetailsSeasonMapper`, `PlayerStreamHelper` | Move to `core/common/Formatters.kt` |
| 7 | Duplicate `applyDubFlags` | `HomeCatalogService`, `CatalogSearchService` | Centralize in `DubInfoRepository.kt` |
| 8 | Duplicate `sanitizeId` | `BytecodeCache`, `OtaBundleInstaller` | Move to `core/common/StringExt.kt` |
| 9 | Duplicate crypto `xor` | `EngineCrypto`, `EngineCryptoCompression` | Merge into `EngineCrypto.kt` |
| 10 | Pass-through repo bloat | `CatalogRepository.kt` (`348`L) | Trim 1-to-1 wrappers; keep lean facade or inject focused repos |
| 11 | Flat feature dumps | `feature/details/` (19 flat files), `feature/settings/` (10 flat files) | Organize into `state/`, `components/`, `sheets/`, `pages/` |
| 12 | 11 Monolithic UI files | `PlayerOverlayButtons` (`809`L), `LibraryScreen` (`801`L), `HomeHeroSpotlight` (`727`L), `PlayerPortraitRows` (`717`L), `DetailsHero` (`667`L), `ServerPickerSheet` (`657`L), `DetailsMoreInfoSheet` (`655`L), `SettingsScreen` (`632`L), `ScheduleScreen` (`630`L), `SettingsComponents` (`624`L), `AnimaBottomBar` (`560`L) | Split per Section 5 |

---

## 5. Canonical Open-Source File Tree (`com.anima.app`)

**Legend:** `[KEEP]` clean internals | `[SPLIT]` break monolith | `[MERGE]` consolidate tiny files | `[MOVE]` relocate | `[NEW]` shared abstraction

```text
app/src/main/java/com/anima/app/
├── AnimaApp.kt                                     # [KEEP] Crash handler, Koin, Coil 3
├── AnimaCrashHandler.kt                            # [KEEP] Global UncaughtExceptionHandler -> :crash process
├── CrashActivity.kt                                # [KEEP] Isolated crash UI
├── MainActivity.kt                                 # [KEEP] Single-activity host: edge-to-edge, splash, deep links, PiP
│
├── di/
│   ├── CoreModule.kt                               # [KEEP] Dispatchers, Room, DataStore, OkHttp/Cronet
│   ├── EngineModule.kt                             # [KEEP] QuickJS, AnimaHostBridge, Crypto, OTA, LoopbackHlsServer
│   ├── DataModule.kt                               # [KEEP] Catalog, Artwork, Dub, Backup, WatchProgress repos
│   ├── PlayerModule.kt                             # [KEEP] Media3PlayerManager, SubtitleController, DownloadStore
│   └── UiModule.kt                                 # [KEEP] Shell + 8 feature ViewModels
│
├── navigation/
│   ├── AnimaRoute.kt                               # [KEEP] @Serializable NavKey routes
│   ├── AnimaNavHost.kt                             # [KEEP] NavDisplay back-stack & global sheets
│   ├── AnimaShellViewModel.kt                      # [KEEP] NavBarStyle, CF prompts, Explore presets
│   ├── AnimaRepoDialogs.kt                         # [KEEP] Deep-link add-repo confirmation modal
│   ├── AnimaHazeEffect.kt                          # [KEEP] Haze blur state provider
│   └── bar/                                        # [NEW] Split 560L AnimaBottomBar.kt
│       ├── AnimaBottomBar.kt                       # [SPLIT] Entry point + TopLevelDestination + style switcher
│       ├── AnimaNavBarScrollState.kt               # [SPLIT] NestedScrollConnection & collapse state
│       ├── FloatingJellyBottomBar.kt               # [SPLIT] Floating pill + jelly bar
│       ├── DockedJellyBottomBar.kt                 # [SPLIT] Docked OLED glass bar
│       ├── glass/                                  # [MOVE] GlassBarShader.kt, GlassBarSurface.kt
│       └── jelly/                                  # [MOVE] JellyDrawing.kt, JellyMotion.kt, JellySpring.kt, JellyTabs.kt
│
├── core/
│   ├── common/
│   │   ├── AppDispatchers.kt                       # [KEEP]
│   │   ├── CoroutineExt.kt                         # [KEEP]
│   │   ├── DateFormatters.kt                       # [MERGE] Absorbs ScheduleTimeFormatter
│   │   ├── Formatters.kt                           # [NEW] formatBytes, formatPlaybackTime, formatCompactCount, formatMetaLine
│   │   └── StringExt.kt                            # [NEW] sanitizeId, cleanSynopsisCopy
│   ├── model/                                      # Pure @Immutable / @Serializable contracts
│   │   ├── AddonManifestModels.kt                  # [KEEP]
│   │   ├── AnimeModels.kt                          # [KEEP]
│   │   ├── CanonicalModels.kt                      # [KEEP]
│   │   ├── CatalogModels.kt                        # [MERGE] Absorbs DiscoveryModels + DubInfoModels
│   │   ├── DiagnosticModels.kt                     # [KEEP]
│   │   ├── DownloadModels.kt                       # [MERGE] Absorbs Mp4DownloadModels
│   │   ├── EpisodeModels.kt                        # [KEEP]
│   │   ├── StreamModels.kt                         # [KEEP]
│   │   └── SubtitleStyleModels.kt                  # [KEEP]
│   ├── designsystem/
│   │   ├── theme/                                  # [KEEP] AnimaColors, AnimaMotion, AnimaTheme, AnimaTypography
│   │   └── components/
│   │       ├── AnimaIcons.kt                       # [NEW] Typed icon registry
│   │       ├── AnimaGlass.kt                       # [MERGE] Glass surface + AnimaGlassIconButton
│   │       ├── AnimaChips.kt                       # [NEW] AnimaFilterChip, SegmentedSwitch, MetaDotRow
│   │       └── ...                                 # [KEEP] AnimaImage, BackdropFocus, CfChallengeBottomSheet, ContinueWatchingCard, MonochromePill, PosterCard, SectionHeader, ShimmerPlaceholders, SubtitlePreview, SubtitleStyleEditor
│   ├── datastore/                                  # [KEEP] UserPreferences, UserPreferencesStore, DataStoreOtaStateStore, PlaybackBandwidthStore
│   ├── data/
│   │   ├── db/                                     # [KEEP] AnimaDatabase (v5), Cache*, Download*, Watch*
│   │   ├── catalog/
│   │   │   ├── CatalogRepository.kt                # [REFACTOR] Trim pass-through bloat
│   │   │   ├── HomeCatalogService.kt               # [CLEAN] <300L; shared applyDubFlags
│   │   │   ├── CatalogSearchService.kt             # [CLEAN] Shared applyDubFlags
│   │   │   ├── CatalogCacheHelper.kt               # [MERGE] Absorbs SeedCardCache
│   │   │   └── ...                                 # [KEEP] AnimeDetail*, WatchProgressRepository, CanonicalIdHelper, CatalogEpisodeHelper, EpisodeGuideMerger, EpisodeReleaseEvaluator, SeasonGraphBuilder
│   │   ├── artwork/                                # [SPLIT] HdArtworkResolver (<250L) + HdArtworkSources; [KEEP] ArtworkModels, ArtworkScoring
│   │   ├── dub/                                    # [MERGE] DubInfoParser (absorbs DubInfoModels); [KEEP] DubInfoRepository (owns applyDubFlags)
│   │   └── backup/                                 # [KEEP] BackupModels, BackupCodec, BackupRepository
│   ├── network/                                    # [KEEP ALL] AnimaHttpClient, Cronet*, HttpFetchModels, DomainCookieJar, StreamHeaderRegistry, CancelTokenRegistry, SsrfGuard, RepoDeepLinkValidator, CfChallengeModels, WebViewCfChallengeSolver
│   ├── engine/                                     # [MERGE] AddonHealthTracker (absorbs AddonHealthModels), EngineCrypto (absorbs EngineCryptoCompression); [SPLIT] OtaUpdateManager (<250L); [KEEP ALL OTHERS]
│   ├── playback/                                   # [MERGE] PlayerPlaybackModels (absorbs PlayerModels + PlayerManagerModels), StreamFormatting (absorbs StreamBadgeBuilder + StreamLabelSanitizer); [KEEP ALL OTHERS]
│   ├── subtitle/                                   # [SPLIT] PlayerSubtitleController (<250L); [KEEP ALL OTHERS]
│   └── download/                                   # [SPLIT] HlsParallelDownloader (<250L); [CLEAN] OfflineDownloadHelper; [KEEP ALL OTHERS]
│
└── feature/
    ├── home/                                       # [KEEP] HomeViewModel, HomeScreen, HomeRails, HomeQuickActionSheet
    │   └── hero/                                   # [SPLIT] HomeHeroSpotlight, HomeHeroSlide, HomeHeroMeta
    ├── explore/                                    # [KEEP] ExploreViewModel, ExploreScreen, ExploreSearchHeader; [MERGE] ExploreFilterSheet (absorbs ExploreFilterCatalog)
    ├── schedule/                                   # [KEEP] ScheduleViewModel; [SPLIT] ScheduleScreen (<250L), ScheduleHeaderAndTabs, ScheduleRowCard (<250L)
    ├── library/                                    # [KEEP] LibraryViewModel, LibraryWatchlistCards, LibraryDownloadsSection, LibraryDownloadCards; [SPLIT] LibraryScreen (<250L), LibraryWatchlistManageSheet
    ├── details/                                    # [REORGANIZED]
    │   ├── DetailsScreen.kt                        # [KEEP] <280L
    │   ├── state/                                  # [SPLIT] DetailsViewModel (<300L); [KEEP] DetailsDownloadResolver, DetailsSeasonMapper, DetailsUiModels
    │   ├── components/                             # [MERGE] DetailsArtworkBackdrop (absorbs DetailsBackground); [SPLIT] DetailsChromeBars, DetailsHeroSection, DetailsSynopsisAndSpecs, DetailsSeasonsPage, DetailsEpisodeControls; [KEEP] DetailsContentBody, DetailsCastAndTrailer, DetailsEpisodeRow, DetailsEpisodeActions
    │   └── sheets/                                 # [SPLIT] DetailsMoreInfoSheet, DetailsInfoLedger, DetailsBatchDownloadSheet; [KEEP] DetailsWatchlistSheet, DetailsEpisodeDownloadSheet, DetailsDownloadCandidateRow
    ├── player/
    │   ├── PlayerScreen.kt, PlayerRouteEffects.kt  # [KEEP]
    │   ├── state/                                  # [KEEP ALL] Clean PlayerStreamHelper & StreamSizeProber
    │   ├── landscape/                              # [SPLIT] PlayerControlsOverlay, PlayerTopBar, PlayerBottomControls, PlayerSkipAndNextRow; [KEEP] PlayerVideoStage, PlayerGestureOverlay, PlayerGestureHuds, PlayerSeekBar, PlayerSideDrawer
    │   ├── portrait/                               # [SPLIT] PlayerPortraitSourceBar, PlayerPortraitEpisodeRows; [KEEP] PlayerPortraitScreen, PlayerPortraitSheets
    │   └── sheets/                                 # [SPLIT] ServerPickerSheet, ServerStreamCard, AudioSubsSheet; [KEEP] SettingsAndEpisodesSheet
    ├── extensions/                                 # [KEEP ALL] Clean ExtensionsAddonCards (AnimaIcons)
    └── settings/                                   # [REORGANIZED]
        ├── SettingsViewModel.kt                    # [KEEP]
        ├── SettingsScreen.kt, SettingsRootList.kt  # [SPLIT] <220L each
        ├── components/                             # [SPLIT] SettingsRowComponents, SettingsHeaderAndSearch; [MOVE] SettingsDialogs
        └── pages/                                  # [MOVE] NavigationBarSettingsSheet, PlaybackSettingsPage, SubtitleSettingsPage, StorageSettingsPage, MetadataSettingsPage, AboutSettingsPage
```