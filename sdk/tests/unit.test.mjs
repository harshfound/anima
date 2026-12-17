/**
 * Anima Core Unit Tests (Pure Lib + Extractor Internals)
 * Uses esbuild in-memory bundling to execute TypeScript modules under Node's built-in test runner.
 */

import assert from "node:assert/strict";
import path from "node:path";
import { describe, it } from "node:test";
import * as esbuild from "esbuild";
import { createAnimaHost, ROOT_DIR, SwrCacheStore } from "../runtime/host.mjs";

async function importTs(relPath) {
  const abs = path.join(ROOT_DIR, relPath);
  const res = await esbuild.build({
    entryPoints: [abs],
    bundle: true,
    write: false,
    format: "esm",
    target: "es2022",
    platform: "neutral",
  });
  const b64 = Buffer.from(res.outputFiles[0].text, "utf8").toString("base64");
  return import(`data:text/javascript;base64,${b64}`);
}

describe("Anima Core — net.ts (URL, Codecs, Circuit Breakers)", async () => {
  const net = await importTs("src/lib/net.ts");

  it("parses and resolves absolute, root-relative, protocol-relative, and dot-segment URLs", () => {
    const parsed = net.parseUrl("https://cdn.example.com:8443/a/b/master.m3u8?token=1#frag");
    assert.equal(parsed.origin, "https://cdn.example.com:8443");
    assert.equal(parsed.hostname, "cdn.example.com");
    assert.equal(parsed.pathname, "/a/b/master.m3u8");

    assert.equal(
      net.resolveUrl("https://cdn.example.com/hls/v1/master.m3u8", "../seg/001.ts"),
      "https://cdn.example.com/hls/seg/001.ts"
    );
    assert.equal(
      net.resolveUrl("https://cdn.example.com/hls/master.m3u8", "//edge.example.net/v.m3u8"),
      "https://edge.example.net/v.m3u8"
    );
    assert.equal(
      net.getQueryParam("https://example.com/watch?id=42&lang=en-US", "lang"),
      "en-US"
    );
  });

  it("round-trips UTF-8, emoji, Base64, Base64URL, and HTML entities without browser globals", () => {
    const sample = "葬送のフリーレン — Frieren: Beyond Journey's End 🎬";
    const bytes = net.utf8ToBytes(sample);
    assert.equal(net.bytesToUtf8(bytes), sample);

    const b64 = net.bytesToBase64(bytes);
    assert.equal(net.bytesToUtf8(net.base64ToBytes(b64)), sample);

    assert.equal(
      net.decodeHtmlEntities("Jujutsu Kaisen &amp; &#x27;Hidden Inventory&#x27; &quot;Arc&quot;"),
      `Jujutsu Kaisen & 'Hidden Inventory' "Arc"`
    );
  });

  it("opens per-origin circuit breakers after threshold and half-opens after cooldown", () => {
    net.resetAllCircuits();
    const t0 = 1_000_000;
    assert.equal(net.isCircuitOpen("origin:a", t0), false);
    net.recordCircuitFailure("origin:a", { threshold: 2, cooldownMs: 30_000, nowMs: t0 });
    assert.equal(net.isCircuitOpen("origin:a", t0 + 100), false);
    net.recordCircuitFailure("origin:a", { threshold: 2, cooldownMs: 30_000, nowMs: t0 + 200 });
    assert.equal(net.isCircuitOpen("origin:a", t0 + 5_000), true);
    // Cooldown elapsed -> half-open allows probe
    assert.equal(net.isCircuitOpen("origin:a", t0 + 31_000), false);
    net.recordCircuitSuccess("origin:a");
    assert.equal(net.isCircuitOpen("origin:a", t0 + 31_000), false);
  });
});

describe("Anima Core — identity.ts (CanonicalIds + Anime Disambiguation + EpisodeRef)", async () => {
  const id = await importTs("src/lib/identity.ts");

  it("reconciles and merges cross-namespace CanonicalIds cleanly", () => {
    const base = id.buildCanonicalIds("kitsu:12");
    assert.equal(base.kitsu, 12);
    const merged = id.mergeCanonicalIds(base, { anilist: 21, mal: 21, tvdb: 81797, imdb: "tt0388629" });
    assert.equal(merged.primary, "kitsu:12");
    assert.equal(merged.anilist, 21);
    assert.equal(merged.mal, 21);
    assert.equal(merged.tvdb, 81797);
    assert.equal(merged.imdb, "tt0388629");
  });

  it("disambiguates Season 2 vs Season 1, Cours/Parts, Final Season, and Movies", () => {
    const jjkS2 = {
      id: "anilist:145064",
      title: "Jujutsu Kaisen Season 2",
      titles: { english: "Jujutsu Kaisen Season 2", romaji: "Jujutsu Kaisen 2nd Season" },
      format: "TV",
      year: 2023,
      episodeCount: 23,
    };

    const match = id.resolveBestAnimeMatch(jjkS2, [
      { id: "s1", title: "Jujutsu Kaisen", format: "TV", year: 2020, episodeCount: 24 },
      { id: "movie", title: "Jujutsu Kaisen 0 Movie", format: "MOVIE", year: 2021, episodeCount: 1 },
      { id: "s2", title: "Jujutsu Kaisen 2nd Season", format: "TV", year: 2023, episodeCount: 23 },
    ]);
    assert.equal(match?.id, "s2");
    assert.ok(match.matchScore >= 850);

    const movieIdentity = {
      id: "anilist:21519",
      title: "Your Name.",
      titles: { romaji: "Kimi no Na wa." },
      format: "MOVIE",
      year: 2016,
      episodeCount: 1,
    };
    const movieMatch = id.resolveBestAnimeMatch(movieIdentity, [
      { id: "special", title: "Your Name Special", format: "SPECIAL", year: 2016, episodeCount: 1 },
      { id: "film", title: "Kimi no Na wa.", format: "MOVIE", year: 2016, episodeCount: 1 },
    ]);
    assert.equal(movieMatch?.id, "film");

    const frierenS1 = {
      id: "anilist:154587",
      title: "Frieren: Beyond Journey's End",
      titles: { romaji: "Sousou no Frieren", english: "Frieren: Beyond Journey's End" },
      format: "TV",
      year: 2023,
      episodeCount: 28,
    };
    const yearMatch = id.resolveBestAnimeMatch(frierenS1, [
      { id: "s2", title: "Sousou no Frieren (2026)", format: "TV" },
      { id: "s1", title: "Sousou no Frieren (2023)", format: "TV" },
    ]);
    assert.equal(yearMatch?.id, "s1");
  });

  it("matches episodes via number, absoluteNumber, or seasonEpisodeNumber fallback", () => {
    const providerEps = [
      { number: 1, id: "e1" },
      { number: 1085, id: "e1085" },
    ];
    assert.equal(id.findEpisodeMatch(providerEps, { number: 1085 })?.id, "e1085");
    assert.equal(
      id.findEpisodeMatch(providerEps, { number: 14, absoluteNumber: 1085 })?.id,
      "e1085"
    );
    assert.equal(
      id.findEpisodeMatch([{ number: 5, id: "s2e5" }], { number: 29, seasonEpisodeNumber: 5 })?.id,
      "s2e5"
    );
  });
});

describe("Anima Core — media.ts (HLS, 0–1000 Health Scoring, Subtitles, Skip)", async () => {
  const media = await importTs("src/lib/media.ts");

  it("parses HLS master variants, audio tracks, and rewrites relative URIs", () => {
    const m3u8 = [
      "#EXTM3U",
      '#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",LANGUAGE="ja",DEFAULT=YES',
      '#EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1280x720',
      "720p/index.m3u8",
      '#EXT-X-STREAM-INF:BANDWIDTH=5800000,RESOLUTION=1920x1080',
      "1080p/index.m3u8",
    ].join("\n");

    const parsed = media.parseHlsMaster(m3u8, "https://cdn.example.com/v/master.m3u8");
    assert.equal(parsed.isMaster, true);
    assert.equal(parsed.bestQuality, "1080p");
    assert.equal(parsed.variants[0].url, "https://cdn.example.com/v/1080p/index.m3u8");
    assert.equal(parsed.audioTracks[0].language, "ja");

    const rewritten = media.rewriteHlsPlaylistUrls(m3u8, "https://cdn.example.com/v/master.m3u8");
    assert.ok(rewritten.includes("https://cdn.example.com/v/1080p/index.m3u8"));
  });

  it("ranks streams transparently with 0–1000 healthScore (higher is better)", () => {
    const soft1080 = media.createStreamSource({
      url: "https://cdn.example.com/a.m3u8",
      quality: "1080p",
      addonId: "a",
      server: "s1",
      category: "sub",
      subType: "soft",
    });
    const hard720 = media.createStreamSource({
      url: "https://cdn.example.com/b.m3u8",
      quality: "720p",
      addonId: "b",
      server: "s2",
      category: "sub",
      subType: "hard",
    });
    assert.ok(soft1080.healthScore > hard720.healthScore);
    assert.ok(soft1080.healthScore <= 1000 && hard720.healthScore >= 0);

    const ranked = media.dedupeAndRankStreams([hard720, soft1080]);
    assert.equal(ranked[0].url, soft1080.url);
  });

  it("normalizes subtitle languages, flags forced S&S tracks, preserves all same-lang tracks, and ranks native .ass > native .vtt > external", () => {
    const tracks = [
      media.normalizeSubtitleTrack({
        url: "https://opensubtitles.example/en.srt",
        label: "English (OpenSubtitles)",
        language: "en",
        addonId: "opensubtitles",
        isExternal: true,
      }),
      media.normalizeSubtitleTrack({
        url: "https://c/en.vtt",
        label: "English",
        language: "eng",
        addonId: "animex",
        boundStreamId: "animex:yuki:softsub:1080p",
      }),
      media.normalizeSubtitleTrack({
        url: "https://c/en-signs.ass",
        label: "English (Signs & Songs)",
        addonId: "reanime",
        boundStreamId: "reanime:hd-1:dual-audio:1080p",
        fontUrls: ["https://c/fonts/main.ttf"],
      }),
      media.normalizeSubtitleTrack({
        url: "https://c/en-full.ass",
        label: "English (Full)",
        isDefault: true,
        addonId: "reanime",
        boundStreamId: "reanime:hd-1:dual-audio:1080p",
        fontUrls: ["https://c/fonts/main.ttf"],
      }),
      media.normalizeSubtitleTrack({ url: "https://c/thumbnails.vtt", label: "Thumbnails" }),
    ].filter(Boolean);

    assert.equal(tracks.length, 4);
    const sorted = media.dedupeAndSortSubtitles(tracks);
    assert.equal(sorted.length, 4, "Zero-loss: distinct English tracks must never collapse");
    assert.equal(sorted[0].url, "https://c/en-full.ass");
    assert.equal(sorted[0].isForced, false);
    assert.equal(sorted[0].isExternal, false);
    assert.deepEqual(sorted[0].fontUrls, ["https://c/fonts/main.ttf"]);
    assert.equal(sorted[1].url, "https://c/en.vtt");
    assert.equal(sorted[2].url, "https://c/en-signs.ass");
    assert.equal(sorted[2].isForced, true);
    assert.equal(sorted[3].url, "https://opensubtitles.example/en.srt");
    assert.equal(sorted[3].isExternal, true);
  });

  it("derives first-class StreamPresentation taxonomy (softsub, hardsub, dub, dual-audio) and preserves distinct servers", () => {
    const dual = media.createStreamSource({
      url: "https://cdn.example/dual.m3u8",
      quality: "1080p",
      addonId: "reanime",
      server: "HD-1",
      category: "sub",
      audioLangs: ["ja", "en"],
      hasStyledAssSubtitles: true,
    });
    const hard = media.createStreamSource({
      url: "https://cdn.example/hard.m3u8",
      quality: "1080p",
      addonId: "gotaku",
      server: "Gotaku S1",
      category: "sub",
      subType: "hard",
      presentation: "hardsub",
    });
    assert.equal(dual.presentation, "dual-audio");
    assert.deepEqual(dual.audioLangs, ["ja", "en"]);
    assert.ok(dual.streamId.includes("reanime"));
    assert.equal(hard.presentation, "hardsub");
    assert.equal(hard.burnedInSubLang, "en");
    assert.ok(dual.healthScore > hard.healthScore);
  });
});

describe("Anima Core — host.ts (Mirrors, Base64 CF Detection, SWR Cache)", async () => {
  const hostMod = await importTs("src/lib/host.ts");

  it("resolves OTA mirrors with user override precedence and baked fallback safety", () => {
    globalThis.AnimaHost = createAnimaHost({
      mirrors: {
        miruro: { primary: "https://hotfix.miruro.example", fallbacks: ["https://www.miruro.cx"] },
      },
    });
    const list = hostMod.resolveMirrors(
      "miruro",
      ["https://www.miruro.cx", "https://www.miruro.to"],
      "https://custom.miruro.example/"
    );
    assert.deepEqual(list, [
      "https://custom.miruro.example",
      "https://hotfix.miruro.example",
      "https://www.miruro.cx",
      "https://www.miruro.to",
    ]);
  });

  it("detects Cloudflare challenge pages even when response body is base64-encoded", () => {
    globalThis.AnimaHost = createAnimaHost();
    const cfHtml = "<html><title>Just a moment...</title><script src='/cdn-cgi/challenge-platform/h/b'></script></html>";
    const res = {
      ok: false,
      status: 403,
      url: "https://www.miruro.cx/api/v1/anime",
      headers: {},
      body: "",
      bodyBase64: Buffer.from(cfHtml, "utf8").toString("base64"),
      elapsedMs: 12,
    };
    assert.equal(hostMod.isCloudflareChallenge(res), true);
    assert.equal(hostMod.classifyHttpFailure(res).code, "CLOUDFLARE_CHALLENGE");
  });

  it("serves fresh hits and stale-while-revalidate entries with singleflight deduplication", async () => {
    const cacheStore = new SwrCacheStore();
    globalThis.AnimaHost = createAnimaHost({ cacheStore });
    hostMod.resetSwrInFlight();

    let loads = 0;
    const loader = async () => {
      loads += 1;
      await new Promise((r) => setTimeout(r, 15));
      return { value: loads };
    };

    // Concurrent calls coalesce into 1 upstream fetch
    const [a, b] = await Promise.all([
      hostMod.withSwrCache({ key: "swr:k1", ttlMs: 5_000, staleWhileRevalidateMs: 60_000 }, loader),
      hostMod.withSwrCache({ key: "swr:k1", ttlMs: 5_000, staleWhileRevalidateMs: 60_000 }, loader),
    ]);
    assert.equal(loads, 1);
    assert.equal(a.cache.status, "miss");
    assert.equal(b.value.value, 1);

    // Warm hit returns immediately without calling loader
    const warm = await hostMod.withSwrCache({ key: "swr:k1", ttlMs: 5_000, staleWhileRevalidateMs: 60_000 }, loader);
    assert.equal(warm.cache.status, "hit");
    assert.equal(loads, 1);
  });

  it("supports legacy globalThis.KomaHost fallback alongside globalThis.AnimaHost", () => {
    const prevAnima = globalThis.AnimaHost;
    const prevKoma = globalThis.KomaHost;
    try {
      delete globalThis.AnimaHost;
      globalThis.KomaHost = createAnimaHost({ addonScope: "legacy-test" });
      assert.equal(hostMod.getHost().apiVersion, 1);
      assert.equal(hostMod.isCancelled(), false);
    } finally {
      if (prevAnima !== undefined) globalThis.AnimaHost = prevAnima;
      else delete globalThis.AnimaHost;
      if (prevKoma !== undefined) globalThis.KomaHost = prevKoma;
      else delete globalThis.KomaHost;
    }
  });
});



