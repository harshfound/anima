# Anima

Android anime streaming, episode tracking, and offline download client built with Jetpack Compose, Media3, and a sandboxed QuickJS add-on runtime. Catalog metadata, episode guides, subtitles, and stream providers run as hot-updatable JavaScript bundles isolated behind a Kotlin host bridge.

## Screenshots

| Home & Discovery | Anime Details | Media3 Player |
| :---: | :---: | :---: |
| _Add `docs/home.png` later_ | _Add `docs/details.png` later_ | _Add `docs/player.png` later_ |

## Features

- **Home & Airing Schedule**: Reads cached Room snapshots first on cold start, then refreshes AniList rails, spotlight artwork/logos, and local-timezone airing countdowns in the background.
- **Explore & Search**: Debounced search with season, year, format, status, genre, sort, pagination, and SFW/adult preference filtering.
- **Anime Details**: Builds prequel/sequel relation chains (`SeasonGraphBuilder`), merges AniZip/Kitsu/AnimeFiller episode metadata, overlays English dub availability (`DubInfoRepository`), and manages watchlist status.
- **Media3 Player**: Plays HLS, DASH, MP4, and local downloads via `ContentFrame` (`SURFACE_TYPE_SURFACE_VIEW`) with strict per-stream header isolation (`StreamHeaderRegistry`), adaptive DataStore bandwidth estimation, automatic source failover, `ass-media` libass rendering with prefetched fonts, custom Compose subtitle styling, AniSkip intro/outro/recap markers, swipe brightness/volume/2x-hold gestures, Picture-in-Picture, and external player handoff.
- **Offline Downloads**: Downloads HLS streams and multi-chunk MP4 files (`HlsParallelDownloader`, `ParallelMp4Downloader`) with subtitle/ASS font persistence and foreground notifications (`AnimaDownloadService`).
- **Sandboxed Add-ons & OTA**: Executes `.mjs` bundles inside QuickJS (`globalThis.AnimaHost`) with memory/timeout limits, `SsrfGuard` private-IP blocking, SHA-256 OTA verification with 2-strike rollback, `anima://add-repo` deep-link repo installation, dynamic per-addon settings, and a WebView Cloudflare challenge sheet.
- **Library, Settings & Recovery**: Tracks Watchlist tabs and Continue Watching state, exports/imports full JSON backups (`BackupRepository`), switches between Floating Pill and Docked Haze navigation bars, and isolates crashes in a `:crash` process (`CrashActivity`).

## Architecture & Stack

- **Pattern**: Feature-first Clean MVVM with Unidirectional Data Flow (`StateFlow` UI state + one-shot `Effect` flows).
- **UI**: 100% Jetpack Compose + Material 3 (`core/designsystem`), Navigation 3 (`AnimaRoute`), Coil 3 (`OkHttpNetworkFetcherFactory`), Haze 2.2.0 (bottom bar/dialogs only; never over video `SurfaceView`).
- **DI & Async**: Koin 4.2.1 (`di/*.kt`), Kotlin Coroutines, `kotlinx.serialization`, Kermit logging.
- **Storage & Network**: Room v5 (`AnimaDatabase`), `DataStore<Preferences>` (`core/datastore`), OkHttp 5, Cronet / `HttpEngine` (API 34+), QuickJS (`quickjs-kt`).

```text
app/src/main/java/com/anima/app/
├── AnimaApp.kt / MainActivity.kt / CrashActivity.kt
├── di/                 # Koin modules (core, engine, data, player, ui)
├── navigation/         # Navigation 3 routes, NavDisplay host, shell VM, bottom bar
├── core/
│   ├── common/         # Shared dispatchers and ThreadLocal date formatters
│   ├── model/          # Immutable @Serializable domain models
│   ├── datastore/      # DataStore stores (prefs, OTA metadata, bandwidth)
│   ├── designsystem/   # Dark-first theme tokens and shared Compose primitives
│   ├── data/           # Room DB v5, artwork, backup, catalog services, dub info
│   ├── network/        # OkHttp 5, Cronet/HttpEngine, async cookie jar, SSRF, CF solver
│   ├── engine/         # QuickJS pool, AnimaHost bridge, crypto, OTA, loopback HLS
│   └── player/         # Media3 controller, failover, subtitles, parallel downloaders
└── feature/            # home, schedule, explore, library, details, player, extensions, settings
```

## Getting Started

### Prerequisites

- **JDK**: 21 (`jvmToolchain(21)`)
- **Android SDK**: `compileSdk` 37 (minor 1), `targetSdk` 36, `minSdk` 24
- **Target ABI**: `arm64-v8a` (`ndk.abiFilters`)

### Build, Test & Release

```bash
git clone <your-repo-url>
cd Anima

# Run unit tests (26 suites / 90 tests) and Android Lint
./gradlew testDebugUnitTest lintDebug

# Build debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Build R8-minified signed arm64-v8a release APK
SIGNING_KEYSTORE_PATH=/path/to/release.keystore \
SIGNING_STORE_PASSWORD=*** \
SIGNING_KEY_ALIAS=*** \
SIGNING_KEY_PASSWORD=*** \
TMDB_API_KEY=optional_key \
./gradlew assembleRelease
```

### GitHub Actions CI/CD

Pushing to GitHub triggers `.github/workflows/android-apk.yml`, which runs `testDebugUnitTest` + `lintDebug` and builds a verified `Anima-v<versionName>-arm64-v8a-signed.apk` artifact (and publishes a GitHub Release on `v*` tags).

- **Optional Secrets** (`Settings -> Secrets and variables -> Actions`): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`, and `TMDB_API_KEY`.
- If signing secrets are omitted, CI signs with an ephemeral PKCS12 keystore generated via `keytool` so initial builds still produce an installable APK.

## Notes

- **Stream Providers**: Core bundled add-ons (`anilist`, `anizip`, `aniskip`, `kitsu`, `opensubtitles`, `animefiller`) cover metadata, schedules, subtitles, and skip markers only; install stream provider repositories from **Extensions** or via `anima://add-repo?url=...`.
- **License**: No `LICENSE` file is currently present in the repository root.
