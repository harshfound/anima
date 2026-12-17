/**
 * Anima CLI — Doctor, Mirror Registry, Addon Inspector & Live Composition Runner
 *
 * Usage:
 *   node runtime/cli.mjs doctor
 *   node runtime/cli.mjs mirrors
 *   node runtime/cli.mjs inspect <addonId>
 *   node runtime/cli.mjs compose <canonicalId> [--ep=1] [--streams] [--verify]
 */

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { scanQuickJsPurity, validateMirrorRegistry } from "./build.mjs";
import { createAnimaHost, loadMirrorRegistry, ROOT_DIR } from "./host.mjs";
import { createOrchestrator } from "./orchestrator.mjs";
import { loadAddonInQuickJS } from "./sandbox.mjs";
import { verifyStreamPlayability, verifySubtitlePlayability } from "./verifier.mjs";

const MANIFEST_PATH = path.join(ROOT_DIR, "manifest.json");

async function runDoctor() {
  const registry = loadMirrorRegistry(true);
  validateMirrorRegistry(registry);
  console.log(`✓ mirrors.json valid (${Object.keys(registry.services).length} services, ttl=${registry.ttlSeconds}s)`);

  if (!fs.existsSync(MANIFEST_PATH)) {
    throw new Error("manifest.json not found — run `npm run build` first");
  }
  const manifest = JSON.parse(fs.readFileSync(MANIFEST_PATH, "utf8"));
  if (manifest.schemaVersion !== 1 || manifest.minHostApi !== 1) {
    throw new Error(`Invalid manifest schemaVersion=${manifest.schemaVersion} minHostApi=${manifest.minHostApi}`);
  }

  for (const addon of manifest.addons) {
    const filePath = path.join(ROOT_DIR, addon.bundlePath);
    if (!fs.existsSync(filePath)) throw new Error(`Missing bundle ${addon.bundlePath}`);

    const buf = fs.readFileSync(filePath);
    const actualSha = crypto.createHash("sha256").update(buf).digest("hex");
    if (actualSha !== addon.sha256) {
      throw new Error(`SHA-256 mismatch for ${addon.id}: manifest=${addon.sha256} actual=${actualSha}`);
    }

    const violations = scanQuickJsPurity(buf.toString("utf8"), addon.bundlePath);
    if (violations.length > 0) throw new Error(violations.join("; "));

    const host = createAnimaHost({ addonScope: addon.id });
    const sb = await loadAddonInQuickJS(filePath, host);
    try {
      if (sb.descriptor.id !== addon.id || sb.descriptor.apiVersion !== 1) {
        throw new Error(`QuickJS boot mismatch for ${addon.id}`);
      }
      console.log(
        `✓ ${addon.id.padEnd(14)} v${addon.version}  ${(buf.length / 1024).toFixed(1).padStart(5)} KB  tier=${addon.healthTier.padEnd(16)}  sha256:${actualSha.slice(0, 12)}`
      );
    } finally {
      sb.dispose();
    }
  }

  console.log(`\nDoctor passed: ${manifest.addons.length} bundles verified (SHA-256 + QuickJS purity + WASM boot).`);
}

function runMirrors() {
  const reg = loadMirrorRegistry(true);
  console.log(`Anima Mirror Registry (schemaVersion=${reg.schemaVersion}, updated=${reg.updatedAt}, ttl=${reg.ttlSeconds}s)\n`);
  for (const [id, entry] of Object.entries(reg.services)) {
    const fallbacks = entry.fallbacks.length > 0 ? ` → [${entry.fallbacks.join(", ")}]` : "";
    console.log(`  ${id.padEnd(16)} ${entry.primary}${fallbacks}`);
  }
}

async function runInspect(addonId) {
  const manifest = JSON.parse(fs.readFileSync(MANIFEST_PATH, "utf8"));
  const meta = manifest.addons.find((a) => a.id === addonId);
  if (!meta) throw new Error(`Addon "${addonId}" not found in manifest.json`);

  const host = createAnimaHost({ addonScope: addonId });
  const sb = await loadAddonInQuickJS(path.join(ROOT_DIR, meta.bundlePath), host);
  try {
    console.log(JSON.stringify({ manifest: meta, runtime: sb.descriptor }, null, 2));
  } finally {
    sb.dispose();
  }
}

async function runCompose(canonicalId, flags) {
  const orch = createOrchestrator();
  try {
    console.log(`Composing ${canonicalId}...`);
    const detail = await orch.composeAnimeDetail(canonicalId, { includeFillerTags: true });
    console.log(
      `  Title:    ${detail.identity.title} (${detail.meta?.format || "?"}, ${detail.meta?.year || "?"})`
    );
    console.log(
      `  IDs:      al=${detail.ids.anilist} mal=${detail.ids.mal} kitsu=${detail.ids.kitsu} tvdb=${detail.ids.tvdb} imdb=${detail.ids.imdb}`
    );
    console.log(
      `  Episodes: ${detail.episodes?.totalRegular ?? 0} regular, ${detail.episodes?.totalSpecials ?? 0} specials (${detail.elapsedMs}ms)`
    );

    if (flags.streams) {
      const epNum = Number.parseInt(flags.ep || "1", 10) || 1;
      console.log(`\nResolving playback for episode ${epNum}...`);
      const playback = await orch.resolvePlayback(detail.identity, epNum, {
        episodes: detail.episodes,
        sink: {
          emit(ev) {
            if (ev.type === "source") {
              console.log(
                `  [stream] ${ev.source.addonId}/${ev.source.server} ${ev.source.quality} ${ev.source.presentation} [${(ev.source.audioLangs || []).join(",")}] health=${ev.source.healthScore}`
              );
            }
          },
        },
      });
      const nativeSubs = playback.subtitles.filter((s) => !s.isExternal).length;
      const extSubs = playback.subtitles.filter((s) => s.isExternal).length;
      console.log(
        `\nMerged: ${playback.sources.length} sources, ${playback.subtitles.length} subtitles (${nativeSubs} native, ${extSubs} external), ${playback.skipMarkers.length} skip markers (ttfs=${playback.ttfsMs ?? "n/a"}ms, total=${playback.elapsedMs}ms)`
      );
      console.log(`Timings: ${JSON.stringify(playback.perAddonTimings)}`);

      if (flags.verify && playback.sources[0]) {
        const vStream = await verifyStreamPlayability(playback.sources[0]);
        console.log(`Stream verify: ${JSON.stringify(vStream)}`);
      }
      if (flags.verify && playback.subtitles[0]) {
        const vSub = await verifySubtitlePlayability(playback.subtitles[0]);
        console.log(`Subtitle verify: ${JSON.stringify(vSub)}`);
      }
    }
  } finally {
    orch.dispose();
  }
}

const [, , cmd, arg1, ...rest] = process.argv;
const flags = {};
for (const token of rest) {
  if (token.startsWith("--")) {
    const eq = token.indexOf("=");
    if (eq > 2) flags[token.slice(2, eq)] = token.slice(eq + 1);
    else flags[token.slice(2)] = true;
  }
}

(async () => {
  if (cmd === "doctor") await runDoctor();
  else if (cmd === "mirrors") runMirrors();
  else if (cmd === "inspect" && arg1) await runInspect(arg1);
  else if (cmd === "compose" && arg1) await runCompose(arg1, flags);
  else {
    console.log("Usage: node runtime/cli.mjs <doctor|mirrors|inspect <id>|compose <canonicalId> [--ep=1] [--streams] [--verify]>");
    process.exit(cmd ? 1 : 0);
  }
})().catch((err) => {
  console.error(`Error: ${err instanceof Error ? err.message : String(err)}`);
  process.exit(1);
});
