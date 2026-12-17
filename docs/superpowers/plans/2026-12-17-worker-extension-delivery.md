# Cloudflare Worker Extension Delivery Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and deploy a Cloudflare Worker that serves obfuscated Anima stream extensions with short-lived HMAC-signed URLs, update `app/sdk` and `extensions/` for obfuscation + `defaultEnabled` (top 5 ON, 5 OFF), and pre-bundle the Worker repo URL into `app/` with Play Integrity cleanly stubbed for later.

**Architecture:** `app/sdk/runtime/build.mjs` compiles & obfuscates `extensions/` into `dist/*.mjs` and `manifest.json` (with `defaultEnabled` flags). A Cloudflare Worker in `extensions/worker/` serves `manifest.json` with 5-minute HMAC-signed `/bundle/:id.mjs` URLs and an extensible `verifyAppAttestation()` hook. Anima (`app/`) seeds the Worker URL on first launch, honors `defaultEnabled = false` once via DataStore, and attaches `X-Anima-Client` headers.

**Tech Stack:** Node.js >=20, esbuild, javascript-obfuscator, Cloudflare Workers (Wrangler), Kotlin 2.4.21, DataStore, OkHttp 5, JUnit.

**Spec:** `docs/superpowers/specs/2026-12-17-worker-extension-delivery-design.md`

## Global Constraints
- Preserve `globalThis.AnimaHost` (`AnimaHostBridge`), SHA-256 OTA verification, and `SsrfGuard`.
- Never enforce Play Integrity yet (`PLAY_INTEGRITY_ENABLED` defaults to `"false"`).
- Obfuscated `.mjs` bundles MUST pass `scanQuickJsPurity` and boot cleanly inside QuickJS WASM.
- Follow Conventional Commits 1.0.0 and verify `./gradlew testDebugUnitTest lintDebug` after Android edits.

---

### Task 1: Upgrade `app/sdk` Build Pipeline (`defaultEnabled`, `ANIMA_PUBLIC_BASE_URL`, JS Obfuscation)
**Files:**
- Modify: `app/sdk/package.json`
- Modify: `app/sdk/runtime/build.mjs`
- Test: `app/sdk/tests/unit.test.mjs`
- [ ] Add `javascript-obfuscator` to `app/sdk/package.json` devDependencies (install in `app/sdk`).
- [ ] Update `build.mjs` to support `ANIMA_PUBLIC_BASE_URL`, `ANIMA_OBFUSCATE=1` (QuickJS-safe obfuscation before `scanQuickJsPurity` + WASM boot), and `defaultEnabled` validation/passthrough.
- [ ] Run `npm run verify` in `app/sdk/` to confirm zero regressions.

### Task 2: Configure `extensions/` Top-5 ON / Bottom-5 OFF & Build Obfuscated Bundles
**Files:**
- Modify: `extensions/package.json` (point runtime to `../app/sdk/runtime/...` or support `ANIMA_SDK_DIR`)
- Modify: `extensions/src/addons/*/addon.json` (set `defaultEnabled: true` for `reanime`, `anilight`, `anikoto`, `animex`, `anizone`; `defaultEnabled: false` for `miruro`, `xanime`, `anipm`, `kickassanime`, `gotaku`)
- [ ] Update `addon.json` files and `extensions/package.json` scripts.
- [ ] Run `ANIMA_OBFUSCATE=1 npm run build` in `extensions/` and verify all 10 bundles pass QuickJS WASM boot & SHA-256 manifest generation.

### Task 3: Create & Deploy Cloudflare Worker (`extensions/worker/`)
**Files:**
- Create: `extensions/worker/wrangler.toml`
- Create: `extensions/worker/src/index.ts`
- Create: `extensions/worker/scripts/prepare-assets.mjs` (copies `manifest.json`, `mirrors.json`, `dist/*.mjs`, `assets/logos/*` into Worker static/KV payload)
- [ ] Implement Worker routes (`/manifest.json` with HMAC-signed 5-min bundle URLs, `/bundle/:id.mjs` signature + expiry + anti-bot check, `/mirrors.json`, `/assets/*`, and `verifyAppAttestation()` placeholder).
- [ ] Set `BUNDLE_SIGNING_SECRET` via `wrangler secret put` and deploy Worker to Cloudflare (`rawsilex` account).
- [ ] Verify deployed `/manifest.json` returns signed `/bundle/*.mjs?exp=...&sig=...` and `/bundle/reanime.mjs?...` returns `200`, while unsigned `/bundle/reanime.mjs` returns `403`.

### Task 4: Pre-bundle Worker Repo & `defaultEnabled` Support in Anima (`app/`)
**Files:**
- Modify: `app/app/src/main/java/com/anima/app/core/model/AddonManifestModels.kt`
- Modify: `app/app/src/main/java/com/anima/app/core/datastore/UserPreferencesStore.kt`
- Modify: `app/app/src/main/java/com/anima/app/core/engine/AddonRepository.kt`
- Modify: `app/app/src/main/java/com/anima/app/core/engine/OtaManifestStore.kt`
- Modify: `app/app/src/main/java/com/anima/app/core/engine/OtaBundleInstaller.kt`
- Test: `app/app/src/test/java/com/anima/app/core/engine/OtaUpdateManagerTest.kt` (or relevant engine test)
- [ ] Add `defaultEnabled: Boolean = true` to `ManifestAddon`.
- [ ] Seed the deployed Cloudflare Worker `manifest.json` URL in `UserPreferencesStore` once on first launch (`SEEDED_DEFAULT_REPOS_V1`).
- [ ] Seed `defaultEnabled == false` addons into `disabledAddonIds` once on sync (`SEEDED_DEFAULT_DISABLED_ADDONS`), respecting user overrides thereafter.
- [ ] Attach `X-Anima-Client` header on manifest/bundle HTTP requests.
- [ ] Run `./gradlew testDebugUnitTest lintDebug` and verify all tests pass.

### Task 5: GitHub Sync & Final Verification
- [ ] Push `extensions/` (private repo `rawsilex/anima-addon` if configured, or confirm GitHub status) and commit `app/` changes cleanly with Conventional Commits.
