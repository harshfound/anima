# Anima Android Agent Guide

## Stack & Build
- Kotlin 2.4.21 on AGP 9.5.3 (built-in Kotlin; never add `org.jetbrains.kotlin.android`), JDK 21, `compileSdk = 37.1`, `targetSdk = 36`, `minSdk = 24`, `abiFilters = ["arm64-v8a"]`.
- UI: 100% Jetpack Compose + Material 3, Navigation 3 (`NavDisplay`, `@Serializable` `AnimaRoute`), Coil 3, Haze 2.2.0.
- DI & State: Koin 4.2.1 (`di/{Core,Engine,Data,Player,Ui}Module`), Clean MVVM + `StateFlow` / shared `Flow` effects.
- Media & Sandbox: Media3 1.11.1 (`ContentFrame` + `SURFACE_TYPE_SURFACE_VIEW`) + `ass-media`, QuickJS (`quickjs-kt`), OkHttp 5 / Cronet (`HttpEngine`), Room v5 (`app/schemas/`), DataStore (`core/datastore/`).

## Hard Architectural Rules
- **UI**: No XML layouts, `Fragment`, `ViewBinding`, `PlayerView`, Accompanist, or Navigation 2. Never apply Haze over video `SurfaceView`.
- **Networking & Playback**: Never use `DefaultHttpDataSource` or `exoPlayer2`. Route HTTP media via `PlayerHeaders` (`OkHttpDataSource` / Cronet + `StreamHeaderRegistry`). Keep ViewModels free of raw Room DAOs and avoid `koinInject()` inside screens.
- **Storage**: Use `DataStore<Preferences>` (`core/datastore/`) for prefs, OTA state, and bandwidth estimates—never `SharedPreferences`. Preserve Room v5 migrations (`AnimaDatabase`).
- **QuickJS & Security**: Preserve `globalThis.AnimaHost` (`AnimaHostBridge`), lossless `ByteArray` `XOR + gzip` decoding (`EngineCrypto`), SHA-256 OTA verification with 2-strike rollback, and `SsrfGuard` private/loopback IP blocking.
- **Compose Hygiene**: Target `>=48.dp` touch targets, use `LocalWindowInfo` instead of `LocalConfiguration` for sizing, and never read `StateFlow.value` during composition.

## Package Boundaries (`com.anima.app`)
- `di/` — Koin module definitions (`coreModule`, `engineModule`, `dataModule`, `playerModule`, `uiModule`).
- `navigation/` — `AnimaRoute`, `AnimaNavHost`, `AnimaNavDisplay`, `AnimaShellViewModel`, `AnimaRepoDialogs`, `bar/` (`AnimaBottomBar`, `AnimaNavBarScrollState`, `DockedJellyBottomBar`, `FloatingJellyBottomBar`).
- `core/common/` — `AppDispatchers`, `DateFormatters`, `Formatters`, `CoroutineExt` (`suspendRunCatching`).
- `core/model/` — Immutable `@Immutable` / `@Serializable` domain models.
- `core/designsystem/` — `theme/` tokens and reusable `components/`.
- `core/datastore/` — `UserPreferencesStore`, `DataStoreOtaStateStore`, `PlaybackBandwidthStore`.
- `core/data/` — `db/` (Room v5 + DAOs), `artwork/`, `backup/`, `dub/`, `catalog/`.
- `core/network/` — `AnimaHttpClient`, `CronetProvider` (`AnimaCronetProvider`), `CronetHttpExecutor` (`AnimaCronetHttpExecutor`), `DomainCookieJar`, `SsrfGuard`, `StreamHeaderRegistry`, `WebViewCfChallengeSolver`.
- `core/engine/` — `AddonRuntime`, `AddonVmExecutor`, `AddonRequestCodec`, `AddonRepository`, `AddonResourceExecutor`, `AnimaHostBridge`, `OtaUpdateManager`, `MirrorRegistryManager`, `BytecodeCache`, `EngineCrypto`, `LoopbackHlsServer`.
- `core/playback/` — `Media3PlayerManager`, `Media3ExoPlayerFactory`, `Media3PlayerCallbacks`, `Media3SourcePreparer`, `PlayerDataSourceRouter`, `PlayerFailoverCoordinator`, `PlayerTrackController`, `PipHelper`.
- `core/subtitle/` — `SubtitleEngine`, `PlayerSubtitleController`, `HybridSubtitleParserFactory`, `AssFontPrefetcher`, `AssStyleOverrider`.
- `core/download/` — `AnimaDownloadStore`, `DownloadStorePersistence`, `DownloadEnqueueCoordinator`, `AnimaDownloadService`, `ParallelDownloadCoordinator`, `HlsParallelDownloader`, `ParallelMp4Downloader`.
- `feature/<name>/` — Isolated screens, state models, coordinators, and ViewModels (`home/{hero}`, `schedule`, `explore`, `library`, `details/{state,components,sheets}`, `player/{state,landscape,portrait,sheets}`, `extensions`, `settings/{components,pages}`).

## Git, Versioning & Changelog Standards
All commits, releases, and changelog entries MUST follow these three specifications:
- **Conventional Commits 1.0.0**: Format every commit message as `<type>[optional scope][!]: <description>` (with optional blank-line-separated body and `git-trailer` footers). Use `feat` for new features (`MINOR`), `fix` for bug fixes (`PATCH`), `!` or `BREAKING CHANGE:` footer for incompatible API/contract changes (`MAJOR`), and `refactor`, `docs`, `chore`, `test`, `build`, `ci`, `perf`, `style`, or `revert` as appropriate.
- **Semantic Versioning 2.0.0**: Keep `versionName` (`MAJOR.MINOR.PATCH`) and monotonically incremented `versionCode` in `app/build.gradle.kts` synchronized with annotated release tags (`vX.Y.Z`, e.g., `git tag -a v0.1.0 -m "Release version 0.1.0"`). During `0.y.z` initial development, start at `0.1.0` and bump `MINOR` for new features or substantial internal improvements and `PATCH` for bug fixes.
- **Keep a Changelog 1.1.0**: Maintain `CHANGELOG.md` at repository root with `## [Unreleased]` at the top and reverse-chronological dated sections (`## [X.Y.Z] - YYYY-MM-DD`, ISO-8601). Group human-readable notes under `Added`, `Changed`, `Deprecated`, `Removed`, `Fixed`, and `Security`, and never dump raw git commit logs into the changelog.

## Verification
```bash
./gradlew testDebugUnitTest assembleDebug lintDebug
```
Release builds use `./gradlew assembleRelease` with `SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`, and optional `TMDB_API_KEY`.
