# Cloudflare Worker Extension Delivery & Pre-bundled Repo Design

**Date:** 2026-12-17
**Status:** Approved for implementation (Play Integrity deferred to post-release)

## 1. Intent & Why

Protect Anima's 10 external stream extensions (`extensions/`) from casual script-kiddie scraping and source copying while keeping Anima (`app/`) open-source and preserving 100% on-device playback reliability (including residential-IP and `WebViewCfChallengeSolver` providers).

## 2. Goals & Non-Goals

- **Goals:**
  - Host and deliver `manifest.json`, `mirrors.json`, obfuscated `.mjs` bundles, and addon logos from a Cloudflare Worker (`rawsilex` account).
  - Pre-bundle the Worker `manifest.json` URL in the Android APK so normal users get stream providers out-of-the-box without manually searching for or pasting repo URLs.
  - Enable the top 5 stream providers by default (`reanime`, `anilight`, `anikoto`, `animex`, `anizone`) and keep the remaining 5 (`miruro`, `xanime`, `anipm`, `kickassanime`, `gotaku`) disabled by default (`defaultEnabled: false`), while allowing users to toggle any of them ON in **Settings -> Extensions**.
  - Protect Worker bundles with build-time JS obfuscation + short-lived HMAC-SHA256 signed URLs (`?exp=...&sig=...`) + anti-bot header/rate checks.
  - Leave a clean, documented `verifyAppAttestation()` hook in the Worker and app for adding Google Play Integrity once the production release keystore SHA-256 is finalized.
- **Non-Goals:**
  - Play Integrity enforcement right now (deferred until release keystore is finalized).
  - Server-side stream extraction on Cloudflare Workers (would break residential-IP / IP-locked CDNs).

## 3. Architecture

### Part A: SDK & Extensions (`app/sdk/` + `extensions/`)
1. **Default-enabled metadata (`defaultEnabled`):**
   - `build.mjs` preserves `defaultEnabled` (default `true`) from `addon.json` into `manifest.json`.
   - Top 5 (`reanime`, `anilight`, `anikoto`, `animex`, `anizone`): `defaultEnabled: true`.
   - Secondary 5 (`miruro`, `xanime`, `anipm`, `kickassanime`, `gotaku`): `defaultEnabled: false`.
2. **Build-time JS Obfuscation:**
   - When `ANIMA_OBFUSCATE=1`, `build.mjs` runs QuickJS-safe `javascript-obfuscator` on compiled `.mjs` bundles **before** `scanQuickJsPurity` and QuickJS WASM boot verification, guaranteeing every obfuscated bundle still boots and passes conformance in QuickJS.
   - Support `ANIMA_PUBLIC_BASE_URL` in `build.mjs` so `manifest.json` / `mirrorsUrl` / `logo` URLs can target a Cloudflare Worker domain cleanly.

### Part B: Cloudflare Worker (`extensions/worker/`)
1. **Storage:** Uses Cloudflare Worker Static Assets / KV (`ADDONS_KV` or Worker Assets) for `manifest.json`, `mirrors.json`, `dist/*.mjs`, and `assets/logos/*.png`.
2. **Routes:**
   - `GET /manifest.json`: Runs `verifyAppAttestation()` (no-op while `PLAY_INTEGRITY_ENABLED !== "true"`), checks basic client headers, and dynamically rewrites each addon's `url` (and `mirrors`) to short-lived HMAC-SHA256 signed URLs (`/bundle/<id>.mjs?exp=<unix>&sig=<hex>`, 5-minute TTL).
   - `GET /bundle/:id.mjs`: Validates `exp` (not expired) and `sig` (constant-time HMAC-SHA256 check using Worker secret `BUNDLE_SIGNING_SECRET`), checks anti-bot headers, and serves the obfuscated `.mjs` with `Cache-Control: no-store`.
   - `GET /mirrors.json` & `GET /assets/*`: Served with standard edge caching.

### Part C: Anima Android App (`app/`)
1. **Pre-bundled Default Repo:**
   - `UserPreferencesStore` seeds the official Worker `manifest.json` URL into `customRepoUrls` once on first launch (tracked via `SEEDED_DEFAULT_REPOS_V1` DataStore key so users can remove it or add their own repos without it being re-added).
2. **`defaultEnabled` Support:**
   - Add `val defaultEnabled: Boolean = true` to `ManifestAddon` (`AddonManifestModels.kt`).
   - Track `seededDefaultDisabledIds` in `UserPreferencesStore` / `OtaMetadataStorage`. On repo sync, any addon with `defaultEnabled == false` that hasn't been seeded before is added to `disabledAddonIds` once—so it starts OFF by default, and if the user manually enables it in Extensions, future syncs respect their choice.
3. **Client Header & Play Integrity Hook:**
   - `AnimaHttpClient` / `OtaManifestStore` / `OtaBundleInstaller` attach `X-Anima-Client: android/<versionName>` on manifest/bundle requests, with a clean `AppAttestationProvider` interface ready for Play Integrity later.
