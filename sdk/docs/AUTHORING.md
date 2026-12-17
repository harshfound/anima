# Addon Authoring Guide

Adding a new addon to Anima requires two files in `src/addons/<id>/`: `addon.json` and `index.ts`.

---

## 1. Register Mirrors (If Applicable)

Add the upstream service to root `mirrors.json`:

```json
"myservice": {
  "primary": "https://example.org",
  "fallbacks": ["https://mirror.example.org"],
  "notes": "Short service note"
}
```

Resolve origins inside your addon with `resolveMirrors("myservice", BAKED_FALLBACKS, settings.customOrigin)` so dead domains can be hot-swapped via OTA `mirrors.json` without rebuilding.

---

## 2. Create `src/addons/<id>/addon.json`

```json
{
  "id": "myaddon",
  "name": "My Addon",
  "description": "Concise one-line capability summary",
  "version": "1.1.0",
  "author": "YourName",
  "logoPath": "assets/logos/myaddon.png",
  "logo": "https://raw.githubusercontent.com/rawsilex/anima-sdk/main/assets/logos/myaddon.png",
  "resources": ["streams", "subtitles"],
  "idPrefixes": ["anilist:", "mal:", "kitsu:"],
  "mirrorServices": ["myservice"],
  "transport": "https",
  "priority": 25,
  "defaultTimeoutBudgetMs": 12000,
  "enabled": true,
  "healthTier": "verified",
  "languages": ["en"],
  "categories": ["sub", "dub"]
}
```

---

## 3. Implement `src/addons/<id>/index.ts`

```ts
import { defineAddon, type StreamRequest } from "../../../sdk";
import { createStreamCollector } from "../../lib/envelope";
import { buildBrowserHeaders, computeBudgetedTimeout, httpText, resolveMirrors } from "../../lib/host";
import { createStreamSource } from "../../lib/media";

const BAKED = ["https://example.org"] as const;

export default defineAddon({
  apiVersion: 1,
  id: "myaddon",
  name: "My Addon",
  version: "1.1.0",
  resources: ["streams"],
  idPrefixes: ["anilist:", "mal:", "kitsu:"],

  async resolveStreams(req: StreamRequest) {
    const startedAt = Date.now();
    const collector = createStreamCollector("myaddon", req.sink);
    const [origin] = resolveMirrors("myservice", BAKED);

    const res = await httpText(`${origin}/api/play?id=${req.anime.ids?.anilist}&ep=${req.episode.number}`, {
      headers: buildBrowserHeaders(origin!),
      timeoutMs: computeBudgetedTimeout(6_000, req.budgetMs, startedAt),
      cancelToken: req.cancelToken,
    });

    if (res.ok) {
      const json = JSON.parse(res.body) as { hlsUrl: string };
      collector.emitSource(
        createStreamSource({
          url: json.hlsUrl,
          quality: "1080p",
          addonId: "myaddon",
          server: "Primary",
          category: "sub",
          subType: "soft",
          presentation: "softsub",
          audioLangs: ["ja"],
          headers: { Referer: `${origin}/` },
        })
      );
    }

    return collector.finalize();
  },
});
```

---

## 4. Build & Verify

```bash
npm run verify
```

The build pipeline automatically compiles `dist/<id>.mjs`, enforces QuickJS purity (zero Node/browser globals), boots the bundle in real QuickJS WASM, verifies method conformance, updates `manifest.json` with SHA-256 digests, and runs the test suite.
