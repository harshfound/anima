# Anima Codebase Map

Structural reference for `com.anima.app` (`248` source `.kt` files, `27` unit test `.kt` files, Room schema v5).

## 1. Entry Points, Process Model & DI

| Component | Path | Responsibility |
|---|---|---|
| Application | `AnimaApp.kt` | Installs crash handler, initializes Koin (`core`, `engine`, `data`, `player`, `ui`), configures Coil 3 (`22%` RAM / `150 MB` disk cache + shared `AnimaHttpClient`) |
| Main Activity | `MainActivity.kt` | Edge-to-edge setup, splash screen, `anima://add-repo` deep-link validation (`RepoDeepLinkValidator`), legacy pre-API 31 PiP trigger |
| Crash Isolation | `AnimaCrashHandler.kt`, `CrashActivity.kt` | Catches uncaught exceptions and launches isolated `:crash` process UI |
| Koin Graph | `di/{Core,Engine,Data,Player,Ui}Module.kt` | Singletons for HTTP/Cronet/DB/QuickJS/DownloadStore, factories for `Media3PlayerManager`, `viewModel` bindings for shell + 8 features |

## 2. Navigation 3 & Shell

| File | Responsibility |
|---|---|
| `navigation/AnimaRoute.kt` | `@Serializable` `NavKey` destinations: `Home`, `Schedule`, `Search`, `Library`, `Settings`, `Extensions(pendingRepoUrl)`, `Details(animeId, sharedKeyPrefix)`, `Player(...)` |
| `navigation/AnimaNavHost.kt` | `NavDisplay` back-stack orchestration, `SkeletonAnimationProvider`, smooth depth-slide + crossfade screen transitions, global `CfChallengeBottomSheet`, `anima://add-repo` modal |
| `navigation/AnimaShellViewModel.kt` | Exposes `NavBarStyle` preference, CF prompts, and Home rail-to-Explore preset navigation |
| `navigation/AnimaBottomBar.kt`, `AnimaHazeEffect.kt`, `jelly/*`, `glass/*` | Floating Liquid Glass + Jelly Pill & Docked OLED Glass navigation bar (`AnimaNavBarScrollState`, AGSL refraction on API 33+) |

## 3. Core Modules (`core/`)

| Package | Key Symbols | Ownership |
|---|---|---|
| `core/common/` | `AppDispatchers`, `DateFormatters`, `CoroutineExt` (`suspendRunCatching`) | Injectable coroutine dispatchers, cancellation-safe `suspendRunCatching`, `ThreadLocal` ISO-8601 UTC parsers and schedule formatters |
| `core/model/` | `AnimeModels`, `EpisodeModels`, `StreamModels`, `AddonManifestModels`, `CanonicalModels`, `DiagnosticModels`, `DownloadModels`, `CatalogModels`, `SubtitleStyleModels` | Pure `@Immutable` / `@Serializable` contracts shared across engine, data, playback, and UI |
| `core/designsystem/` | `theme/{AnimaColors,AnimaTypography,AnimaTheme,AnimaMotion}`, `components/*` | Dark-first tokens, `AnimaImage`, `BackdropFocus`, `PosterCard`, `ContinueWatchingCard`, `SectionHeader`, synced `ShimmerPlaceholders`, `SubtitleStyleEditor`, `CfChallengeBottomSheet` |
| `core/datastore/` | `UserPreferencesStore`, `DataStoreOtaStateStore`, `PlaybackBandwidthStore` | `DataStore<Preferences>` storage for user settings, OTA active/good bundle pointers, and Wi-Fi/cellular bitrate snapshots |
| `core/data/db/` | `AnimaDatabase`, `WatchDaos`, `CacheDaos`, `DownloadDao`, `EngineCacheRoomStorage` | Room v5 (`anima.db`) with `MIGRATION_3_4`, `MIGRATION_4_5`, and exported JSON schemas in `app/schemas/` |
| `core/data/catalog/` | `CatalogRepository`, `HomeCatalogService`, `CatalogSearchService`, `AnimeDetailService`, `AnimeDetailComposer`, `AnimeDetailSupport`, `WatchProgressRepository`, `SeasonGraphBuilder`, `EpisodeGuideMerger`, `EpisodeReleaseEvaluator`, `SeedCardCache` | SWR catalog caching, prequel/sequel graph traversal, AniList/AniZip/Kitsu/AnimeFiller guide merging, watch history/watchlist ops |
| `core/data/artwork/` | `HdArtworkResolver`, `ArtworkScoring`, `ArtworkModels` | Fanart/TMDB/AniList poster, backdrop, and ClearLogo resolution with Room caching |
| `core/data/dub/` | `DubInfoRepository`, `DubInfoParser`, `DubInfoModels` | Cached MAL-Dubs & AniSchedule lookup for episode dub availability |
| `core/data/backup/` | `BackupRepository`, `BackupCodec`, `BackupModels` | Full preferences, watchlist, and watch-history JSON export/import |
| `core/network/` | `AnimaHttpClient`, `AnimaCronetProvider`, `AnimaCronetHttpExecutor`, `PlatformHttpEngineRunner`, `CronetEngineRunner`, `DomainCookieJar`, `StreamHeaderRegistry`, `SsrfGuard`, `WebViewCfChallengeSolver`, `RepoDeepLinkValidator` | Shared OkHttp 5 / API 34+ `HttpEngine` / Play Services Cronet stack, async cookie persistence, SSRF IP filtering, interactive Turnstile solver |
| `core/engine/` | `AddonRuntime`, `AddonVmExecutor`, `AddonRequestCodec`, `AddonSessionPool`, `WarmAddonSession`, `AnimaHostBridge`, `HostHttpTranslator`, `EngineCrypto`, `EngineCryptoCompression`, `AddonRepository`, `AddonResourceExecutor`, `AddonPlaybackOrchestrator`, `AddonDiagnosticRunner`, `OtaUpdateManager`, `OtaBundleInstaller`, `OtaManifestStore`, `MirrorRegistryManager`, `BytecodeCache`, `SwrCacheStore`, `LoopbackHlsServer` | Bounded LRU QuickJS VM pool, `globalThis.AnimaHost` host API, lossless `ByteArray` `XOR+gzip`/AES/HMAC/PBKDF2 crypto, SHA-256 OTA updates with 2-strike rollback, localhost HLS rewrite server |
| `core/playback/` | `Media3PlayerManager`, `Media3ExoPlayerFactory`, `Media3PlayerCallbacks`, `Media3SourcePreparer`, `PlayerDataSourceRouter`, `PlayerHeaders`, `PlayerFailoverCoordinator`, `PlayerTrackController`, `TwoPhaseLoadErrorPolicy`, `StreamSelector`, `StreamBadgeBuilder`, `StreamLabelSanitizer`, `SkipTimeMatcher`, `DataUriCodec`, `PipHelper`, `ExternalPlayerLauncher`, `PlayerModels`, `PlayerManagerModels` | Media3 playback lifecycle, strict per-stream header isolation, failover/stall recovery, track selection, Android O+ PiP, external player launch |
| `core/subtitle/` | `SubtitleEngine`, `PlayerSubtitleController`, `HybridSubtitleParserFactory`, `AssFontPrefetcher`, `AssStyleOverrider`, `SubtitleFormatting`, `SubtitleOverlay`, `SubtitleStyleConfig` | `ass-media` JNI + Compose subtitle overlay, ASS font prefetch & style overrides |
| `core/download/` | `AnimaDownloadStore`, `DownloadStorePersistence`, `DownloadEnqueueCoordinator`, `AnimaDownloadService`, `ParallelDownloadCoordinator`, `HlsParallelDownloader`, `HlsMediaRemuxer`, `HlsPlaylistModels`, `HlsPlaylistParser`, `HlsSizeProber`, `ParallelMp4Downloader`, `Mp4ChunkWorker`, `Mp4DownloadModels`, `DownloadIntegrityValidator`, `DownloadNotificationHelper`, `OfflineDownloadHelper`, `OfflineSubtitleFetcher` | Chunked MP4 & parallel HLS offline downloads, integrity validation, foreground service, offline subtitle/font persistence |

## 4. Bundled QuickJS Add-ons (`app/src/main/assets/addons/`)

| Add-on | Bundle | Resources | Priority |
|---|---|---|---|
| `anilist` | `anilist.mjs` | `catalog`, `meta`, `schedule` | `10` |
| `anizip` | `anizip.mjs` | `mappings`, `episodes` | `12` |
| `aniskip` | `aniskip.mjs` | `skip` | `14` |
| `kitsu` | `kitsu.mjs` | `catalog`, `meta`, `episodes` | `20` |
| `opensubtitles` | `opensubtitles.mjs` | `subtitles` | `25` |
| `animefiller` | `animefiller.mjs` | `episodes` | `30` |

## 5. Feature Modules (`feature/`)

| Feature | ViewModel / Coordinator | UI & Helpers |
|---|---|---|
| `home/` | `HomeViewModel` | `HomeScreen`, `HomeHeroSpotlight`, `HomeRails`, `HomeQuickActionSheet` |
| `schedule/` | `ScheduleViewModel` | `ScheduleScreen`, `ScheduleRowCard`, `ScheduleTimeFormatter` |
| `explore/` | `ExploreViewModel` | `ExploreScreen`, `ExploreSearchHeader`, `ExploreFilterSheet`, `ExploreFilterCatalog` |
| `library/` | `LibraryViewModel` | `LibraryScreen`, `LibraryWatchlistCards`, `LibraryDownloadsSection`, `LibraryDownloadCards` |
| `details/` | `DetailsViewModel`, `DetailsDownloadResolver`, `DetailsSeasonMapper` | `DetailsScreen`, `DetailsBackground`, `DetailsArtworkBackdrop`, `components/DetailsContentBody`, `DetailsHero`, `DetailsChromeBars`, `DetailsCastAndTrailer`, `DetailsSeasonsPage`, `DetailsEpisodeControls`, `DetailsEpisodeRow`, `DetailsEpisodeActions`, `DetailsMoreInfoSheet`, `DetailsWatchlistSheet`, `DetailsEpisodeDownloadSheet`, `DetailsDownloadCandidateRow`, `DetailsBatchDownloadSheet` |
| `player/` | `state/` (`PlayerViewModel`, `PlayerStateObservers`, `PlayerSessionData`, `PlayerUiModels`, `PlayerProgressCoordinator`, `PlayerStreamSessionCoordinator`, `PlayerProgressiveStreamResolver`, `PlayerControlsDelegate`, `PlayerStreamHelper`, `StreamSizeProber`) | `PlayerScreen`, `PlayerRouteEffects`; `landscape/` (`PlayerVideoStage`, `PlayerControlsOverlay`, `PlayerGestureOverlay`, `PlayerGestureHuds`, `PlayerOverlayButtons`, `PlayerSeekBar`, `PlayerSideDrawer`); `portrait/` (`PlayerPortraitScreen`, `PlayerPortraitRows`, `PlayerPortraitSheets`); `sheets/` (`ServerPickerSheet`, `AudioSubsSheet`, `SettingsAndEpisodesSheet`) |
| `extensions/` | `ExtensionsViewModel`, `ExtensionsStateAssembler` | `ExtensionsScreen`, `ExtensionsAddonCards`, `ExtensionsRepoCards`, `ExtensionsAddRepoSheet`, `ExtensionsSettingsSheet` |
| `settings/` | `SettingsViewModel` | `SettingsScreen`, `SettingsComponents`, `SettingsDialogs`, `NavigationBarSettingsSheet`, `PlaybackSettingsPage`, `SubtitleSettingsPage`, `StorageSettingsPage`, `MetadataSettingsPage`, `AboutSettingsPage` |

## 6. Build, CI & Tests

- **CI/CD**: `.github/workflows/android-apk.yml` — runs `testDebugUnitTest` + `lintDebug`, configures release signing (from `ANDROID_KEYSTORE_BASE64` secret or ephemeral `keytool` fallback), builds `assembleRelease` (`arm64-v8a`), verifies signature via `apksigner`, uploads signed APK + `.sha256`, and attaches to GitHub Releases on `v*` tags.
- **Unit Tests (`app/src/test/java/com/anima/app/`)**: `core/datastore/`, `core/data/`, `core/engine/`, `core/playback/`, `core/subtitle/`, `core/download/`, and `feature/` suites (`27` files, `92` JUnit tests).
