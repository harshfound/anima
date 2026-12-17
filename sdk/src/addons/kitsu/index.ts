import {
  defineAddon,
  type AnimeCard,
  type AnimeFormat,
  type AnimeMeta,
  type AnimeSeason,
  type AnimeStatus,
  type CatalogDescriptor,
  type CatalogPage,
  type CatalogRequest,
  type DiagnosticEvent,
  type EpisodeGuide,
  type EpisodeMeta,
  type EpisodesRequest,
  type MetaRequest,
  type ResourceEnvelope,
  type SettingField,
} from "../../../sdk";
import { createEnvelope, makeDiagnostic } from "../../lib/envelope";
import {
  classifyHttpFailure,
  computeBudgetedTimeout,
  httpText,
  isCancelled,
  readSettings,
  resolveMirrors,
  withSwrCache,
} from "../../lib/host";
import { buildCanonicalIds, formatCanonicalId, makeEpisodeId, resolveNamespaceId } from "../../lib/identity";
import { buildQuery, isCircuitOpen, recordCircuitFailure, recordCircuitSuccess } from "../../lib/net";

const ADDON_ID = "kitsu";
const BAKED_ORIGINS = ["https://kitsu.io/api/edge", "https://kitsu.app/api/edge"] as const;

interface KitsuSettings extends Record<string, unknown> {
  baseUrl: string;
  titleLanguage: "english" | "romaji" | "canonical";
  hideAdult: boolean;
  defaultPageSize: number;
  timeoutMs: number;
}

const DEFAULT_SETTINGS: KitsuSettings = {
  baseUrl: "",
  titleLanguage: "canonical",
  hideAdult: true,
  defaultPageSize: 20,
  timeoutMs: 8_000,
};

const CATALOGS: CatalogDescriptor[] = [
  { id: "trending", title: "Kitsu Trending", kind: "trending", supportsPagination: false, defaultPageSize: 20 },
  { id: "popular", title: "Kitsu Most Popular", kind: "popular", supportsPagination: true, supportedFacets: ["format", "status", "year", "season", "genre"], defaultPageSize: 20 },
  { id: "top_rated", title: "Kitsu Highest Rated", kind: "top_rated", supportsPagination: true, supportedFacets: ["format", "status", "year", "genre"], defaultPageSize: 20 },
  { id: "search", title: "Kitsu Search", kind: "search", supportsPagination: true, supportedFacets: ["query", "format", "status", "year", "season", "genre", "sort"], defaultPageSize: 20 },
];

interface RawKitsuAnime {
  id: string;
  attributes?: {
    canonicalTitle?: string;
    titles?: { en?: string; en_jp?: string; ja_jp?: string };
    abbreviatedTitles?: string[];
    synopsis?: string;
    subtype?: string;
    status?: string;
    startDate?: string;
    endDate?: string;
    episodeCount?: number | null;
    episodeLength?: number | null;
    averageRating?: string | null;
    userCount?: number | null;
    nsfw?: boolean;
    youtubeVideoId?: string | null;
    posterImage?: { large?: string; original?: string; medium?: string };
    coverImage?: { large?: string; original?: string };
  };
}

interface RawKitsuEpisode {
  id: string;
  attributes?: {
    canonicalTitle?: string;
    titles?: { en_us?: string; en_jp?: string; ja_jp?: string };
    synopsis?: string;
    seasonNumber?: number | null;
    number?: number | null;
    relativeNumber?: number | null;
    airdate?: string | null;
    length?: number | null;
    thumbnail?: { original?: string; large?: string };
  };
}

function mapFormat(subtype?: string): AnimeFormat {
  const s = (subtype || "").toLowerCase();
  if (s === "tv") return "TV";
  if (s === "movie") return "MOVIE";
  if (s === "ova") return "OVA";
  if (s === "ona") return "ONA";
  if (s === "special") return "SPECIAL";
  if (s === "music") return "MUSIC";
  return "UNKNOWN";
}

function mapStatus(status?: string): AnimeStatus {
  const s = (status || "").toLowerCase();
  if (s === "current") return "RELEASING";
  if (s === "finished") return "FINISHED";
  if (s === "upcoming" || s === "tba" || s === "unreleased") return "NOT_YET_RELEASED";
  return "UNKNOWN";
}

function seasonFromIso(iso?: string | null): AnimeSeason | null {
  if (!iso || iso.length < 7) return null;
  const m = Number.parseInt(iso.slice(5, 7), 10);
  if (!Number.isFinite(m)) return null;
  return m <= 3 ? "WINTER" : m <= 6 ? "SPRING" : m <= 9 ? "SUMMER" : "FALL";
}

function yearFromIso(iso?: string | null): number | null {
  if (!iso || iso.length < 4) return null;
  const y = Number.parseInt(iso.slice(0, 4), 10);
  return Number.isFinite(y) ? y : null;
}

function toCard(raw: RawKitsuAnime, pref: KitsuSettings["titleLanguage"]): AnimeCard {
  const a = raw.attributes ?? {};
  const numId = Number.parseInt(raw.id, 10);
  const id = formatCanonicalId("kitsu", raw.id);
  const en = a.titles?.en || null;
  const romaji = a.titles?.en_jp || null;
  const native = a.titles?.ja_jp || null;
  const primary =
    pref === "english"
      ? en || a.canonicalTitle || romaji || "Untitled"
      : pref === "romaji"
        ? romaji || a.canonicalTitle || en || "Untitled"
        : a.canonicalTitle || en || romaji || "Untitled";
  const ratingNum = a.averageRating ? Number.parseFloat(a.averageRating) : Number.NaN;

  return {
    id,
    ids: buildCanonicalIds(id, { kitsu: Number.isFinite(numId) ? numId : null }),
    title: primary,
    titles: { primary, english: en, romaji, native, synonyms: a.abbreviatedTitles },
    poster: a.posterImage?.large || a.posterImage?.original || a.posterImage?.medium || null,
    banner: a.coverImage?.large || a.coverImage?.original || null,
    synopsis: a.synopsis?.trim() || null,
    format: mapFormat(a.subtype),
    status: mapStatus(a.status),
    season: seasonFromIso(a.startDate),
    year: yearFromIso(a.startDate),
    episodeCount: typeof a.episodeCount === "number" ? a.episodeCount : null,
    durationMinutes: typeof a.episodeLength === "number" ? a.episodeLength : null,
    score: Number.isFinite(ratingNum) ? Math.round(ratingNum) : null,
    popularity: typeof a.userCount === "number" ? a.userCount : null,
    isAdult: Boolean(a.nsfw),
    sourceAddon: ADDON_ID,
  };
}

async function kitsuGet<T>(
  origins: string[],
  path: string,
  opts: { timeoutMs: number; cancelToken?: string; stage: DiagnosticEvent["stage"]; resource: string }
): Promise<{ ok: true; data: T } | { ok: false; diagnostic: DiagnosticEvent }> {
  if (isCancelled(opts.cancelToken)) {
    return {
      ok: false,
      diagnostic: makeDiagnostic("CANCELLED", opts.stage, "Kitsu request cancelled", {
        addonId: ADDON_ID,
        resource: opts.resource,
      }),
    };
  }

  let lastDiag: DiagnosticEvent | null = null;
  for (const origin of origins) {
    const circuitKey = `kitsu:${origin}`;
    if (isCircuitOpen(circuitKey)) continue;
    const url = `${origin}${path}`;
    const res = await httpText(url, {
      headers: { Accept: "application/vnd.api+json", "Content-Type": "application/vnd.api+json" },
      timeoutMs: opts.timeoutMs,
      cancelToken: opts.cancelToken,
    });

    if (!res.ok || !res.body) {
      const classified = classifyHttpFailure(res);
      if (res.status === 429 || res.status >= 500 || res.status === 0) {
        recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
      }
      lastDiag = makeDiagnostic(classified.code, opts.stage, `Kitsu API returned HTTP ${res.status}`, {
        addonId: ADDON_ID,
        resource: opts.resource,
        url,
        httpStatus: res.status,
        elapsedMs: res.elapsedMs,
        retryable: classified.retryable,
        hint: classified.hint,
      });
      if (classified.retryable || res.status === 0 || res.status >= 500) continue;
      return { ok: false, diagnostic: lastDiag };
    }

    try {
      recordCircuitSuccess(circuitKey);
      return { ok: true, data: JSON.parse(res.body) as T };
    } catch {
      lastDiag = makeDiagnostic("MALFORMED_RESPONSE", opts.stage, "Kitsu API returned invalid JSON", {
        addonId: ADDON_ID,
        resource: opts.resource,
        url,
      });
    }
  }

  return {
    ok: false,
    diagnostic:
      lastDiag ??
      makeDiagnostic("UPSTREAM_DOWN", opts.stage, "All Kitsu mirrors unavailable", {
        addonId: ADDON_ID,
        resource: opts.resource,
        retryable: true,
      }),
  };
}

export default defineAddon({
  apiVersion: 1,
  id: ADDON_ID,
  name: "Kitsu",
  version: "1.1.0",
  resources: ["catalog", "meta", "episodes"],
  idPrefixes: ["kitsu:"],

  getSettingsSchema(): SettingField[] {
    return [
      {
        key: "titleLanguage",
        label: "Preferred Title Style",
        type: "select",
        default: "canonical",
        group: "general",
        options: [
          { label: "Kitsu Canonical", value: "canonical" },
          { label: "English", value: "english" },
          { label: "Romaji", value: "romaji" },
        ],
      },
      { key: "hideAdult", label: "SFW Mode (Hide NSFW)", type: "toggle", default: true, group: "discovery" },
      { key: "defaultPageSize", label: "Items Per Page", type: "number", default: 20, min: 5, max: 20, group: "discovery" },
      { key: "baseUrl", label: "API Base URL Override", type: "text", default: "", group: "network" },
    ];
  },

  getCatalogs(): CatalogDescriptor[] {
    return CATALOGS;
  },

  async getCatalog(req: CatalogRequest): Promise<ResourceEnvelope<CatalogPage>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const origins = resolveMirrors("kitsu", BAKED_ORIGINS, settings.baseUrl);
    const page = Math.max(1, req.page ?? 1);
    const limit = Math.max(1, Math.min(20, req.limit ?? settings.defaultPageSize));
    const offset = (page - 1) * limit;
    const sfw = req.filter?.sfw ?? settings.hideAdult;
    const catalogDesc = CATALOGS.find((c) => c.id === req.catalogId);
    const diagnostics: DiagnosticEvent[] = [];

    const cacheKey = `kitsu:cat:${req.catalogId}:p${page}:l${limit}:${settings.titleLanguage}:${JSON.stringify(req.filter ?? {})}:${sfw ? "sfw" : "all"}`;
    const { value, cache } = await withSwrCache<CatalogPage>(
      {
        key: cacheKey,
        ttlMs: 15 * 60_000,
        staleWhileRevalidateMs: 45 * 60_000,
        allowStale: req.allowStale,
        shouldCache: (p) => p.items.length > 0,
      },
      async () => {
        let path = "";
        if (req.catalogId === "trending") {
          path = `/trending/anime?limit=${limit}`;
        } else {
          const params: Record<string, string | number | undefined> = { "page[limit]": limit, "page[offset]": offset };
          if (req.catalogId === "top_rated" || req.filter?.sort === "SCORE") params["sort"] = "-averageRating";
          else if (req.filter?.sort === "START_DATE") params["sort"] = "-startDate";
          else if (req.catalogId === "popular" || !req.filter?.query) params["sort"] = "popularityRank";

          if (req.filter?.query?.trim()) params["filter[text]"] = req.filter.query.trim();
          if (req.filter?.year) params["filter[seasonYear]"] = req.filter.year;
          if (req.filter?.season) params["filter[season]"] = req.filter.season.toLowerCase();
          if (req.filter?.genre) params["filter[categories]"] = req.filter.genre.toLowerCase();
          if (req.filter?.format && req.filter.format !== "UNKNOWN") params["filter[subtype]"] = req.filter.format.toLowerCase();
          if (req.filter?.status === "RELEASING") params["filter[status]"] = "current";
          else if (req.filter?.status === "FINISHED") params["filter[status]"] = "finished";
          else if (req.filter?.status === "NOT_YET_RELEASED") params["filter[status]"] = "upcoming";

          path = `/anime?${buildQuery(params)}`;
        }

        const res = await kitsuGet<{ data?: RawKitsuAnime[]; links?: { next?: string }; meta?: { count?: number } }>(
          origins,
          path,
          {
            timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
            cancelToken: req.cancelToken,
            stage: "catalog",
            resource: "catalog",
          }
        );

        if (!res.ok) {
          diagnostics.push(res.diagnostic);
          return { catalogId: req.catalogId, title: catalogDesc?.title, items: [], page, hasNextPage: false };
        }

        const items = (res.data.data ?? [])
          .map((item) => toCard(item, settings.titleLanguage))
          .filter((card) => (!sfw ? true : !card.isAdult));

        return {
          catalogId: req.catalogId,
          title: catalogDesc?.title,
          items,
          page,
          hasNextPage: Boolean(res.data.links?.next),
          totalEstimate: res.data.meta?.count,
        };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getMeta(req: MetaRequest): Promise<ResourceEnvelope<AnimeMeta | null>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const origins = resolveMirrors("kitsu", BAKED_ORIGINS, settings.baseUrl);
    const diagnostics: DiagnosticEvent[] = [];

    const kitsuId = resolveNamespaceId(req.id, req.ids, "kitsu");
    if (typeof kitsuId !== "number") {
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "meta", `Kitsu meta requires a "kitsu:" ID (got "${req.id}")`, {
          addonId: ADDON_ID,
          resource: "meta",
        })
      );
      return createEnvelope(null, { startedAtMs: startedAt, diagnostics });
    }

    const { value, cache } = await withSwrCache<AnimeMeta | null>(
      {
        key: `kitsu:meta:${kitsuId}:${settings.titleLanguage}`,
        ttlMs: 60 * 60_000,
        staleWhileRevalidateMs: 6 * 60 * 60_000,
        allowStale: req.allowStale,
        shouldCache: (m) => m !== null,
      },
      async () => {
        const res = await kitsuGet<{
          data?: RawKitsuAnime;
          included?: Array<{ type?: string; attributes?: { title?: string } }>;
        }>(origins, `/anime/${kitsuId}?include=categories`, {
          timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
          cancelToken: req.cancelToken,
          stage: "meta",
          resource: "meta",
        });

        if (!res.ok || !res.data.data) {
          if (!res.ok) diagnostics.push(res.diagnostic);
          return null;
        }

        const raw = res.data.data;
        const card = toCard(raw, settings.titleLanguage);
        const genres = (res.data.included ?? [])
          .filter((i) => i.type === "categories" && i.attributes?.title)
          .map((i) => i.attributes!.title!);
        const ytId = raw.attributes?.youtubeVideoId;

        return {
          ...card,
          genres,
          startDate: raw.attributes?.startDate ?? null,
          endDate: raw.attributes?.endDate ?? null,
          trailer: ytId ? { id: ytId, site: "youtube", url: `https://www.youtube.com/watch?v=${ytId}` } : null,
          siteUrl: `https://kitsu.app/anime/${kitsuId}`,
        };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getEpisodes(req: EpisodesRequest): Promise<ResourceEnvelope<EpisodeGuide>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const origins = resolveMirrors("kitsu", BAKED_ORIGINS, settings.baseUrl);
    const diagnostics: DiagnosticEvent[] = [];
    const kitsuId = resolveNamespaceId(req.id, req.ids, "kitsu");
    const animeId = typeof kitsuId === "number" ? formatCanonicalId("kitsu", kitsuId) : req.id;
    const ids = buildCanonicalIds(animeId, { ...(req.ids ?? {}), kitsu: typeof kitsuId === "number" ? kitsuId : null });

    if (typeof kitsuId !== "number") {
      diagnostics.push(makeDiagnostic("ID_UNMAPPED", "episodes", `Kitsu episodes require "kitsu:" ID (got "${req.id}")`, { addonId: ADDON_ID, resource: "episodes" }));
      return createEnvelope({ animeId, ids, totalRegular: 0, totalSpecials: 0, episodes: [], specials: [] }, { startedAtMs: startedAt, diagnostics });
    }

    const { value, cache } = await withSwrCache<EpisodeGuide>(
      {
        key: `kitsu:eps:${kitsuId}`,
        ttlMs: 4 * 60 * 60_000,
        staleWhileRevalidateMs: 24 * 60 * 60_000,
        allowStale: req.allowStale,
        shouldCache: (r) => r.episodes.length > 0,
      },
      async () => {
        const res = await kitsuGet<{ data?: RawKitsuEpisode[] }>(
          origins,
          `/anime/${kitsuId}/episodes?page[limit]=20&page[offset]=0&sort=number`,
          {
            timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
            cancelToken: req.cancelToken,
            stage: "episodes",
            resource: "episodes",
          }
        );

        if (!res.ok) {
          diagnostics.push(res.diagnostic);
          return { animeId, ids, totalRegular: 0, totalSpecials: 0, episodes: [], specials: [] };
        }

        const episodes: EpisodeMeta[] = [];
        for (const ep of res.data.data ?? []) {
          const a = ep.attributes;
          const num = a?.number ?? a?.relativeNumber;
          if (typeof num !== "number" || !Number.isFinite(num)) continue;
          episodes.push({
            id: makeEpisodeId(animeId, num, "regular"),
            number: num,
            absoluteNumber: num,
            seasonNumber: a?.seasonNumber ?? null,
            seasonEpisodeNumber: a?.relativeNumber ?? num,
            kind: "regular",
            title: a?.canonicalTitle || a?.titles?.en_us || a?.titles?.en_jp || null,
            synopsis: a?.synopsis?.trim() || null,
            thumbnail: a?.thumbnail?.original || a?.thumbnail?.large || null,
            airDate: a?.airdate ?? null,
            durationSeconds: typeof a?.length === "number" && a.length > 0 ? a.length * 60 : null,
            externalIds: { kitsu: Number.parseInt(ep.id, 10) || null },
          });
        }
        episodes.sort((a, b) => a.number - b.number);
        return { animeId, ids, totalRegular: episodes.length, totalSpecials: 0, episodes, specials: [] };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },
});
