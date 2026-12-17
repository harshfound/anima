/**
 * Anima Composable Orchestrator
 *
 * Drives real QuickJS WASM addon sandboxes end-to-end:
 * - Capability discovery via `manifest.json` (`resourceIndex`)
 * - Home discovery (`getCatalogBatch` fast-path) & weekly airing schedules
 * - Airtight Catalog -> Mappings -> Meta -> EpisodeGuide composition
 * - Parallel stream + skip resolution with hard per-addon timeout budgets,
 *   cooperative cancellation, live `ProgressiveSink` emission, and `healthScore` ranking.
 */

import fs from "node:fs";
import path from "node:path";
import {
  createCancellationRegistry,
  createAnimaHost,
  ROOT_DIR,
  SwrCacheStore,
} from "./host.mjs";
import { loadAddonInQuickJS } from "./sandbox.mjs";

function matchesPrefix(id, prefixes) {
  if (!id || !Array.isArray(prefixes) || prefixes.length === 0) return false;
  const lower = String(id).toLowerCase();
  return prefixes.some((p) => p === "*" || lower.startsWith(String(p).toLowerCase()));
}

function parseCanonicalNamespace(canonicalId) {
  const s = String(canonicalId || "").trim();
  const idx = s.indexOf(":");
  if (idx <= 0) return {};
  const ns = s.slice(0, idx).toLowerCase();
  const val = s.slice(idx + 1).trim();
  if (!val) return {};
  if (["anilist", "mal", "kitsu", "tmdb", "tvdb", "anidb", "livechart"].includes(ns)) {
    const num = Number.parseInt(val, 10);
    return Number.isFinite(num) && num > 0 ? { [ns]: num } : {};
  }
  if (ns === "imdb" || ns === "animeplanet") return { [ns]: val };
  return {};
}

function mergeIds(base, patch) {
  const inferred = parseCanonicalNamespace(base?.primary || patch?.primary);
  const out = {
    primary: base?.primary || patch?.primary || "unknown:0",
    anilist: base?.anilist ?? patch?.anilist ?? inferred.anilist ?? null,
    mal: base?.mal ?? patch?.mal ?? inferred.mal ?? null,
    kitsu: base?.kitsu ?? patch?.kitsu ?? inferred.kitsu ?? null,
    tmdb: base?.tmdb ?? patch?.tmdb ?? inferred.tmdb ?? null,
    tvdb: base?.tvdb ?? patch?.tvdb ?? inferred.tvdb ?? null,
    imdb: base?.imdb ?? patch?.imdb ?? inferred.imdb ?? null,
    anidb: base?.anidb ?? patch?.anidb ?? inferred.anidb ?? null,
    livechart: base?.livechart ?? patch?.livechart ?? inferred.livechart ?? null,
    animeplanet: base?.animeplanet ?? patch?.animeplanet ?? inferred.animeplanet ?? null,
    custom: { ...(base?.custom ?? {}), ...(patch?.custom ?? {}) },
  };
  if (Object.keys(out.custom).length === 0) delete out.custom;
  return out;
}

function candidateIdsFrom(canonicalId, ids) {
  const list = [];
  const push = (id) => {
    if (id && !list.includes(id)) list.push(id);
  };
  push(canonicalId);
  if (ids?.anilist) push(`anilist:${ids.anilist}`);
  if (ids?.mal) push(`mal:${ids.mal}`);
  if (ids?.kitsu) push(`kitsu:${ids.kitsu}`);
  if (ids?.tmdb) push(`tmdb:${ids.tmdb}`);
  if (ids?.tvdb) push(`tvdb:${ids.tvdb}`);
  if (ids?.imdb) push(`imdb:${ids.imdb}`);
  return list;
}

function runWithHardBudget(fn, budgetMs, onTimeout) {
  return new Promise((resolve) => {
    let settled = false;
    const timer = setTimeout(() => {
      if (settled) return;
      settled = true;
      resolve(onTimeout());
    }, budgetMs);

    Promise.resolve()
      .then(fn)
      .then(
        (val) => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          resolve(val);
        },
        (err) => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          resolve({
            __error: err instanceof Error ? err.message : String(err),
          });
        }
      );
  });
}

export function createOrchestrator(options = {}) {
  const manifestPath = options.manifestPath ?? path.join(ROOT_DIR, "manifest.json");
  const manifest = options.manifest ?? JSON.parse(fs.readFileSync(manifestPath, "utf8"));
  const cacheStore = options.cacheStore ?? new SwrCacheStore();
  const cancellation = options.cancellation ?? createCancellationRegistry();
  const sandboxes = new Map();

  function getAddonMeta(id) {
    return manifest.addons.find((a) => a.id === id) || null;
  }

  function listAddonsFor(resource, filterIds) {
    const orderedIds = manifest.resourceIndex?.[resource] || [];
    const list = orderedIds
      .map((id) => getAddonMeta(id))
      .filter((a) => Boolean(a && a.enabled));
    if (Array.isArray(filterIds) && filterIds.length > 0) {
      const set = new Set(filterIds);
      return list.filter((a) => set.has(a.id));
    }
    return list;
  }

  async function getSandbox(addonId) {
    if (sandboxes.has(addonId)) return sandboxes.get(addonId);
    const meta = getAddonMeta(addonId);
    if (!meta) throw new Error(`Unknown Anima addon "${addonId}"`);

    const bundlePath = path.isAbsolute(meta.bundlePath)
      ? meta.bundlePath
      : path.join(ROOT_DIR, meta.bundlePath);
    const host = createAnimaHost({
      addonScope: addonId,
      cacheStore,
      cancellation,
      mirrors: options.mirrors,
      httpInterceptor: options.httpInterceptor,
      webview: options.webview,
      verbose: options.verbose,
    });

    const sandbox = await loadAddonInQuickJS(bundlePath, host);
    sandboxes.set(addonId, sandbox);
    return sandbox;
  }

  async function invokeAddon(addonId, method, req, budgetOverrideMs) {
    const meta = getAddonMeta(addonId);
    const budgetMs = budgetOverrideMs ?? meta?.defaultTimeoutBudgetMs ?? 12_000;
    const token = req?.cancelToken || cancellation.createToken(addonId);
    const startedAt = Date.now();

    const sb = await getSandbox(addonId);
    const res = await runWithHardBudget(
      () => sb.call(method, { ...req, cancelToken: token, budgetMs }),
      budgetMs + 50,
      () => {
        cancellation.cancel(token);
        return {
          data: null,
          diagnostics: [
            {
              code: "BUDGET_EXCEEDED",
              severity: "error",
              stage: "compose",
              addonId,
              message: `Addon "${addonId}" exceeded hard ${budgetMs}ms budget in ${method}().`,
              elapsedMs: Date.now() - startedAt,
              retryable: true,
            },
          ],
          elapsedMs: Date.now() - startedAt,
        };
      }
    );

    if (res && res.__error) {
      return {
        data: null,
        diagnostics: [
          {
            code: "INTERNAL_ERROR",
            severity: "error",
            stage: "compose",
            addonId,
            message: res.__error,
            elapsedMs: Date.now() - startedAt,
            retryable: false,
          },
        ],
        elapsedMs: Date.now() - startedAt,
      };
    }

    return res;
  }

  async function loadHome(opts = {}) {
    const startedAt = Date.now();
    const catalogAddons = listAddonsFor("catalog", opts.addons);
    const primary = catalogAddons[0];
    if (!primary) throw new Error("No catalog addon enabled in manifest.json");

    const catalogIds = opts.catalogIds ?? ["trending", "seasonal", "popular", "movies"];
    const limit = opts.limit ?? 12;

    if (primary.supportsBatchCatalog) {
      const env = await invokeAddon(primary.id, "getCatalogBatch", {
        catalogIds,
        limit,
        filter: { sfw: opts.sfw ?? true },
        allowStale: opts.allowStale,
      });
      return {
        addonId: primary.id,
        rails: env.data || {},
        cache: env.cache,
        diagnostics: env.diagnostics || [],
        elapsedMs: Date.now() - startedAt,
      };
    }

    const rails = {};
    const diagnostics = [];
    await Promise.all(
      catalogIds.map(async (cid) => {
        const env = await invokeAddon(primary.id, "getCatalog", {
          catalogId: cid,
          limit,
          filter: { sfw: opts.sfw ?? true },
        });
        if (env.data) rails[cid] = env.data;
        if (env.diagnostics) diagnostics.push(...env.diagnostics);
      })
    );
    return { addonId: primary.id, rails, diagnostics, elapsedMs: Date.now() - startedAt };
  }

  async function getWeeklySchedule(opts = {}) {
    const schedAddon = listAddonsFor("schedule", opts.addons)[0];
    if (!schedAddon) throw new Error("No schedule addon enabled in manifest.json");
    return invokeAddon(schedAddon.id, "getSchedule", opts);
  }

  async function composeAnimeDetail(canonicalId, opts = {}) {
    const startedAt = Date.now();
    const diagnostics = [];
    let reconciledIds = mergeIds({ primary: canonicalId }, opts.ids);

    // Step 1: Cross-ID reconciliation via `mappings` addons (e.g., kitsu:12 -> anilist:21, mal:21, tvdb:81797)
    const mappingAddons = listAddonsFor("mappings").filter((a) =>
      candidateIdsFrom(canonicalId, reconciledIds).some((cid) => matchesPrefix(cid, a.idPrefixes))
    );
    if (opts.enrichMappings !== false && mappingAddons.length > 0) {
      const mEnv = await invokeAddon(mappingAddons[0].id, "resolveMappings", {
        id: canonicalId,
        ids: reconciledIds,
        allowStale: opts.allowStale,
      });
      if (mEnv.data) reconciledIds = mergeIds(reconciledIds, mEnv.data);
      if (mEnv.diagnostics) diagnostics.push(...mEnv.diagnostics);
    }

    // Step 2: Resolve Meta + EpisodeGuide in parallel using reconciled CanonicalIds
    const allIds = candidateIdsFrom(canonicalId, reconciledIds);
    const metaAddons = listAddonsFor("meta").filter((a) =>
      allIds.some((cid) => matchesPrefix(cid, a.idPrefixes))
    );
    const epAddons = listAddonsFor("episodes").filter((a) =>
      allIds.some((cid) => matchesPrefix(cid, a.idPrefixes))
    );

    const metaPromise = (async () => {
      for (const ma of metaAddons) {
        const matchedId = allIds.find((cid) => matchesPrefix(cid, ma.idPrefixes)) || canonicalId;
        const env = await invokeAddon(ma.id, "getMeta", {
          id: matchedId,
          ids: reconciledIds,
          allowStale: opts.allowStale,
        });
        if (env.diagnostics) diagnostics.push(...env.diagnostics);
        if (env.data) return { meta: env.data, cache: env.cache, addonId: ma.id };
      }
      return { meta: null, cache: undefined, addonId: null };
    })();

    const primaryEpAddon = epAddons.find((a) => a.id !== "animefiller") || epAddons[0] || null;
    const fillerAddon = epAddons.find((a) => a.id === "animefiller") || null;

    const epPromise = (async () => {
      if (opts.includeEpisodes === false || !primaryEpAddon) return null;
      const matchedId = allIds.find((cid) => matchesPrefix(cid, primaryEpAddon.idPrefixes)) || canonicalId;
      const env = await invokeAddon(primaryEpAddon.id, "getEpisodes", {
        id: matchedId,
        ids: reconciledIds,
        includeSpecials: true,
        includeFillerTags: false,
        animeTitle: opts.animeTitle,
        allowStale: opts.allowStale,
      });
      if (env.diagnostics) diagnostics.push(...env.diagnostics);
      return env.data || null;
    })();

    const [metaResult, primaryEpisodes] = await Promise.all([metaPromise, epPromise]);
    const meta = metaResult.meta;
    if (meta?.ids) reconciledIds = mergeIds(reconciledIds, meta.ids);
    if (primaryEpisodes?.ids) reconciledIds = mergeIds(reconciledIds, primaryEpisodes.ids);

    // Hydrate transparent anime title logo from Metahub when IMDb ID is reconciled
    if (meta && !meta.logoUrl && reconciledIds.imdb && /^tt\d+$/i.test(reconciledIds.imdb)) {
      meta.logoUrl = `https://images.metahub.space/logo/medium/${reconciledIds.imdb}/img`;
    }

    // Additive episode enrichment: overlay filler/canon/recap badges from standalone `animefiller`
    // without overwriting titles, thumbnails, or synopses from AniZip/Kitsu.
    let episodes = primaryEpisodes;
    if (opts.includeEpisodes !== false && opts.includeFillerTags !== false && fillerAddon) {
      const fillerIds = candidateIdsFrom(canonicalId, reconciledIds);
      const matchedId = fillerIds.find((cid) => matchesPrefix(cid, fillerAddon.idPrefixes)) || canonicalId;
      const fEnv = await invokeAddon(fillerAddon.id, "getEpisodes", {
        id: matchedId,
        ids: reconciledIds,
        includeFillerTags: true,
        animeTitle: opts.animeTitle || meta?.title || meta?.titles?.romaji || meta?.titles?.english,
        allowStale: opts.allowStale,
      });
      if (fEnv.diagnostics) diagnostics.push(...fEnv.diagnostics);
      const fillerGuide = fEnv.data;
      if (fillerGuide && Array.isArray(fillerGuide.episodes) && fillerGuide.episodes.length > 0) {
        if (!episodes || !Array.isArray(episodes.episodes) || episodes.episodes.length === 0) {
          episodes = fillerGuide;
        } else {
          const byNum = new Map();
          for (const fe of fillerGuide.episodes) {
            if (typeof fe.number === "number") byNum.set(fe.number, fe);
          }
          episodes = {
            ...episodes,
            episodes: episodes.episodes.map((ep) => {
              const tag = byNum.get(ep.number) || (ep.absoluteNumber ? byNum.get(ep.absoluteNumber) : undefined);
              if (!tag) return ep;
              return {
                ...ep,
                fillerStatus: tag.fillerStatus ?? ep.fillerStatus,
                isFiller: tag.isFiller ?? ep.isFiller,
                isRecap: tag.isRecap ?? ep.isRecap,
              };
            }),
          };
        }
      }
    }

    const identity = meta
      ? {
          id: meta.id,
          ids: reconciledIds,
          title: meta.title,
          titles: meta.titles,
          format: meta.format,
          year: meta.year,
          season: meta.season,
          episodeCount: meta.episodeCount,
        }
      : {
          id: canonicalId,
          ids: reconciledIds,
          title: opts.animeTitle || canonicalId,
        };

    return {
      identity,
      ids: reconciledIds,
      meta,
      metaAddonId: metaResult.addonId,
      metaCache: metaResult.cache,
      episodes,
      diagnostics,
      elapsedMs: Date.now() - startedAt,
    };
  }

  async function resolvePlayback(identityOrId, episodeInput = 1, opts = {}) {
    const startedAt = Date.now();
    let identity =
      typeof identityOrId === "string"
        ? (await composeAnimeDetail(identityOrId, { includeEpisodes: true, includeFillerTags: false })).identity
        : identityOrId;

    let episodeRef =
      typeof episodeInput === "number"
        ? { number: episodeInput }
        : { number: episodeInput.number ?? 1, ...episodeInput };

    // Auto-enrich EpisodeRef coordinates if an EpisodeGuide was supplied
    if (opts.episodes?.episodes) {
      const epMeta = opts.episodes.episodes.find(
        (e) => e.number === episodeRef.number || e.absoluteNumber === episodeRef.number
      );
      if (epMeta) {
        episodeRef = {
          number: epMeta.number,
          absoluteNumber: epMeta.absoluteNumber ?? episodeRef.absoluteNumber ?? null,
          seasonNumber: epMeta.seasonNumber ?? episodeRef.seasonNumber ?? null,
          seasonEpisodeNumber: epMeta.seasonEpisodeNumber ?? episodeRef.seasonEpisodeNumber ?? null,
          kind: epMeta.kind ?? episodeRef.kind,
          durationSeconds: epMeta.durationSeconds ?? episodeRef.durationSeconds ?? null,
        };
      }
    }

    const allIds = candidateIdsFrom(identity.id, identity.ids);
    const streamAddons = listAddonsFor("streams", opts.addons).filter((a) =>
      allIds.some((cid) => matchesPrefix(cid, a.idPrefixes))
    );
    const streamAddonIds = new Set(streamAddons.map((a) => a.id));

    // Only fan out to standalone skip & external subtitle addons (stream addons already emit
    // their own chapters & native synced subtitles inside resolveStreams in a single call).
    const skipAddons =
      opts.includeSkip === false
        ? []
        : listAddonsFor("skip").filter(
            (a) => !streamAddonIds.has(a.id) && allIds.some((cid) => matchesPrefix(cid, a.idPrefixes))
          );

    const externalSubAddons =
      opts.includeExternalSubtitles === false
        ? []
        : listAddonsFor("subtitles").filter(
            (a) =>
              !streamAddonIds.has(a.id) &&
              !a.resources.includes("streams") &&
              allIds.some((cid) => matchesPrefix(cid, a.idPrefixes))
          );

    const sources = [];
    const subtitles = [];
    const skipMarkers = [];
    const diagnostics = [];
    const perAddonTimings = {};
    const emittedKeys = new Set();
    let ttfsMs = null;

    const forwardSink = {
      emit(ev) {
        if (ev.type === "source") {
          const s = ev.source;
          const key = `${s.url}|${s.addonId}|${s.server}|${s.presentation}|${s.category}|${s.quality}`;
          if (emittedKeys.has(key)) return;
          emittedKeys.add(key);
          if (ttfsMs === null) ttfsMs = Date.now() - startedAt;
        }
        opts.sink?.emit(ev);
      },
    };

    const tasks = [
      ...streamAddons.map(async (addon) => {
        const t0 = Date.now();
        const env = await invokeAddon(
          addon.id,
          "resolveStreams",
          {
            anime: identity,
            episode: episodeRef,
            category: opts.category ?? "all",
            settings: opts.settingsByAddon?.[addon.id],
            allowStale: opts.allowStale,
            sink: forwardSink,
          },
          opts.addonBudgetMs ?? addon.defaultTimeoutBudgetMs
        );
        perAddonTimings[addon.id] = Date.now() - t0;
        if (env.data?.sources) {
          if (ttfsMs === null && env.data.sources.length > 0) ttfsMs = Date.now() - startedAt;
          sources.push(...env.data.sources);
        }
        if (env.data?.subtitles) subtitles.push(...env.data.subtitles);
        if (env.data?.skipMarkers) skipMarkers.push(...env.data.skipMarkers);
        if (env.diagnostics) diagnostics.push(...env.diagnostics);
      }),
      ...skipAddons.map(async (addon) => {
        const t0 = Date.now();
        const env = await invokeAddon(
          addon.id,
          "getSkipMarkers",
          {
            id: identity.id,
            ids: identity.ids,
            episodeNumber: episodeRef.number,
            episodeLengthSeconds: episodeRef.durationSeconds ?? 0,
            allowStale: opts.allowStale,
          },
          Math.min(opts.addonBudgetMs ?? 5_000, 5_000)
        );
        perAddonTimings[`${addon.id}:skip`] = Date.now() - t0;
        if (Array.isArray(env.data)) {
          for (const m of env.data) {
            skipMarkers.push(m);
            forwardSink.emit({ type: "skip", marker: m });
          }
        }
        if (env.diagnostics) diagnostics.push(...env.diagnostics);
      }),
      ...externalSubAddons.map(async (addon) => {
        const t0 = Date.now();
        const env = await invokeAddon(
          addon.id,
          "resolveSubtitles",
          {
            anime: identity,
            episode: episodeRef,
            preferredLanguages: opts.preferredLanguages,
            allowStale: opts.allowStale,
          },
          Math.min(opts.addonBudgetMs ?? 5_500, 5_500)
        );
        perAddonTimings[`${addon.id}:subtitles`] = Date.now() - t0;
        if (Array.isArray(env.data)) {
          for (const t of env.data) {
            subtitles.push(t);
            forwardSink.emit({ type: "subtitle", subtitle: t });
          }
        }
        if (env.diagnostics) diagnostics.push(...env.diagnostics);
      }),
    ];

    await Promise.all(tasks);

    // Zero-loss deduplication: keep distinct servers, addons, and presentations intact
    const sourceMap = new Map();
    for (const s of sources) {
      const key = `${s.url}|${s.addonId}|${s.server}|${s.presentation}|${s.category}|${s.quality}`;
      const prev = sourceMap.get(key);
      if (!prev || s.healthScore > prev.healthScore) sourceMap.set(key, s);
    }
    const rankedSources = [...sourceMap.values()].sort((a, b) => b.healthScore - a.healthScore);

    // Zero-loss subtitle merge: dedupe strictly by URL, rank provider-native ahead of external,
    // English full dialogue -> English forced -> other languages, and .ass > .ssa > .vtt > .srt.
    const subMap = new Map();
    for (const t of subtitles) {
      if (!t?.url) continue;
      const key = t.url.trim();
      const prev = subMap.get(key);
      if (!prev) {
        subMap.set(key, t);
      } else {
        subMap.set(key, {
          ...prev,
          isDefault: Boolean(prev.isDefault || t.isDefault),
          boundStreamId: prev.boundStreamId ?? t.boundStreamId,
          fontUrls:
            prev.fontUrls || t.fontUrls
              ? [...new Set([...(prev.fontUrls ?? []), ...(t.fontUrls ?? [])])]
              : undefined,
        });
      }
    }
    const fmtRank = { ass: 0, ssa: 1, vtt: 2, srt: 3 };
    const mergedSubtitles = [...subMap.values()].sort((a, b) => {
      const aExt = a.isExternal ? 1 : 0;
      const bExt = b.isExternal ? 1 : 0;
      if (aExt !== bExt) return aExt - bExt;
      const aEn = a.language === "en" && !a.isForced ? 0 : a.language === "en" ? 1 : 2;
      const bEn = b.language === "en" && !b.isForced ? 0 : b.language === "en" ? 1 : 2;
      if (aEn !== bEn) return aEn - bEn;
      const fmtDiff = (fmtRank[a.format] ?? 9) - (fmtRank[b.format] ?? 9);
      if (fmtDiff !== 0) return fmtDiff;
      if (Boolean(a.isDefault) !== Boolean(b.isDefault)) return a.isDefault ? -1 : 1;
      return String(a.label || "").localeCompare(String(b.label || ""));
    });

    const skipMap = new Map();
    for (const m of skipMarkers) {
      const key = `${m.kind}:${Math.round(m.startSeconds)}:${Math.round(m.endSeconds)}`;
      if (!skipMap.has(key)) skipMap.set(key, m);
    }
    const mergedSkips = [...skipMap.values()].sort((a, b) => a.startSeconds - b.startSeconds);

    return {
      identity,
      episode: episodeRef,
      sources: rankedSources,
      subtitles: mergedSubtitles,
      skipMarkers: mergedSkips,
      diagnostics,
      perAddonTimings,
      ttfsMs,
      elapsedMs: Date.now() - startedAt,
    };
  }

  function dispose() {
    for (const sb of sandboxes.values()) sb.dispose();
    sandboxes.clear();
  }

  return {
    manifest,
    cacheStore,
    cancellation,
    listAddonsFor,
    getSandbox,
    invokeAddon,
    loadHome,
    getWeeklySchedule,
    composeAnimeDetail,
    resolvePlayback,
    dispose,
  };
}
