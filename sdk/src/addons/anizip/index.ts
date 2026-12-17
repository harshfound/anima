import {
  defineAddon,
  type CacheHint,
  type CanonicalId,
  type CanonicalIds,
  type DiagnosticEvent,
  type EpisodeGuide,
  type EpisodeKind,
  type EpisodeMeta,
  type EpisodesRequest,
  type MappingRequest,
  type ResourceEnvelope,
  type SettingField,
} from "../../../sdk";
import { createEnvelope, makeDiagnostic } from "../../lib/envelope";
import {
  BROWSER_USER_AGENT,
  classifyHttpFailure,
  computeBudgetedTimeout,
  httpText,
  isCancelled,
  readSettings,
  resolveMirrors,
  withSwrCache,
} from "../../lib/host";
import {
  buildCanonicalIds,
  formatCanonicalId,
  makeEpisodeId,
  mergeCanonicalIds,
  parseCanonicalId,
} from "../../lib/identity";
import { isCircuitOpen, recordCircuitFailure, recordCircuitSuccess } from "../../lib/net";

const ADDON_ID = "anizip";
const BAKED_ANIZIP = ["https://api.ani.zip"] as const;
const BAKED_ARM = ["https://arm.haglund.dev"] as const;
const DEFAULT_TMDB_API_KEY = "307b7b8ef035c6aa336900aef4e203bd";
const TMDB_API_ORIGIN = "https://api.themoviedb.org";
const TMDB_STILL_BASE = "https://image.tmdb.org/t/p/w780";

interface AniZipSettings extends Record<string, unknown> {
  anizipBaseUrl: string;
  armBaseUrl: string;
  tmdbApiKey: string;
  episodeTitleLanguage: "en" | "ja" | "x-jat";
  includeSpecials: boolean;
  mappingCacheHours: number;
  episodeCacheHours: number;
  timeoutMs: number;
}

const DEFAULT_SETTINGS: AniZipSettings = {
  anizipBaseUrl: "",
  armBaseUrl: "",
  tmdbApiKey: DEFAULT_TMDB_API_KEY,
  episodeTitleLanguage: "en",
  includeSpecials: true,
  mappingCacheHours: 24,
  episodeCacheHours: 4,
  timeoutMs: 6_000,
};

interface RawAniZipMappings {
  animeplanet_id?: string | null;
  kitsu_id?: number | string | null;
  mal_id?: number | string | null;
  type?: string | null;
  anilist_id?: number | string | null;
  anidb_id?: number | string | null;
  livechart_id?: number | string | null;
  thetvdb_id?: number | string | null;
  imdb_id?: string | null;
  themoviedb_id?: number | string | null;
}

interface RawArmPayload {
  anidb?: number | string | null;
  anilist?: number | string | null;
  "anime-planet"?: string | null;
  imdb?: string | null;
  kitsu?: number | string | null;
  livechart?: number | string | null;
  myanimelist?: number | string | null;
  themoviedb?: number | string | null;
  thetvdb?: number | string | null;
}

interface RawAniZipEpisode {
  tvdbId?: number;
  seasonNumber?: number;
  episodeNumber?: number;
  absoluteEpisodeNumber?: number;
  title?: Record<string, string | null>;
  airDate?: string;
  airdate?: string;
  airDateUtc?: string;
  runtime?: number;
  length?: number;
  overview?: string;
  summary?: string;
  image?: string;
  episode?: string;
  anidbEid?: number;
  rating?: string | number;
}

interface RawAniZipPayload {
  titles?: Record<string, string>;
  episodes?: Record<string, RawAniZipEpisode>;
  episodeCount?: number;
  specialCount?: number;
  mappings?: RawAniZipMappings;
}

interface RawTmdbEpisode {
  episode_number?: number;
  name?: string | null;
  overview?: string | null;
  runtime?: number | null;
  still_path?: string | null;
}

interface RawTmdbSeasonSummary {
  season_number?: number;
  name?: string | null;
  episode_count?: number | null;
}

interface RawTmdbSeriesPayload {
  seasons?: RawTmdbSeasonSummary[];
}

interface RawTmdbSeasonPayload {
  season_number?: number;
  episodes?: RawTmdbEpisode[];
}

async function fetchTmdbSeasonsMeta(
  tmdbId: number,
  apiKey: string,
  timeoutMs: number,
  cancelToken?: string
): Promise<RawTmdbSeasonSummary[]> {
  const { value } = await withSwrCache<RawTmdbSeasonSummary[]>(
    {
      key: `tmdb:seasons:v1:${tmdbId}`,
      ttlMs: 24 * 60 * 60_000,
      staleWhileRevalidateMs: 7 * 24 * 60 * 60_000,
      allowStale: true,
      shouldCache: (v) => v.length > 0,
    },
    async () => {
      const url = `${TMDB_API_ORIGIN}/3/tv/${tmdbId}?api_key=${encodeURIComponent(apiKey)}&language=en-US`;
      const res = await httpText(url, {
        headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
        timeoutMs: Math.max(2_500, Math.min(timeoutMs, 4_500)),
        cancelToken,
      });
      if (!res.ok || !res.body) return [];
      try {
        const parsed = JSON.parse(res.body) as RawTmdbSeriesPayload;
        return Array.isArray(parsed.seasons) ? parsed.seasons : [];
      } catch {
        return [];
      }
    }
  );
  return value.filter((s) => typeof s.season_number === "number" && s.season_number >= 1);
}

async function fetchTmdbSeasonMap(
  tmdbId: number,
  seasonNumber: number,
  apiKey: string,
  timeoutMs: number,
  cancelToken?: string
): Promise<Map<number, RawTmdbEpisode>> {
  const { value } = await withSwrCache<RawTmdbEpisode[]>(
    {
      key: `tmdb:season:v1:${tmdbId}:${seasonNumber}`,
      ttlMs: 24 * 60 * 60_000,
      staleWhileRevalidateMs: 7 * 24 * 60 * 60_000,
      allowStale: true,
      shouldCache: (v) => v.length > 0,
    },
    async () => {
      const url = `${TMDB_API_ORIGIN}/3/tv/${tmdbId}/season/${seasonNumber}?api_key=${encodeURIComponent(apiKey)}&language=en-US`;
      const res = await httpText(url, {
        headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
        timeoutMs: Math.max(2_500, Math.min(timeoutMs, 5_000)),
        cancelToken,
      });
      if (!res.ok || !res.body) return [];
      try {
        const parsed = JSON.parse(res.body) as RawTmdbSeasonPayload;
        return Array.isArray(parsed.episodes) ? parsed.episodes : [];
      } catch {
        return [];
      }
    }
  );
  const byNum = new Map<number, RawTmdbEpisode>();
  for (const ep of value) {
    if (typeof ep.episode_number === "number" && ep.episode_number > 0) {
      byNum.set(ep.episode_number, ep);
    }
  }
  return byNum;
}

async function enrichEpisodesWithTmdbStills(
  tmdbId: number | null | undefined,
  episodes: EpisodeMeta[],
  settings: AniZipSettings,
  opts: { timeoutMs: number; cancelToken?: string }
): Promise<void> {
  if (!tmdbId || episodes.length === 0 || isCancelled(opts.cancelToken)) return;
  const apiKey = (settings.tmdbApiKey || DEFAULT_TMDB_API_KEY).trim();
  if (!apiKey) return;

  const tmdbSeasons = await fetchTmdbSeasonsMeta(tmdbId, apiKey, opts.timeoutMs, opts.cancelToken)
    .catch(() => [] as RawTmdbSeasonSummary[]);
  const seasonNames = new Map<number, string>();
  const sortedTmdbSeasons = [...tmdbSeasons].sort((a, b) => (a.season_number ?? 0) - (b.season_number ?? 0));
  for (const s of sortedTmdbSeasons) {
    if (typeof s.season_number === "number" && s.name?.trim()) {
      seasonNames.set(s.season_number, s.name.trim());
    }
  }

  // When a multi-season continuous series (e.g. One Piece 1..1180) matches TMDB's cumulative
  // season episode counts, assign exact TMDB seasonNumber + Story Arc name by cumulative range.
  const totalTmdbEps = sortedTmdbSeasons.reduce((acc, s) => acc + (s.episode_count ?? 0), 0);
  const useCumulativeTmdbArcs =
    sortedTmdbSeasons.length > 1 &&
    totalTmdbEps > 0 &&
    episodes.length >= 40 &&
    Math.abs(totalTmdbEps - episodes.length) <= Math.max(12, Math.round(totalTmdbEps * 0.05));

  if (useCumulativeTmdbArcs) {
    const arcRanges: Array<{ seasonNumber: number; name: string; startEp: number; endEp: number }> = [];
    let cursor = 1;
    for (let idx = 0; idx < sortedTmdbSeasons.length; idx++) {
      const s = sortedTmdbSeasons[idx]!;
      const count = s.episode_count ?? 0;
      const sn = s.season_number!;
      if (count <= 0) continue;
      const startEp = cursor;
      const endEp = idx === sortedTmdbSeasons.length - 1 ? Math.max(cursor + count - 1, episodes[episodes.length - 1]!.number) : cursor + count - 1;
      arcRanges.push({
        seasonNumber: sn,
        name: s.name?.trim() || `Season ${sn}`,
        startEp,
        endEp,
      });
      cursor += count;
    }

    for (let i = 0; i < episodes.length; i++) {
      const ep = episodes[i]!;
      const arc = arcRanges.find((r) => ep.number >= r.startEp && ep.number <= r.endEp) ?? arcRanges[arcRanges.length - 1];
      if (arc) {
        episodes[i] = {
          ...ep,
          seasonNumber: arc.seasonNumber,
          seasonName: arc.name,
        };
      }
    }
  }

  const allSeasonsOrdered: number[] = [];
  const seenSeasons = new Set<number>();
  for (const ep of episodes) {
    const s = ep.seasonNumber ?? 1;
    if (Number.isInteger(s) && s >= 1 && !seenSeasons.has(s)) {
      seenSeasons.add(s);
      allSeasonsOrdered.push(s);
    }
  }
  if (allSeasonsOrdered.length === 0) allSeasonsOrdered.push(1);

  const targetSeasons =
    allSeasonsOrdered.length <= 4
      ? allSeasonsOrdered
      : [...new Set([...allSeasonsOrdered.slice(0, 2), ...allSeasonsOrdered.slice(-2)])];

  const seasonEntries = await Promise.all(
    targetSeasons.map(async (seasonNum) => {
      try {
        const map = await fetchTmdbSeasonMap(tmdbId, seasonNum, apiKey, opts.timeoutMs, opts.cancelToken);
        return [seasonNum, map] as const;
      } catch {
        return [seasonNum, new Map<number, RawTmdbEpisode>()] as const;
      }
    })
  );

  const seasons = new Map<number, Map<number, RawTmdbEpisode>>(seasonEntries);
  for (let i = 0; i < episodes.length; i++) {
    const ep = episodes[i]!;
    const seasonNum = ep.seasonNumber ?? 1;
    const epLookupNum = ep.seasonEpisodeNumber ?? ep.number;
    const tmdbSeasonMap = seasons.get(seasonNum);
    const tmdbEp = tmdbSeasonMap?.get(epLookupNum) ?? tmdbSeasonMap?.get(ep.number);
    const tmdbSeasonName = ep.seasonName ?? seasonNames.get(seasonNum) ?? null;

    const tmdbStill = tmdbEp?.still_path ? `${TMDB_STILL_BASE}${tmdbEp.still_path}` : null;
    const tmdbRuntimeSecs = typeof tmdbEp?.runtime === "number" && tmdbEp.runtime > 0 ? tmdbEp.runtime * 60 : null;
    const tmdbTitle = cleanText(tmdbEp?.name);

    episodes[i] = {
      ...ep,
      seasonName: tmdbSeasonName,
      thumbnail: tmdbStill ?? ep.thumbnail,
      durationSeconds: ep.durationSeconds ?? tmdbRuntimeSecs,
      title: ep.title ?? tmdbTitle,
      synopsis: ep.synopsis ?? cleanText(tmdbEp?.overview),
    };
  }
}

function toIntOrNull(val: unknown): number | null {
  if (typeof val === "number" && Number.isFinite(val)) return Math.trunc(val);
  if (typeof val === "string" && /^\d+$/.test(val.trim())) return Number.parseInt(val.trim(), 10);
  return null;
}

function cleanText(raw?: string | null): string | null {
  if (!raw) return null;
  const cleaned = raw.replace(/`/g, "'").replace(/\nSource:\s*[^\n]+$/i, "").trim();
  return cleaned || null;
}

function selectQueryParam(
  id: CanonicalId,
  ids?: Partial<CanonicalIds>
): { param: string; armSource: string | null; value: string; cacheId: string } | null {
  const parsed = parseCanonicalId(id);
  const candidates: Array<{ param: string; armSource: string | null; value: string | number | null }> = [];

  if (parsed) {
    const map: Record<string, { param: string; arm: string | null }> = {
      anilist: { param: "anilist_id", arm: "anilist" },
      mal: { param: "mal_id", arm: "myanimelist" },
      kitsu: { param: "kitsu_id", arm: "kitsu" },
      tvdb: { param: "thetvdb_id", arm: "thetvdb" },
      tmdb: { param: "themoviedb_id", arm: "themoviedb" },
      imdb: { param: "imdb_id", arm: "imdb" },
      anidb: { param: "anidb_id", arm: "anidb" },
      livechart: { param: "livechart_id", arm: "livechart" },
      animeplanet: { param: "animeplanet_id", arm: "anime-planet" },
    };
    const mapped = map[parsed.namespace];
    if (mapped) candidates.push({ param: mapped.param, armSource: mapped.arm, value: parsed.value });
  }

  if (ids) {
    if (ids.anilist) candidates.push({ param: "anilist_id", armSource: "anilist", value: ids.anilist });
    if (ids.mal) candidates.push({ param: "mal_id", armSource: "myanimelist", value: ids.mal });
    if (ids.kitsu) candidates.push({ param: "kitsu_id", armSource: "kitsu", value: ids.kitsu });
    if (ids.tvdb) candidates.push({ param: "thetvdb_id", armSource: "thetvdb", value: ids.tvdb });
    if (ids.tmdb) candidates.push({ param: "themoviedb_id", armSource: "themoviedb", value: ids.tmdb });
    if (ids.imdb) candidates.push({ param: "imdb_id", armSource: "imdb", value: ids.imdb });
    if (ids.anidb) candidates.push({ param: "anidb_id", armSource: "anidb", value: ids.anidb });
  }

  const chosen = candidates.find((c) => c.value !== null && c.value !== undefined && String(c.value).trim() !== "");
  if (!chosen) return null;
  const strVal = String(chosen.value).trim();
  return { param: chosen.param, armSource: chosen.armSource, value: strVal, cacheId: `${chosen.param}:${strVal}` };
}

function mappingsToCanonical(
  raw: RawAniZipMappings | undefined,
  fallbackId: CanonicalId,
  existing?: Partial<CanonicalIds>
): CanonicalIds {
  const anilist = toIntOrNull(raw?.anilist_id);
  const mal = toIntOrNull(raw?.mal_id);
  const kitsu = toIntOrNull(raw?.kitsu_id);
  const primary: CanonicalId = anilist
    ? formatCanonicalId("anilist", anilist)
    : mal
      ? formatCanonicalId("mal", mal)
      : kitsu
        ? formatCanonicalId("kitsu", kitsu)
        : fallbackId;

  return mergeCanonicalIds(
    buildCanonicalIds(primary, {
      anilist,
      mal,
      kitsu,
      tmdb: toIntOrNull(raw?.themoviedb_id),
      tvdb: toIntOrNull(raw?.thetvdb_id),
      anidb: toIntOrNull(raw?.anidb_id),
      livechart: toIntOrNull(raw?.livechart_id),
      imdb: typeof raw?.imdb_id === "string" && raw.imdb_id.trim() ? raw.imdb_id.trim() : null,
      animeplanet:
        typeof raw?.animeplanet_id === "string" && raw.animeplanet_id.trim()
          ? raw.animeplanet_id.trim()
          : null,
    }),
    existing
  );
}

function armToCanonical(
  raw: RawArmPayload,
  fallbackId: CanonicalId,
  existing?: Partial<CanonicalIds>
): CanonicalIds {
  return mappingsToCanonical(
    {
      anilist_id: raw.anilist,
      mal_id: raw.myanimelist,
      kitsu_id: raw.kitsu,
      themoviedb_id: raw.themoviedb,
      thetvdb_id: raw.thetvdb,
      anidb_id: raw.anidb,
      livechart_id: raw.livechart,
      imdb_id: raw.imdb,
      animeplanet_id: raw["anime-planet"],
    },
    fallbackId,
    existing
  );
}

async function fetchArmFallback(
  query: { armSource: string | null; value: string },
  fallbackId: CanonicalId,
  existing: Partial<CanonicalIds> | undefined,
  settings: AniZipSettings,
  opts: {
    cancelToken?: string;
    budgetMs?: number;
    startedAtMs: number;
    diagnostics: DiagnosticEvent[];
  }
): Promise<CanonicalIds | null> {
  if (!query.armSource || isCancelled(opts.cancelToken)) return null;
  const origins = resolveMirrors("arm", BAKED_ARM, settings.armBaseUrl);

  for (const origin of origins) {
    const circuitKey = `arm:${origin}`;
    if (isCircuitOpen(circuitKey)) continue;

    const url = `${origin}/api/v2/ids?source=${encodeURIComponent(query.armSource)}&id=${encodeURIComponent(query.value)}`;
    const res = await httpText(url, {
      headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
      timeoutMs: computeBudgetedTimeout(settings.timeoutMs, opts.budgetMs, opts.startedAtMs),
      cancelToken: opts.cancelToken,
    });

    if (!res.ok || !res.body) {
      const classified = classifyHttpFailure(res);
      if (res.status === 429 || res.status >= 500 || res.status === 0) {
        recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
      }
      opts.diagnostics.push(
        makeDiagnostic(classified.code, "mappings", `ARM fallback returned HTTP ${res.status}`, {
          addonId: ADDON_ID,
          resource: "mappings",
          url,
          httpStatus: res.status,
          elapsedMs: res.elapsedMs,
          retryable: classified.retryable,
        })
      );
      continue;
    }

    try {
      const parsed = JSON.parse(res.body) as RawArmPayload | RawArmPayload[];
      const entry = Array.isArray(parsed) ? parsed[0] : parsed;
      if (!entry || typeof entry !== "object") return null;
      recordCircuitSuccess(circuitKey);
      return armToCanonical(entry, fallbackId, existing);
    } catch {
      opts.diagnostics.push(
        makeDiagnostic("MALFORMED_RESPONSE", "mappings", "ARM fallback returned invalid JSON", {
          addonId: ADDON_ID,
          resource: "mappings",
          url,
        })
      );
    }
  }
  return null;
}

async function fetchAniZip(
  id: CanonicalId,
  ids: Partial<CanonicalIds> | undefined,
  settings: AniZipSettings,
  opts: {
    ttlMs: number;
    swrMs: number;
    allowStale?: boolean;
    cancelToken?: string;
    budgetMs?: number;
    startedAtMs: number;
    stage: DiagnosticEvent["stage"];
    resource: string;
    diagnostics: DiagnosticEvent[];
  }
): Promise<{ payload: RawAniZipPayload | null; cache?: CacheHint }> {
  const query = selectQueryParam(id, ids);
  if (!query) {
    opts.diagnostics.push(
      makeDiagnostic("ID_UNMAPPED", opts.stage, `AniZip cannot resolve "${id}"`, {
        addonId: ADDON_ID,
        resource: opts.resource,
      })
    );
    return { payload: null };
  }

  const origins = resolveMirrors("anizip", BAKED_ANIZIP, settings.anizipBaseUrl);
  const { value, cache } = await withSwrCache<RawAniZipPayload | null>(
    {
      key: `anizip:raw:${query.cacheId}`,
      ttlMs: opts.ttlMs,
      staleWhileRevalidateMs: opts.swrMs,
      allowStale: opts.allowStale,
      shouldCache: (p) => p !== null && Boolean(p.mappings || p.episodes),
    },
    async () => {
      if (isCancelled(opts.cancelToken)) return null;
      for (const origin of origins) {
        const circuitKey = `anizip:${origin}`;
        if (isCircuitOpen(circuitKey)) continue;

        const url = `${origin}/mappings?${encodeURIComponent(query.param)}=${encodeURIComponent(query.value)}`;
        const res = await httpText(url, {
          headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
          timeoutMs: computeBudgetedTimeout(settings.timeoutMs, opts.budgetMs, opts.startedAtMs),
          cancelToken: opts.cancelToken,
        });

        if (!res.ok || !res.body) {
          const classified = classifyHttpFailure(res);
          if (res.status === 429 || res.status >= 500 || res.status === 0) {
            recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
          }
          opts.diagnostics.push(
            makeDiagnostic(classified.code, opts.stage, `AniZip returned HTTP ${res.status}`, {
              addonId: ADDON_ID,
              resource: opts.resource,
              url,
              httpStatus: res.status,
              elapsedMs: res.elapsedMs,
              retryable: classified.retryable,
            })
          );
          continue;
        }

        try {
          recordCircuitSuccess(circuitKey);
          return JSON.parse(res.body) as RawAniZipPayload;
        } catch {
          opts.diagnostics.push(
            makeDiagnostic("MALFORMED_RESPONSE", opts.stage, "AniZip returned malformed JSON", {
              addonId: ADDON_ID,
              resource: opts.resource,
              url,
            })
          );
        }
      }
      return null;
    }
  );

  return { payload: value, cache };
}

export default defineAddon({
  apiVersion: 1,
  id: ADDON_ID,
  name: "AniZip",
  version: "1.1.1",
  resources: ["mappings", "episodes"],
  idPrefixes: ["anilist:", "mal:", "kitsu:", "tmdb:", "tvdb:", "imdb:", "anidb:"],

  getSettingsSchema(): SettingField[] {
    return [
      {
        key: "episodeTitleLanguage",
        label: "Episode Title Language",
        type: "select",
        default: "en",
        group: "general",
        options: [
          { label: "English", value: "en" },
          { label: "Romaji (x-jat)", value: "x-jat" },
          { label: "Japanese (Native)", value: "ja" },
        ],
      },
      { key: "includeSpecials", label: "Include Specials & OVAs", type: "toggle", default: true, group: "general" },
      { key: "mappingCacheHours", label: "Mapping Cache (hours)", type: "number", default: 24, min: 1, max: 168, group: "cache" },
      { key: "episodeCacheHours", label: "Episode Cache (hours)", type: "number", default: 4, min: 1, max: 48, group: "cache" },
      { key: "anizipBaseUrl", label: "AniZip URL Override", type: "text", default: "", group: "network" },
      { key: "armBaseUrl", label: "ARM Fallback URL Override", type: "text", default: "", group: "network" },
    ];
  },

  async resolveMappings(req: MappingRequest): Promise<ResourceEnvelope<CanonicalIds | null>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const diagnostics: DiagnosticEvent[] = [];
    const ttlMs = settings.mappingCacheHours * 60 * 60_000;
    const query = selectQueryParam(req.id, req.ids);

    if (!query) {
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "mappings", `Unsupported ID "${req.id}"`, {
          addonId: ADDON_ID,
          resource: "mappings",
        })
      );
      return createEnvelope(null, { startedAtMs: startedAt, diagnostics });
    }

    const { value, cache } = await withSwrCache<CanonicalIds | null>(
      {
        key: `anizip:ids:${query.cacheId}`,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 3,
        allowStale: req.allowStale,
        shouldCache: (v) => v !== null,
      },
      async () => {
        const { payload } = await fetchAniZip(req.id, req.ids, settings, {
          ttlMs,
          swrMs: ttlMs * 3,
          allowStale: req.allowStale,
          cancelToken: req.cancelToken,
          budgetMs: req.budgetMs,
          startedAtMs: startedAt,
          stage: "mappings",
          resource: "mappings",
          diagnostics,
        });

        let mapped = payload?.mappings ? mappingsToCanonical(payload.mappings, req.id, req.ids) : null;

        // Failover to ARM (arm.haglund.dev) if AniZip is unreachable or missing IMDb/MAL/AniList
        if (!mapped || (!mapped.imdb && !mapped.tmdb && !mapped.mal)) {
          const armMapped = await fetchArmFallback(query, req.id, mapped ?? req.ids, settings, {
            cancelToken: req.cancelToken,
            budgetMs: req.budgetMs,
            startedAtMs: startedAt,
            diagnostics,
          });
          if (armMapped) {
            mapped = mapped ? mergeCanonicalIds(mapped, armMapped) : armMapped;
          }
        }
        return mapped;
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getEpisodes(req: EpisodesRequest): Promise<ResourceEnvelope<EpisodeGuide>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const diagnostics: DiagnosticEvent[] = [];
    const ttlMs = settings.episodeCacheHours * 60 * 60_000;
    const includeSpecials = req.includeSpecials ?? settings.includeSpecials;
    const query = selectQueryParam(req.id, req.ids);

    if (!query) {
      const ids = buildCanonicalIds(req.id, req.ids);
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "episodes", `Unsupported ID "${req.id}"`, {
          addonId: ADDON_ID,
          resource: "episodes",
        })
      );
      return createEnvelope(
        { animeId: ids.primary, ids, totalRegular: 0, totalSpecials: 0, episodes: [], specials: [] },
        { startedAtMs: startedAt, diagnostics }
      );
    }

    const { value, cache } = await withSwrCache<EpisodeGuide>(
      {
        key: `anizip:eplist:${query.cacheId}:${includeSpecials ? "sp1" : "sp0"}:${settings.episodeTitleLanguage}`,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 6,
        allowStale: req.allowStale,
        shouldCache: (r) => r.episodes.length > 0 || r.specials.length > 0,
      },
      async () => {
        const { payload } = await fetchAniZip(req.id, req.ids, settings, {
          ttlMs,
          swrMs: ttlMs * 6,
          allowStale: req.allowStale,
          cancelToken: req.cancelToken,
          budgetMs: req.budgetMs,
          startedAtMs: startedAt,
          stage: "episodes",
          resource: "episodes",
          diagnostics,
        });

        const ids = mappingsToCanonical(payload?.mappings, req.id, req.ids);
        const animeId = ids.primary;
        if (!payload?.episodes) {
          return { animeId, ids, totalRegular: 0, totalSpecials: 0, episodes: [], specials: [] };
        }

        const isMovie = (payload.mappings?.type || "").toUpperCase() === "MOVIE";
        const episodes: EpisodeMeta[] = [];
        const specials: EpisodeMeta[] = [];

        for (const [key, ep] of Object.entries(payload.episodes)) {
          if (!ep || typeof ep !== "object") continue;
          const isSpecialKey = /^[A-Za-z]/.test(key);
          if (isSpecialKey && !includeSpecials) continue;

          const parsedNum = isSpecialKey
            ? Number.parseFloat(key.replace(/^[A-Za-z]+/, ""))
            : Number.parseFloat(ep.episode || key);
          if (!Number.isFinite(parsedNum)) continue;

          const localizedTitles: Record<string, string> = {};
          if (ep.title && typeof ep.title === "object") {
            for (const [lang, tVal] of Object.entries(ep.title)) {
              const cleaned = cleanText(tVal);
              if (cleaned) localizedTitles[lang] = cleaned;
            }
          }

          const primaryTitle =
            localizedTitles[settings.episodeTitleLanguage] ||
            localizedTitles["en"] ||
            localizedTitles["x-jat"] ||
            localizedTitles["ja"] ||
            null;
          const synopsis = cleanText(ep.overview || ep.summary);
          const runtimeMins =
            typeof ep.runtime === "number" && ep.runtime > 0
              ? ep.runtime
              : typeof ep.length === "number" && ep.length > 0
                ? ep.length
                : null;

          const rawRating =
            typeof ep.rating === "number"
              ? ep.rating
              : typeof ep.rating === "string"
                ? Number.parseFloat(ep.rating)
                : Number.NaN;
          const rating = Number.isFinite(rawRating)
            ? rawRating <= 10
              ? Math.round(rawRating * 10)
              : Math.round(rawRating)
            : null;

          const looksRecap =
            /\b(recap|summary|digest)\b/i.test(primaryTitle || "") ||
            /\b(recap episode|clip show)\b/i.test(synopsis || "");

          let kind: EpisodeKind = "regular";
          if (isSpecialKey) kind = looksRecap ? "recap" : "special";
          else if (isMovie) kind = "movie";
          else if (looksRecap) kind = "recap";

          const item: EpisodeMeta = {
            id: makeEpisodeId(animeId, parsedNum, kind),
            number: parsedNum,
            absoluteNumber:
              typeof ep.absoluteEpisodeNumber === "number"
                ? ep.absoluteEpisodeNumber
                : !isSpecialKey
                  ? parsedNum
                  : null,
            seasonNumber: typeof ep.seasonNumber === "number" ? ep.seasonNumber : null,
            seasonEpisodeNumber: typeof ep.episodeNumber === "number" ? ep.episodeNumber : null,
            kind,
            title: primaryTitle,
            localizedTitles: Object.keys(localizedTitles).length > 0 ? localizedTitles : undefined,
            synopsis,
            thumbnail: ep.image || null,
            airDate: ep.airDate || ep.airdate || null,
            airDateUtc: ep.airDateUtc || null,
            durationSeconds: runtimeMins ? runtimeMins * 60 : null,
            rating,
            isRecap: looksRecap,
            fillerStatus: looksRecap ? "recap" : "unknown",
            externalIds:
              ep.tvdbId || ep.anidbEid ? { tvdb: ep.tvdbId ?? null, anidb: ep.anidbEid ?? null } : undefined,
          };

          if (isSpecialKey) specials.push(item);
          else episodes.push(item);
        }

        episodes.sort((a, b) => a.number - b.number);
        specials.sort((a, b) => a.number - b.number);

        await enrichEpisodesWithTmdbStills(ids.tmdb, episodes, settings, {
          timeoutMs: computeBudgetedTimeout(3_500, req.budgetMs, startedAt),
          cancelToken: req.cancelToken,
        });

        return { animeId, ids, totalRegular: episodes.length, totalSpecials: specials.length, episodes, specials };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },
});
