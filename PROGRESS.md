# Anima Session Progress

- **Status:** `2026-12-17` | `main` (`v0.15.0` Flagship Schedule & Library Redesign + AniList v1.2.0 SDK) | `./gradlew testDebugUnitTest lintDebug assembleRelease` verified
- **Exact Resume Point:** Proceed to the next requested screen overhaul (`Explore` / `Settings` / `Player`) cleanly.

- **Recent Wins:**
  - Upgraded `sdk/src/addons/anilist` to `v1.2.0` (`anilist.mjs` + `manifest.json`) with automatic multi-page airing schedule pagination and updated `CatalogSearchService.observeAiringSchedule` with `forceRefresh`.
  - Redesigned `feature/schedule/` with a 14-day interactive calendar strip, arbitrary `DatePickerDialog` date jumping, inline Search, Watchlist cross-referencing (`My List` badges + 1-tap bookmarking), `All`/`My List`/`Upcoming`/`Aired`/`Dub` filters, time-of-day grouping, `12h`/`24h` toggle, and `Airing Next` spotlight card.
  - Redesigned `feature/library/` with cross-tab search, status filter pills, `WatchlistManageBottomSheet` (`+1/-1` episode counter & status switcher), `Pause All`/`Resume All` download queue batch controls in `AnimaDownloadStore`, live `StatFs` device storage breakdown bar, and confirmation dialogs on destructive clears/deletes.

- **Decisions & Dead-Ends:**
  - **Locked:** Keep Pure OLED dark monochrome styling on ALL Player screens and sheets — never apply colored `DetailsBackground` cinematic/blurry artwork backdrops inside Player.
  - **Locked:** Keep hardware-accelerated `AnimaAsyncImage` (`allowHardware(true)`); extract `kmpalette` colors via a separate `128px` offscreen `ImageRequest` (`allowHardware(false)`).
  - **Locked:** `AnimaTitleLogo` reserves fixed height during `AsyncImagePainter.State.Loading` (never render fallback text during decode); Hero `BackdropFocusState` must never gate opacity to `0f` in recycled `HorizontalPager` slides.
  - **Locked:** Switching seasons updates `activeSeasonId`/`episodes` in-place while preserving canonical `state.detail` artwork & `franchiseTitle`.
  - **Dead-End:** `DefaultAllocator` in Media3 1.11.1 accepts at most 3 args (`DefaultAllocator(true, 64 * 1024, 64)`); 4-arg constructor fails compilation.
  - **Dead-End:** Never mention external reference project names in `CHANGELOG.md`, commits, or user-facing strings.

- **Active Blockers / Fragile Areas:**
  - `BandwidthAndDateFormatterTest` can occasionally fail under heavy parallel Gradle load due to a `150ms` DataStore flush delay; passes reliably on re-run.
