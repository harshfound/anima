# AGENTS.md

Engineering invariants for coding agents operating in **Anima**.

## 1. Repository Ownership
- `sdk/`: Public TypeScript contracts (`types.ts`, `bridge.ts`, `addon.ts`). Never create version-numbered directories (`v2/`, `v3/`).
- `src/lib/`, `src/extractors/`, `src/addons/`: QuickJS-pure TypeScript source.
- `runtime/`: Node.js reference `AnimaHost`, `quickjs-emscripten` WASM sandbox, esbuild bundler, orchestrator, Media3 verifier, and CLI.
- `mirrors.json`: OTA endpoint & failover registry. Update here when upstream domains rotate rather than hardcoding new domains in addon bundles.
- `dist/*.mjs` and `manifest.json`: Generated artifacts committed for OTA clients. **Never edit them by hand** — regenerate with `npm run build`.

## 2. Hard QuickJS Sandbox Rules (`src/**`, `sdk/**`)
- Never import Node.js built-ins (`node:*`, `fs`, `path`, `http`, `http2`, `crypto`, `zlib`, `buffer`) or reference `fetch`, `URL`, `URLSearchParams`, `Buffer`, `process`, `TextEncoder`, `TextDecoder`, `atob`, `btoa`, `WebAssembly`, `window`, or `document`.
- All HTTP/2, crypto, gzip/XOR decompression, HTML CSS selection, SWR caching, OTA mirror lookup, cooperative cancellation, and optional WebView challenge solving MUST flow through `globalThis.AnimaHost` (`apiVersion: 1`) via `src/lib/host.ts`.
- Never fabricate implicit HTTP headers in players or tests: every `StreamSource.headers` and `SubtitleTrack.headers` map must be self-sufficient for Media3 and `ass-media`.

## 3. Sacred Preservation Rule: `src/addons/miruro/`
`miruro` works reliably on residential IPs and Android WebView. **Never weaken or strip**:
- `.cx` / `.bz` / `.to` mirror failover (hydrated via `resolveMirrors("miruro", MIRURO_ORIGINS, preferredOrigin)`).
- Chrome/134 `Sec-CH-UA*` / `Sec-Fetch-*` header discipline over HTTP/2.
- Base64-body Cloudflare challenge detection and stale `cf_clearance` `forceRefresh` retry via `AnimaHost.webview`.
- Plain JSON + `XOR("miruro/catalog") + GZIP` wire decoding and `/api/v1/anime?q=...&limit=15` query constraint.
- Strict Krussdomi `Origin`-only / no-`Referer` header scoping in `normalizeMiruroServerHeaders`.
- Never fake passing live tests for Cloudflare-blocked datacenter IPs; verify `miruro` thoroughly offline in QuickJS WASM and report candid network diagnostics in live runs.

## 4. Verification Checklist
Before completing any change, run:
```bash
npm run verify
```
Confirm all four gates pass with zero errors:
1. `npm run typecheck` (`tsc --noEmit`)
2. `npm run build` (esbuild ESM bundle + static purity scan + real QuickJS WASM boot + `manifest.json` SHA-256 + `mirrors.json` & `CHANGELOG.md` validation)
3. `npm test` (`tests/unit.test.mjs`, `tests/sandbox.test.mjs`, `tests/compose.test.mjs`)
4. `npm run doctor` (SHA-256 + QuickJS WASM verification of every committed bundle)
