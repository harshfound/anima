import {
  defineAddon,
  type AiringCountdown,
  type AnimeCard,
  type AnimeCharacter,
  type AnimeFormat,
  type AnimeMeta,
  type AnimeRelation,
  type AnimeSeason,
  type AnimeStatus,
  type AnimeStudio,
  type CatalogBatchRequest,
  type CatalogDescriptor,
  type CatalogPage,
  type CatalogRequest,
  type CatalogSort,
  type DayOfWeek,
  type DiagnosticEvent,
  type MetaRequest,
  type RelationType,
  type ResourceEnvelope,
  type ScheduleEntry,
  type SchedulePage,
  type ScheduleRequest,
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
import { buildCanonicalIds, formatCanonicalId, resolveNamespaceId } from "../../lib/identity";
import { decodeHtmlEntities, isCircuitOpen, recordCircuitFailure, recordCircuitSuccess } from "../../lib/net";

const ADDON_ID = "anilist";
const BAKED_ENDPOINTS = ["https://graphql.anilist.co"] as const;

interface AniListSettings extends Record<string, unknown> {
  endpoint: string;
  titleLanguage: "english" | "romaji" | "native";
  hideAdult: boolean;
  defaultPageSize: number;
  catalogCacheMinutes: number;
  metaCacheMinutes: number;
  timeoutMs: number;
}

const DEFAULT_SETTINGS: AniListSettings = {
  endpoint: "",
  titleLanguage: "english",
  hideAdult: true,
  defaultPageSize: 20,
  catalogCacheMinutes: 15,
  metaCacheMinutes: 60,
  timeoutMs: 8_000,
};

const DAYS_OF_WEEK: readonly DayOfWeek[] = ["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"];

const CATALOGS: CatalogDescriptor[] = [
  { id: "trending", title: "Trending Now", kind: "trending", supportsPagination: true, supportedFacets: ["format", "genre", "sfw"], defaultPageSize: 20 },
  { id: "seasonal", title: "Popular This Season", kind: "seasonal", supportsPagination: true, supportedFacets: ["season", "year", "format", "genre", "sfw"], defaultPageSize: 20 },
  { id: "top_rated", title: "Top Rated All-Time", kind: "top_rated", supportsPagination: true, supportedFacets: ["format", "genre", "year", "sfw"], defaultPageSize: 20 },
  { id: "popular", title: "Most Popular", kind: "popular", supportsPagination: true, supportedFacets: ["format", "genre", "year", "sfw"], defaultPageSize: 20 },
  { id: "upcoming", title: "Upcoming Next Season", kind: "upcoming", supportsPagination: true, supportedFacets: ["season", "year", "format", "sfw"], defaultPageSize: 20 },
  { id: "movies", title: "Top Anime Movies", kind: "movies", supportsPagination: true, supportedFacets: ["genre", "year", "sort", "sfw"], defaultPageSize: 20 },
  { id: "search", title: "Search & Filter", kind: "search", supportsPagination: true, supportedFacets: ["query", "season", "year", "format", "status", "genre", "genres", "sort", "sfw"], defaultPageSize: 20 },
];

const MEDIA_CARD_FRAGMENT = `
fragment MediaCardFields on Media {
  id idMal
  title { romaji english native }
  synonyms
  coverImage { extraLarge large color }
  bannerImage
  description(asHtml: false)
  format status season seasonYear episodes duration averageScore popularity genres isAdult
  nextAiringEpisode { episode airingAt timeUntilAiring }
}
`;

const MEDIA_META_QUERY = `
${MEDIA_CARD_FRAGMENT}
query MediaMeta($id: Int, $idMal: Int) {
  Media(id: $id, idMal: $idMal, type: ANIME) {
    ...MediaCardFields
    descriptionHtml: description(asHtml: true)
    startDate { year month day }
    endDate { year month day }
    countryOfOrigin source siteUrl
    trailer { id site thumbnail }
    tags { name rank isMediaSpoiler }
    studios { edges { isMain node { id name isAnimationStudio } } }
    characters(sort: [ROLE, RELEVANCE], page: 1, perPage: 16) {
      edges {
        role
        node { id name { full native } image { large } }
        voiceActors(language: JAPANESE, sort: RELEVANCE) { name { full } languageV2 image { large } }
      }
    }
    relations {
      edges {
        relationType
        node {
          id idMal type
          title { romaji english native }
          format status seasonYear episodes
          coverImage { large }
        }
      }
    }
    recommendations(sort: RATING_DESC, page: 1, perPage: 10) {
      nodes { mediaRecommendation { ...MediaCardFields } }
    }
  }
}
`;

const FRANCHISE_WALK_QUERY = `
query FranchiseBatch($ids: [Int]) {
  Page(page: 1, perPage: 25) {
    media(id_in: $ids, type: ANIME) {
      id idMal
      title { romaji english native }
      format status seasonYear episodes
      coverImage { large }
      relations {
        edges {
          relationType
          node {
            id idMal type
            title { romaji english native }
            format status seasonYear episodes
            coverImage { large }
          }
        }
      }
    }
  }
}
`;

const FRANCHISE_HOP_TYPES = new Set(["PREQUEL", "SEQUEL", "PARENT", "SIDE_STORY"]);

async function expandFranchiseRelations(
  rootMedia: RawMedia,
  endpoints: string[],
  pref: AniListSettings["titleLanguage"],
  opts: { timeoutMs: number; cancelToken?: string }
): Promise<AnimeRelation[]> {
  const seen = new Set<number>([rootMedia.id]);
  const byId = new Map<number, AnimeRelation>();
  const frontier: number[] = [];

  const absorb = (edges: NonNullable<RawMedia["relations"]>["edges"], isDirectRoot: boolean) => {
    for (const e of edges ?? []) {
      if (!e?.node || e.node.type !== "ANIME") continue;
      if (e.node.id === rootMedia.id) continue;
      const mappedType = mapRelation(e.relationType);
      const isHop = FRANCHISE_HOP_TYPES.has(mappedType);
      if (!isDirectRoot && !isHop) continue;

      if (!byId.has(e.node.id)) {
        const relId = formatCanonicalId("anilist", e.node.id);
        byId.set(e.node.id, {
          id: relId,
          ids: buildCanonicalIds(relId, { anilist: e.node.id, mal: e.node.idMal ?? null }),
          relationType: isDirectRoot ? mappedType : mappedType === "PARENT" ? "SIDE_STORY" : mappedType,
          title: pickTitle(e.node.title, pref),
          format: mapFormat(e.node.format),
          status: mapStatus(e.node.status),
          year: e.node.seasonYear ?? null,
          episodeCount: e.node.episodes ?? null,
          poster: e.node.coverImage?.large ?? null,
        });
      }
      if (isHop && !seen.has(e.node.id) && seen.size + frontier.length < 24) {
        seen.add(e.node.id);
        frontier.push(e.node.id);
      }
    }
  };

  absorb(rootMedia.relations?.edges, true);

  for (let hop = 0; hop < 5 && frontier.length > 0; hop++) {
    if (isCancelled(opts.cancelToken)) break;
    const batch = frontier.splice(0, 12);
    const res = await graphqlRequest<{ Page?: { media?: RawMedia[] } }>(
      endpoints,
      FRANCHISE_WALK_QUERY,
      { ids: batch },
      { timeoutMs: Math.min(opts.timeoutMs, 3_500), cancelToken: opts.cancelToken, stage: "meta", resource: "meta" }
    );
    if (!res.ok) break;
    for (const m of res.data.Page?.media ?? []) {
      absorb(m.relations?.edges, false);
    }
  }

  return [...byId.values()];
}

const SCHEDULE_QUERY = `
${MEDIA_CARD_FRAGMENT}
query AiringSchedule($page: Int, $perPage: Int, $start: Int, $end: Int) {
  Page(page: $page, perPage: $perPage) {
    pageInfo { currentPage hasNextPage }
    airingSchedules(airingAt_greater: $start, airingAt_lesser: $end, sort: TIME) {
      id airingAt timeUntilAiring episode
      media { ...MediaCardFields }
    }
  }
}
`;

interface RawDate { year?: number | null; month?: number | null; day?: number | null; }
interface RawMedia {
  id: number;
  idMal?: number | null;
  title?: { romaji?: string | null; english?: string | null; native?: string | null };
  synonyms?: string[];
  coverImage?: { extraLarge?: string | null; large?: string | null; color?: string | null };
  bannerImage?: string | null;
  description?: string | null;
  descriptionHtml?: string | null;
  format?: string | null;
  status?: string | null;
  season?: string | null;
  seasonYear?: number | null;
  episodes?: number | null;
  duration?: number | null;
  averageScore?: number | null;
  popularity?: number | null;
  genres?: string[];
  isAdult?: boolean;
  countryOfOrigin?: string | null;
  source?: string | null;
  siteUrl?: string | null;
  startDate?: RawDate | null;
  endDate?: RawDate | null;
  trailer?: { id?: string | null; site?: string | null; thumbnail?: string | null } | null;
  nextAiringEpisode?: { episode: number; airingAt: number; timeUntilAiring: number } | null;
  tags?: Array<{ name?: string; rank?: number; isMediaSpoiler?: boolean }>;
  studios?: { edges?: Array<{ isMain?: boolean; node?: { id?: number; name?: string; isAnimationStudio?: boolean } }> };
  characters?: {
    edges?: Array<{
      role?: string;
      node?: { id?: number; name?: { full?: string; native?: string | null }; image?: { large?: string | null } };
      voiceActors?: Array<{ name?: { full?: string }; languageV2?: string; image?: { large?: string | null } }>;
    }>;
  };
  relations?: {
    edges?: Array<{
      relationType?: string;
      node?: {
        id: number;
        idMal?: number | null;
        type?: string;
        title?: { romaji?: string | null; english?: string | null; native?: string | null };
        format?: string | null;
        status?: string | null;
        seasonYear?: number | null;
        episodes?: number | null;
        coverImage?: { large?: string | null };
      };
    }>;
  };
  recommendations?: { nodes?: Array<{ mediaRecommendation?: RawMedia | null }> };
}

function getCurrentSeason(now = new Date()): { season: AnimeSeason; year: number } {
  const m = now.getUTCMonth() + 1;
  const year = now.getUTCFullYear();
  if (m <= 3) return { season: "WINTER", year };
  if (m <= 6) return { season: "SPRING", year };
  if (m <= 9) return { season: "SUMMER", year };
  return { season: "FALL", year };
}

function getNextSeason(now = new Date()): { season: AnimeSeason; year: number } {
  const cur = getCurrentSeason(now);
  const order: AnimeSeason[] = ["WINTER", "SPRING", "SUMMER", "FALL"];
  const idx = order.indexOf(cur.season);
  return idx === 3 ? { season: "WINTER", year: cur.year + 1 } : { season: order[idx + 1]!, year: cur.year };
}

function mapFormat(raw?: string | null): AnimeFormat {
  const s = (raw || "").toUpperCase();
  if (s === "TV" || s === "TV_SHORT" || s === "MOVIE" || s === "OVA" || s === "ONA" || s === "SPECIAL" || s === "MUSIC") {
    return s;
  }
  return "UNKNOWN";
}

function mapStatus(raw?: string | null): AnimeStatus {
  const s = (raw || "").toUpperCase();
  if (s === "RELEASING" || s === "FINISHED" || s === "NOT_YET_RELEASED" || s === "CANCELLED" || s === "HIATUS") {
    return s;
  }
  return "UNKNOWN";
}

function mapSeason(raw?: string | null): AnimeSeason | null {
  const s = (raw || "").toUpperCase();
  return s === "WINTER" || s === "SPRING" || s === "SUMMER" || s === "FALL" ? s : null;
}

function mapRelation(raw?: string | null): RelationType {
  const s = (raw || "").toUpperCase();
  if (
    s === "PREQUEL" || s === "SEQUEL" || s === "PARENT" || s === "SIDE_STORY" ||
    s === "SPIN_OFF" || s === "ALTERNATIVE" || s === "SUMMARY" || s === "CHARACTER" || s === "ADAPTATION"
  ) {
    return s;
  }
  return "OTHER";
}

function mapSort(sort?: CatalogSort): string[] {
  switch (sort) {
    case "TRENDING": return ["TRENDING_DESC", "POPULARITY_DESC"];
    case "SCORE": return ["SCORE_DESC", "POPULARITY_DESC"];
    case "UPDATED": return ["UPDATED_AT_DESC"];
    case "START_DATE": return ["START_DATE_DESC"];
    case "FAVOURITES": return ["FAVOURITES_DESC"];
    default: return ["POPULARITY_DESC"];
  }
}

function stripHtml(raw?: string | null): string | null {
  if (!raw) return null;
  const cleaned = decodeHtmlEntities(
    raw.replace(/<br\s*\/?>/gi, "\n").replace(/<\/?[^>]+>/g, "").replace(/\n{3,}/g, "\n\n").trim()
  );
  return cleaned || null;
}

function pickTitle(
  t: { romaji?: string | null; english?: string | null; native?: string | null } | undefined,
  pref: AniListSettings["titleLanguage"]
): string {
  if (!t) return "Untitled";
  if (pref === "romaji") return t.romaji || t.english || t.native || "Untitled";
  if (pref === "native") return t.native || t.romaji || t.english || "Untitled";
  return t.english || t.romaji || t.native || "Untitled";
}

function formatDate(d?: RawDate | null): string | null {
  if (!d?.year) return null;
  const y = String(d.year).padStart(4, "0");
  if (!d.month) return y;
  const m = String(d.month).padStart(2, "0");
  return d.day ? `${y}-${m}-${String(d.day).padStart(2, "0")}` : `${y}-${m}`;
}

function toCard(media: RawMedia, pref: AniListSettings["titleLanguage"]): AnimeCard {
  const id = formatCanonicalId("anilist", media.id);
  const primary = pickTitle(media.title, pref);
  const nextAiring: AiringCountdown | null = media.nextAiringEpisode
    ? {
        episode: media.nextAiringEpisode.episode,
        airingAtUnix: media.nextAiringEpisode.airingAt,
        timeUntilAiringSeconds: media.nextAiringEpisode.timeUntilAiring,
      }
    : null;

  return {
    id,
    ids: buildCanonicalIds(id, { anilist: media.id, mal: media.idMal ?? null }),
    title: primary,
    titles: {
      primary,
      romaji: media.title?.romaji ?? null,
      english: media.title?.english ?? null,
      native: media.title?.native ?? null,
      synonyms: media.synonyms?.length ? media.synonyms : undefined,
    },
    poster: media.coverImage?.extraLarge || media.coverImage?.large || null,
    banner: media.bannerImage || null,
    accentColor: media.coverImage?.color || null,
    synopsis: stripHtml(media.description),
    format: mapFormat(media.format),
    status: mapStatus(media.status),
    season: mapSeason(media.season),
    year: typeof media.seasonYear === "number" ? media.seasonYear : null,
    episodeCount: typeof media.episodes === "number" ? media.episodes : null,
    durationMinutes: typeof media.duration === "number" ? media.duration : null,
    score: typeof media.averageScore === "number" ? media.averageScore : null,
    popularity: typeof media.popularity === "number" ? media.popularity : null,
    genres: Array.isArray(media.genres) ? media.genres : [],
    isAdult: Boolean(media.isAdult),
    nextAiring,
    sourceAddon: ADDON_ID,
  };
}

function toMeta(media: RawMedia, pref: AniListSettings["titleLanguage"]): AnimeMeta {
  const base = toCard(media, pref);
  const studios: AnimeStudio[] = [];
  for (const e of media.studios?.edges ?? []) {
    if (e?.node?.name) {
      studios.push({ id: e.node.id, name: e.node.name, isAnimationStudio: Boolean(e.node.isAnimationStudio), isMain: Boolean(e.isMain) });
    }
  }

  const characters: AnimeCharacter[] = [];
  for (const e of media.characters?.edges ?? []) {
    if (!e?.node?.name?.full) continue;
    const va = e.voiceActors?.[0];
    characters.push({
      id: e.node.id,
      name: e.node.name.full,
      nativeName: e.node.name.native ?? null,
      role: e.role === "MAIN" ? "MAIN" : e.role === "BACKGROUND" ? "BACKGROUND" : "SUPPORTING",
      image: e.node.image?.large ?? null,
      voiceActor: va?.name?.full
        ? { name: va.name.full, language: va.languageV2 || "Japanese", image: va.image?.large ?? null }
        : null,
    });
  }

  const relations: AnimeRelation[] = [];
  for (const e of media.relations?.edges ?? []) {
    if (!e?.node || e.node.type !== "ANIME") continue;
    const relId = formatCanonicalId("anilist", e.node.id);
    relations.push({
      id: relId,
      ids: buildCanonicalIds(relId, { anilist: e.node.id, mal: e.node.idMal ?? null }),
      relationType: mapRelation(e.relationType),
      title: pickTitle(e.node.title, pref),
      format: mapFormat(e.node.format),
      status: mapStatus(e.node.status),
      year: e.node.seasonYear ?? null,
      episodeCount: e.node.episodes ?? null,
      poster: e.node.coverImage?.large ?? null,
    });
  }

  const recommendations = (media.recommendations?.nodes ?? [])
    .filter((n): n is { mediaRecommendation: RawMedia } => Boolean(n?.mediaRecommendation))
    .map((n) => toCard(n.mediaRecommendation, pref));

  const trailer =
    media.trailer?.id && media.trailer?.site
      ? {
          id: media.trailer.id,
          site: media.trailer.site,
          url:
            media.trailer.site.toLowerCase() === "youtube"
              ? `https://www.youtube.com/watch?v=${media.trailer.id}`
              : `https://www.dailymotion.com/video/${media.trailer.id}`,
          thumbnail: media.trailer.thumbnail ?? null,
        }
      : null;

  return {
    ...base,
    descriptionHtml: media.descriptionHtml ?? null,
    startDate: formatDate(media.startDate),
    endDate: formatDate(media.endDate),
    countryOfOrigin: media.countryOfOrigin ?? null,
    sourceMaterial: media.source ?? null,
    tags: (media.tags ?? [])
      .filter((t) => typeof t?.name === "string")
      .slice(0, 18)
      .map((t) => ({ name: t.name!, rank: t.rank, isSpoiler: Boolean(t.isMediaSpoiler) })),
    studios,
    characters,
    relations,
    recommendations,
    trailer,
    siteUrl: media.siteUrl ?? null,
  };
}

function buildCatalogArgs(
  catalogId: string,
  filter: CatalogRequest["filter"],
  hideAdult: boolean
): { args: string; variables: Record<string, unknown>; varDefs: string[] } {
  const varDefs: string[] = [];
  const argPairs: string[] = ["type: ANIME"];
  const variables: Record<string, unknown> = {};

  if (filter?.sfw ?? hideAdult) argPairs.push("isAdult: false");

  const addVar = (name: string, gqlType: string, value: unknown): void => {
    varDefs.push(`$${name}: ${gqlType}`);
    argPairs.push(`${name}: $${name}`);
    variables[name] = value;
  };

  if (catalogId === "trending") {
    argPairs.push("sort: [TRENDING_DESC, POPULARITY_DESC]");
  } else if (catalogId === "seasonal") {
    const cur = getCurrentSeason();
    addVar("season", "MediaSeason", filter?.season ?? cur.season);
    addVar("seasonYear", "Int", filter?.year ?? cur.year);
    argPairs.push("sort: [POPULARITY_DESC, TRENDING_DESC]");
  } else if (catalogId === "top_rated") {
    argPairs.push("sort: [SCORE_DESC, POPULARITY_DESC]");
  } else if (catalogId === "popular") {
    argPairs.push("sort: [POPULARITY_DESC]");
  } else if (catalogId === "upcoming") {
    const next = getNextSeason();
    addVar("season", "MediaSeason", filter?.season ?? next.season);
    addVar("seasonYear", "Int", filter?.year ?? next.year);
    argPairs.push("status: NOT_YET_RELEASED", "sort: [POPULARITY_DESC]");
  } else if (catalogId === "movies") {
    argPairs.push("format: MOVIE");
    addVar("sort", "[MediaSort]", mapSort(filter?.sort ?? "SCORE"));
  } else {
    if (filter?.query?.trim()) addVar("search", "String", filter.query.trim());
    if (filter?.season) addVar("season", "MediaSeason", filter.season);
    if (filter?.year) addVar("seasonYear", "Int", filter.year);
    if (filter?.status && filter.status !== "UNKNOWN") addVar("status", "MediaStatus", filter.status);
    addVar("sort", "[MediaSort]", mapSort(filter?.sort ?? (filter?.query ? "POPULARITY" : "TRENDING")));
  }

  if (catalogId !== "movies" && filter?.format && filter.format !== "UNKNOWN") {
    addVar("format", "MediaFormat", filter.format);
  }
  if (catalogId !== "seasonal" && catalogId !== "upcoming" && catalogId !== "search" && filter?.year) {
    addVar("seasonYear", "Int", filter.year);
  }

  const genres = filter?.genres?.length ? filter.genres : filter?.genre ? [filter.genre] : undefined;
  if (genres?.length) addVar("genre_in", "[String]", genres);

  return { args: argPairs.join(", "), variables, varDefs };
}

async function graphqlRequest<T>(
  endpoints: string[],
  query: string,
  variables: Record<string, unknown>,
  opts: { timeoutMs: number; cancelToken?: string; stage: DiagnosticEvent["stage"]; resource: string }
): Promise<{ ok: true; data: T } | { ok: false; diagnostic: DiagnosticEvent }> {
  if (isCancelled(opts.cancelToken)) {
    return {
      ok: false,
      diagnostic: makeDiagnostic("CANCELLED", opts.stage, "AniList request cancelled", {
        addonId: ADDON_ID,
        resource: opts.resource,
      }),
    };
  }

  let lastDiag: DiagnosticEvent | null = null;
  for (const endpoint of endpoints) {
    const circuitKey = `anilist:${endpoint}`;
    if (isCircuitOpen(circuitKey)) {
      lastDiag = makeDiagnostic("CIRCUIT_OPEN", opts.stage, `AniList circuit open for ${endpoint}`, {
        addonId: ADDON_ID,
        resource: opts.resource,
        url: endpoint,
        retryable: true,
      });
      continue;
    }

    const res = await httpText(endpoint, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: JSON.stringify({ query, variables }),
      timeoutMs: opts.timeoutMs,
      cancelToken: opts.cancelToken,
    });

    if (!res.ok || !res.body) {
      const classified = classifyHttpFailure(res);
      if (res.status === 429 || res.status >= 500 || res.status === 0) {
        recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
      }
      lastDiag = makeDiagnostic(classified.code, opts.stage, `AniList returned HTTP ${res.status}`, {
        addonId: ADDON_ID,
        resource: opts.resource,
        url: endpoint,
        httpStatus: res.status,
        elapsedMs: res.elapsedMs,
        retryable: classified.retryable,
        hint: classified.hint,
      });
      continue;
    }

    try {
      const parsed = JSON.parse(res.body) as { data?: T; errors?: Array<{ message?: string; status?: number }> };
      if (!parsed.data) {
        const isNotFound = parsed.errors?.some((e) => e.status === 404);
        return {
          ok: false,
          diagnostic: makeDiagnostic(
            isNotFound ? "NOT_FOUND" : "MALFORMED_RESPONSE",
            opts.stage,
            parsed.errors?.[0]?.message || "AniList returned empty data",
            { addonId: ADDON_ID, resource: opts.resource, url: endpoint, httpStatus: parsed.errors?.[0]?.status ?? res.status }
          ),
        };
      }
      recordCircuitSuccess(circuitKey);
      return { ok: true, data: parsed.data };
    } catch {
      lastDiag = makeDiagnostic("MALFORMED_RESPONSE", opts.stage, "AniList returned invalid JSON", {
        addonId: ADDON_ID,
        resource: opts.resource,
        url: endpoint,
      });
    }
  }

  return {
    ok: false,
    diagnostic:
      lastDiag ??
      makeDiagnostic("UPSTREAM_DOWN", opts.stage, "No healthy AniList endpoints available", {
        addonId: ADDON_ID,
        resource: opts.resource,
        retryable: true,
      }),
  };
}

export default defineAddon({
  apiVersion: 1,
  id: ADDON_ID,
  name: "AniList",
  version: "1.2.0",
  resources: ["catalog", "meta", "schedule"],
  idPrefixes: ["anilist:", "mal:"],

  getSettingsSchema(): SettingField[] {
    return [
      {
        key: "titleLanguage",
        label: "Preferred Title Language",
        type: "select",
        default: "english",
        group: "general",
        options: [
          { label: "English", value: "english" },
          { label: "Romaji", value: "romaji" },
          { label: "Native (Japanese)", value: "native" },
        ],
      },
      { key: "hideAdult", label: "SFW Mode (Hide 18+)", type: "toggle", default: true, group: "discovery" },
      { key: "defaultPageSize", label: "Items Per Page", type: "number", default: 20, min: 5, max: 50, group: "discovery" },
      { key: "catalogCacheMinutes", label: "Catalog Cache (min)", type: "number", default: 15, min: 1, max: 120, group: "cache" },
      { key: "metaCacheMinutes", label: "Metadata Cache (min)", type: "number", default: 60, min: 5, max: 720, group: "cache" },
      { key: "endpoint", label: "GraphQL Endpoint Override", type: "text", default: "", group: "network" },
    ];
  },

  getCatalogs(): CatalogDescriptor[] {
    return CATALOGS;
  },

  async getCatalog(req: CatalogRequest): Promise<ResourceEnvelope<CatalogPage>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const endpoints = resolveMirrors("anilist", BAKED_ENDPOINTS, settings.endpoint);
    const page = Math.max(1, req.page ?? 1);
    const perPage = Math.max(1, Math.min(50, req.limit ?? settings.defaultPageSize));
    const catalogDesc = CATALOGS.find((c) => c.id === req.catalogId);
    const diagnostics: DiagnosticEvent[] = [];

    const cacheKey = `anilist:cat:${req.catalogId}:p${page}:l${perPage}:${settings.titleLanguage}:${JSON.stringify(req.filter ?? {})}:${settings.hideAdult ? "sfw" : "all"}`;
    const ttlMs = settings.catalogCacheMinutes * 60_000;

    const { value, cache } = await withSwrCache<CatalogPage>(
      {
        key: cacheKey,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 3,
        allowStale: req.allowStale,
        shouldCache: (p) => p.items.length > 0,
      },
      async () => {
        const built = buildCatalogArgs(req.catalogId, req.filter, settings.hideAdult);
        const varDefStr = ["$page: Int", "$perPage: Int", ...built.varDefs].join(", ");
        const query = `${MEDIA_CARD_FRAGMENT}\nquery CatalogPage(${varDefStr}) { Page(page: $page, perPage: $perPage) { pageInfo { currentPage hasNextPage total } media(${built.args}) { ...MediaCardFields } } }`;

        const res = await graphqlRequest<{
          Page?: { pageInfo?: { currentPage?: number; hasNextPage?: boolean; total?: number }; media?: RawMedia[] };
        }>(endpoints, query, { page, perPage, ...built.variables }, {
          timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
          cancelToken: req.cancelToken,
          stage: "catalog",
          resource: "catalog",
        });

        if (!res.ok) {
          diagnostics.push(res.diagnostic);
          return { catalogId: req.catalogId, title: catalogDesc?.title, items: [], page, hasNextPage: false };
        }

        return {
          catalogId: req.catalogId,
          title: catalogDesc?.title,
          items: (res.data.Page?.media ?? []).map((m) => toCard(m, settings.titleLanguage)),
          page: res.data.Page?.pageInfo?.currentPage ?? page,
          hasNextPage: Boolean(res.data.Page?.pageInfo?.hasNextPage),
          totalEstimate: res.data.Page?.pageInfo?.total,
        };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getCatalogBatch(req: CatalogBatchRequest): Promise<ResourceEnvelope<Record<string, CatalogPage>>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const endpoints = resolveMirrors("anilist", BAKED_ENDPOINTS, settings.endpoint);
    const catalogIds = (req.catalogIds || []).filter((id) => id !== "search").slice(0, 6);
    const perPage = Math.max(1, Math.min(30, req.limit ?? 15));
    const diagnostics: DiagnosticEvent[] = [];

    if (catalogIds.length === 0) return createEnvelope({}, { startedAtMs: startedAt, diagnostics });

    const cacheKey = `anilist:batch:${catalogIds.join(",")}:l${perPage}:${settings.titleLanguage}:${settings.hideAdult ? "sfw" : "all"}`;
    const ttlMs = settings.catalogCacheMinutes * 60_000;

    const { value, cache } = await withSwrCache<Record<string, CatalogPage>>(
      {
        key: cacheKey,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 3,
        allowStale: req.allowStale,
        shouldCache: (map) => Object.values(map).some((p) => p.items.length > 0),
      },
      async () => {
        const cur = getCurrentSeason();
        const next = getNextSeason();
        const sfwClause = (req.filter?.sfw ?? settings.hideAdult) ? ", isAdult: false" : "";
        const sections = catalogIds.map((cid, idx) => {
          let clause = `type: ANIME${sfwClause}, sort: [TRENDING_DESC, POPULARITY_DESC]`;
          if (cid === "seasonal") clause = `type: ANIME${sfwClause}, season: ${cur.season}, seasonYear: ${cur.year}, sort: [POPULARITY_DESC, TRENDING_DESC]`;
          else if (cid === "top_rated") clause = `type: ANIME${sfwClause}, sort: [SCORE_DESC, POPULARITY_DESC]`;
          else if (cid === "popular") clause = `type: ANIME${sfwClause}, sort: [POPULARITY_DESC]`;
          else if (cid === "upcoming") clause = `type: ANIME${sfwClause}, season: ${next.season}, seasonYear: ${next.year}, status: NOT_YET_RELEASED, sort: [POPULARITY_DESC]`;
          else if (cid === "movies") clause = `type: ANIME${sfwClause}, format: MOVIE, sort: [SCORE_DESC, POPULARITY_DESC]`;
          return `c${idx}: Page(page: 1, perPage: ${perPage}) { pageInfo { hasNextPage total } media(${clause}) { ...MediaCardFields } }`;
        });

        const res = await graphqlRequest<Record<string, { pageInfo?: { hasNextPage?: boolean; total?: number }; media?: RawMedia[] }>>(
          endpoints,
          `${MEDIA_CARD_FRAGMENT}\nquery HomeBatch {\n${sections.join("\n")}\n}`,
          {},
          {
            timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
            cancelToken: req.cancelToken,
            stage: "catalog",
            resource: "catalog",
          }
        );

        const out: Record<string, CatalogPage> = {};
        if (!res.ok) {
          diagnostics.push(res.diagnostic);
          for (const cid of catalogIds) {
            out[cid] = { catalogId: cid, title: CATALOGS.find((c) => c.id === cid)?.title, items: [], page: 1, hasNextPage: false };
          }
          return out;
        }

        catalogIds.forEach((cid, idx) => {
          const block = res.data[`c${idx}`];
          out[cid] = {
            catalogId: cid,
            title: CATALOGS.find((c) => c.id === cid)?.title,
            items: (block?.media ?? []).map((m) => toCard(m, settings.titleLanguage)),
            page: 1,
            hasNextPage: Boolean(block?.pageInfo?.hasNextPage),
            totalEstimate: block?.pageInfo?.total,
          };
        });
        return out;
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getSchedule(req: ScheduleRequest): Promise<ResourceEnvelope<SchedulePage>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const endpoints = resolveMirrors("anilist", BAKED_ENDPOINTS, settings.endpoint);
    const nowUnix = Math.floor(Date.now() / 1000);
    const startUnix = req.startUnix ?? nowUnix - (nowUnix % 86_400);
    const endUnix = req.endUnix ?? startUnix + 7 * 86_400;
    const requestedPage = Math.max(1, req.page ?? 1);
    const perPage = Math.max(1, Math.min(50, req.limit ?? 50));
    const sfw = req.sfw ?? settings.hideAdult;
    const diagnostics: DiagnosticEvent[] = [];

    const windowSpanHours = Math.max(1, Math.round((endUnix - startUnix) / 3600));
    const cacheKey = `anilist:sched:v2:${Math.floor(startUnix / 3600)}:${Math.floor(endUnix / 3600)}:p${requestedPage}:l${perPage}:${sfw ? "sfw" : "all"}:${settings.titleLanguage}`;
    const emptyByDay = (): Record<DayOfWeek, ScheduleEntry[]> => ({ SUN: [], MON: [], TUE: [], WED: [], THU: [], FRI: [], SAT: [] });

    const { value, cache } = await withSwrCache<SchedulePage>(
      {
        key: cacheKey,
        ttlMs: 10 * 60_000,
        staleWhileRevalidateMs: 30 * 60_000,
        allowStale: req.allowStale,
        shouldCache: (p) => p.entries.length > 0,
      },
      async () => {
        const byDay = emptyByDay();
        const entries: ScheduleEntry[] = [];
        const seenScheduleIds = new Set<string>();
        // When querying a multi-day window starting from page 1, automatically walk all pages
        // (up to 6 pages = 300 entries) so days later in the week are never left empty.
        const maxPages = requestedPage === 1 && windowSpanHours > 36 ? 6 : 1;
        let currentPage = requestedPage;
        let lastHasNextPage = false;

        for (let step = 0; step < maxPages; step++) {
          if (isCancelled(req.cancelToken)) break;
          if (step > 0 && Date.now() - startedAt > 6_500) break;

          const res = await graphqlRequest<{
            Page?: {
              pageInfo?: { currentPage?: number; hasNextPage?: boolean };
              airingSchedules?: Array<{ id: number; airingAt: number; timeUntilAiring: number; episode: number; media?: RawMedia | null }>;
            };
          }>(endpoints, SCHEDULE_QUERY, { page: currentPage, perPage, start: startUnix, end: endUnix }, {
            timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
            cancelToken: req.cancelToken,
            stage: "schedule",
            resource: "schedule",
          });

          if (!res.ok) {
            diagnostics.push(res.diagnostic);
            break;
          }

          const rawItems = res.data.Page?.airingSchedules ?? [];
          for (const item of rawItems) {
            if (!item?.media || (sfw && item.media.isAdult)) continue;
            const scheduleId = `anilist:sched:${item.id}`;
            if (seenScheduleIds.has(scheduleId)) continue;
            seenScheduleIds.add(scheduleId);

            const date = new Date(item.airingAt * 1000);
            const dayOfWeek = DAYS_OF_WEEK[date.getUTCDay()] ?? "MON";
            const entry: ScheduleEntry = {
              scheduleId,
              airingAtUnix: item.airingAt,
              airingAtIso: date.toISOString(),
              dayOfWeek,
              episode: item.episode,
              timeUntilAiringSeconds: item.timeUntilAiring,
              anime: toCard(item.media, settings.titleLanguage),
            };
            entries.push(entry);
            byDay[dayOfWeek].push(entry);
          }

          lastHasNextPage = Boolean(res.data.Page?.pageInfo?.hasNextPage);
          if (!lastHasNextPage || rawItems.length === 0) break;
          currentPage += 1;
        }

        return {
          startUnix,
          endUnix,
          page: requestedPage,
          hasNextPage: lastHasNextPage,
          entries,
          byDay,
        };
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },

  async getMeta(req: MetaRequest): Promise<ResourceEnvelope<AnimeMeta | null>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const endpoints = resolveMirrors("anilist", BAKED_ENDPOINTS, settings.endpoint);
    const diagnostics: DiagnosticEvent[] = [];

    const anilistId = resolveNamespaceId(req.id, req.ids, "anilist");
    const malId = resolveNamespaceId(req.id, req.ids, "mal");
    if (typeof anilistId !== "number" && typeof malId !== "number") {
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "meta", `AniList meta requires an "anilist:" or "mal:" ID (got "${req.id}")`, {
          addonId: ADDON_ID,
          resource: "meta",
          hint: "Reconcile cross-IDs via anizip first.",
        })
      );
      return createEnvelope(null, { startedAtMs: startedAt, diagnostics });
    }

    const cacheKey = `anilist:meta:v2:${typeof anilistId === "number" ? `al:${anilistId}` : `mal:${malId}`}:${settings.titleLanguage}`;
    const ttlMs = settings.metaCacheMinutes * 60_000;

    const { value, cache } = await withSwrCache<AnimeMeta | null>(
      {
        key: cacheKey,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 6,
        allowStale: req.allowStale,
        shouldCache: (m) => m !== null,
      },
      async () => {
        const variables: Record<string, unknown> =
          typeof anilistId === "number" ? { id: anilistId } : { idMal: malId };
        const res = await graphqlRequest<{ Media?: RawMedia | null }>(endpoints, MEDIA_META_QUERY, variables, {
          timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
          cancelToken: req.cancelToken,
          stage: "meta",
          resource: "meta",
        });

        if (!res.ok) {
          diagnostics.push(res.diagnostic);
          return null;
        }
        if (!res.data.Media) {
          diagnostics.push(makeDiagnostic("NOT_FOUND", "meta", `AniList returned no anime for ${req.id}`, { addonId: ADDON_ID, resource: "meta" }));
          return null;
        }
        const meta = toMeta(res.data.Media, settings.titleLanguage);
        const expandedRelations = await expandFranchiseRelations(res.data.Media, endpoints, settings.titleLanguage, {
          timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
          cancelToken: req.cancelToken,
        });
        return expandedRelations.length > (meta.relations?.length ?? 0)
          ? { ...meta, relations: expandedRelations }
          : meta;
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },
});
