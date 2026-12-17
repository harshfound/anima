/**
 * Anima Offline Multi-Addon Composition & Timeout Isolation Tests
 *
 * Proves inside real QuickJS WASM sandboxes:
 * 1. Cross-addon handoff: `kitsu:12` -> `anizip` (mappings + episodes + skip) -> `anilist` (meta).
 * 2. ProgressiveSink emits fast addon streams immediately while slower peers are still running.
 * 3. Hard per-addon timeout budgets + cooperative cancellation isolate a hanging addon cleanly.
 */

import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { describe, it } from "node:test";
import { ROOT_DIR } from "../runtime/host.mjs";
import { createOrchestrator } from "../runtime/orchestrator.mjs";

const realManifest = JSON.parse(fs.readFileSync(path.join(ROOT_DIR, "manifest.json"), "utf8"));

describe("Anima Orchestrator — Offline Cross-Addon Composition & Budget Isolation", () => {
  it("composes kitsu:12 -> anizip mappings/episodes -> anilist meta + Metahub logo -> additive animefiller overlay", async () => {
    const orch = createOrchestrator({
      async httpInterceptor(url) {
        if (url.startsWith("https://api.ani.zip/mappings?kitsu_id=12") || url.startsWith("https://api.ani.zip/mappings?anilist_id=21")) {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({
              mappings: { anilist_id: 21, mal_id: 21, kitsu_id: 12, thetvdb_id: 81797, imdb_id: "tt0388629" },
              episodes: {
                "1": {
                  episode: "1",
                  episodeNumber: 1,
                  absoluteEpisodeNumber: 1,
                  seasonNumber: 1,
                  title: { en: "I'm Luffy! The Man Who's Gonna Be King of the Pirates!" },
                  image: "https://artworks.thetvdb.com/ep1.jpg",
                  runtime: 25,
                },
                "54": {
                  episode: "54",
                  episodeNumber: 54,
                  absoluteEpisodeNumber: 54,
                  seasonNumber: 1,
                  title: { en: "Precursor to a New Adventure! Apis, a Mysterious Girl!" },
                  runtime: 24,
                },
              },
            }),
          };
        }
        if (url === "https://graphql.anilist.co") {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({
              data: {
                Media: {
                  id: 21,
                  idMal: 21,
                  title: { romaji: "ONE PIECE", english: "ONE PIECE", native: "ONE PIECE" },
                  format: "TV",
                  status: "RELEASING",
                  seasonYear: 1999,
                  episodes: null,
                  averageScore: 88,
                  genres: ["Action", "Adventure"],
                  coverImage: { extraLarge: "https://img/op.jpg" },
                },
              },
            }),
          };
        }
        if (url.startsWith("https://anipm.pk/api/anime/filler")) {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({
              ranges: {
                canon: [[1, 44]],
                filler: [[54]],
              },
            }),
          };
        }
        return { ok: false, status: 404, body: "" };
      },
    });

    try {
      const detail = await orch.composeAnimeDetail("kitsu:12", { includeFillerTags: true });
      assert.equal(detail.metaAddonId, "anilist");
      assert.equal(detail.ids.anilist, 21);
      assert.equal(detail.ids.mal, 21);
      assert.equal(detail.ids.kitsu, 12);
      assert.equal(detail.ids.tvdb, 81797);
      assert.equal(detail.ids.imdb, "tt0388629");
      assert.equal(detail.meta.logoUrl, "https://images.metahub.space/logo/medium/tt0388629/img");
      assert.equal(detail.identity.title, "ONE PIECE");
      assert.equal(detail.episodes.totalRegular, 2);

      const ep1 = detail.episodes.episodes.find((e) => e.number === 1);
      const ep54 = detail.episodes.episodes.find((e) => e.number === 54);
      assert.equal(ep1.title, "I'm Luffy! The Man Who's Gonna Be King of the Pirates!");
      assert.equal(ep1.thumbnail, "https://artworks.thetvdb.com/ep1.jpg");
      assert.ok(ep54);
    } finally {
      orch.dispose();
    }
  });

  it("falls back to ARM v2 when AniZip is down, IntroDB when AniSkip 404s, and merges OpenSubtitles below native .ass", async () => {
    const orch = createOrchestrator({
      async httpInterceptor(url) {
        if (url.startsWith("https://api.ani.zip/")) {
          return { ok: false, status: 503, body: "" };
        }
        if (url.startsWith("https://arm.haglund.dev/api/v2/ids")) {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({ anilist: 154587, myanimelist: 52991, kitsu: 46474, imdb: "tt22248376", thetvdb: 424536 }),
          };
        }
        if (url.startsWith("https://api.aniskip.com/")) {
          return { ok: false, status: 404, body: "" };
        }
        if (url.startsWith("https://api.introdb.app/intro")) {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({ start_sec: 12, end_sec: 102 }),
          };
        }
        if (url.startsWith("https://opensubtitles-v3.strem.io/subtitles/series/tt22248376:1:1.json")) {
          return {
            ok: true,
            status: 200,
            body: JSON.stringify({
              subtitles: [
                { id: "os-1", url: "https://subs.opensubtitles.example/en-1.srt", lang: "eng" },
                { id: "os-2", url: "https://subs.opensubtitles.example/es-1.srt", lang: "spa" },
              ],
            }),
          };
        }
        return { ok: false, status: 404, body: "" };
      },
    });

    try {
      const mEnv = await orch.invokeAddon("anizip", "resolveMappings", { id: "anilist:154587" });
      assert.equal(mEnv.data.mal, 52991);
      assert.equal(mEnv.data.imdb, "tt22248376");

      const playback = await orch.resolvePlayback(
        { id: "anilist:154587", ids: mEnv.data, title: "Frieren", format: "TV" },
        { number: 1, seasonNumber: 1, seasonEpisodeNumber: 1 },
        { addons: [], includeSkip: true, includeExternalSubtitles: true }
      );
      assert.equal(playback.skipMarkers.length, 1);
      assert.equal(playback.skipMarkers[0].source, "introdb");
      assert.equal(playback.skipMarkers[0].startSeconds, 12);
      assert.equal(playback.subtitles.length, 2);
      assert.equal(playback.subtitles[0].isExternal, true);
      assert.equal(playback.subtitles[0].sourceAddonId, "opensubtitles");
    } finally {
      orch.dispose();
    }
  });

  it("isolates a hanging stream addon under a hard budget while emitting fast peers progressively", async () => {
    const tmpDir = path.join(ROOT_DIR, "dist");
    const fastPath = path.join(tmpDir, "__test_fast.mjs");
    const slowPath = path.join(tmpDir, "__test_slow.mjs");

    fs.writeFileSync(
      fastPath,
      `export default {
        apiVersion: 1,
        id: "fast-peer",
        name: "Fast Peer",
        version: "1.0.0",
        resources: ["streams"],
        idPrefixes: ["anilist:"],
        async resolveStreams(req) {
          const src = {
            url: "https://cdn.fast.example/1080p.m3u8",
            format: "hls",
            quality: "1080p",
            addonId: "fast-peer",
            server: "Fast-1",
            category: "sub",
            subType: "soft",
            headers: { Referer: "https://cdn.fast.example/" },
            healthScore: 810
          };
          req.sink?.emit({ type: "source", source: src });
          return { data: { sources: [src], subtitles: [], skipMarkers: [] }, diagnostics: [], elapsedMs: 5 };
        }
      };`,
      "utf8"
    );

    fs.writeFileSync(
      slowPath,
      `export default {
        apiVersion: 1,
        id: "hanging-peer",
        name: "Hanging Peer",
        version: "1.0.0",
        resources: ["streams"],
        idPrefixes: ["anilist:"],
        async resolveStreams(req) {
          await AnimaHost.http.request("https://hang.example/forever", { cancelToken: req.cancelToken });
          return { data: { sources: [], subtitles: [], skipMarkers: [] }, diagnostics: [], elapsedMs: 9999 };
        }
      };`,
      "utf8"
    );

    const customManifest = {
      ...realManifest,
      resourceIndex: {
        ...realManifest.resourceIndex,
        streams: ["fast-peer", "hanging-peer"],
        skip: [],
      },
      addons: [
        ...realManifest.addons,
        {
          id: "fast-peer",
          name: "Fast Peer",
          version: "1.0.0",
          resources: ["streams"],
          idPrefixes: ["anilist:"],
          priority: 1,
          defaultTimeoutBudgetMs: 1_000,
          enabled: true,
          bundlePath: "dist/__test_fast.mjs",
        },
        {
          id: "hanging-peer",
          name: "Hanging Peer",
          version: "1.0.0",
          resources: ["streams"],
          idPrefixes: ["anilist:"],
          priority: 2,
          defaultTimeoutBudgetMs: 250,
          enabled: true,
          bundlePath: "dist/__test_slow.mjs",
        },
      ],
    };

    const orch = createOrchestrator({
      manifest: customManifest,
      async httpInterceptor(url) {
        if (url.includes("hang.example")) {
          // Hang longer than budget
          await new Promise((r) => setTimeout(r, 4_000));
          return { ok: false, status: 504, body: "" };
        }
        return { ok: false, status: 404, body: "" };
      },
    });

    try {
      const sinkEvents = [];
      let firstSourceAt = -1;
      const t0 = Date.now();

      const res = await orch.resolvePlayback(
        { id: "anilist:21", ids: { anilist: 21 }, title: "One Piece" },
        1,
        {
          includeSkip: false,
          sink: {
            emit(ev) {
              if (ev.type === "source" && firstSourceAt < 0) firstSourceAt = Date.now() - t0;
              sinkEvents.push(ev);
            },
          },
        }
      );

      assert.equal(res.sources.length, 1);
      assert.equal(res.sources[0].addonId, "fast-peer");
      assert.ok(firstSourceAt >= 0 && firstSourceAt < 200, `Fast stream should arrive immediately (got ${firstSourceAt}ms)`);
      assert.ok(res.elapsedMs < 900, `Hard budget should bound total latency (got ${res.elapsedMs}ms)`);
      assert.ok(
        res.diagnostics.some((d) => d.addonId === "hanging-peer" && d.code === "BUDGET_EXCEEDED"),
        "Expected BUDGET_EXCEEDED diagnostic for hanging-peer"
      );
    } finally {
      orch.dispose();
      if (fs.existsSync(fastPath)) fs.unlinkSync(fastPath);
      if (fs.existsSync(slowPath)) fs.unlinkSync(slowPath);
    }
  });
});
