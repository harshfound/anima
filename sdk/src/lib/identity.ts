/**
 * Canonical Identity Graph + Anime-Aware Disambiguation Engine
 *
 * Solves the hardest seam in composable anime platforms:
 *   1. Deterministic cross-ID reconciliation (anilist <-> mal <-> kitsu <-> tmdb <-> tvdb <-> imdb <-> anidb)
 *   2. Season vs. Cour vs. Part vs. Final Season vs. Movie vs. OVA/Special title matching
 *   3. Seasonal vs. Absolute episode coordinate lookup
 */

import type {
  AnimeCard,
  AnimeFormat,
  AnimeIdentity,
  CanonicalId,
  CanonicalIds,
  EpisodeKind,
  EpisodeRef,
} from "../../sdk";

export interface ParsedCanonicalId {
  namespace: string;
  value: string;
  numericValue: number | null;
  raw: CanonicalId;
}

export function formatCanonicalId(namespace: string, value: string | number): CanonicalId {
  return `${namespace.trim().toLowerCase()}:${String(value).trim()}` as CanonicalId;
}

export function parseCanonicalId(raw: string | null | undefined): ParsedCanonicalId | null {
  const trimmed = String(raw || "").trim();
  const idx = trimmed.indexOf(":");
  if (idx <= 0 || idx === trimmed.length - 1) return null;
  const namespace = trimmed.slice(0, idx).toLowerCase();
  const value = trimmed.slice(idx + 1).trim();
  if (!namespace || !value) return null;
  const parsedNum = /^\d+$/.test(value) ? Number.parseInt(value, 10) : Number.NaN;
  return {
    namespace,
    value,
    numericValue: Number.isFinite(parsedNum) ? parsedNum : null,
    raw: `${namespace}:${value}` as CanonicalId,
  };
}

export function matchesIdPrefix(id: string, prefixes: readonly string[]): boolean {
  if (!id || !Array.isArray(prefixes) || prefixes.length === 0) return false;
  const lower = id.toLowerCase();
  return prefixes.some((p) => p === "*" || lower.startsWith(p.toLowerCase()));
}

export function buildCanonicalIds(
  primary: CanonicalId,
  fields: Omit<Partial<CanonicalIds>, "primary"> = {}
): CanonicalIds {
  const parsed = parseCanonicalId(primary);
  const out: CanonicalIds = {
    primary,
    anilist: fields.anilist ?? null,
    mal: fields.mal ?? null,
    kitsu: fields.kitsu ?? null,
    tmdb: fields.tmdb ?? null,
    tvdb: fields.tvdb ?? null,
    imdb: fields.imdb ?? null,
    anidb: fields.anidb ?? null,
    livechart: fields.livechart ?? null,
    animeplanet: fields.animeplanet ?? null,
    custom: fields.custom ? { ...fields.custom } : undefined,
  };

  if (parsed) {
    if (parsed.namespace === "anilist" && parsed.numericValue && !out.anilist) out.anilist = parsed.numericValue;
    else if (parsed.namespace === "mal" && parsed.numericValue && !out.mal) out.mal = parsed.numericValue;
    else if (parsed.namespace === "kitsu" && parsed.numericValue && !out.kitsu) out.kitsu = parsed.numericValue;
    else if (parsed.namespace === "tmdb" && parsed.numericValue && !out.tmdb) out.tmdb = parsed.numericValue;
    else if (parsed.namespace === "tvdb" && parsed.numericValue && !out.tvdb) out.tvdb = parsed.numericValue;
    else if (parsed.namespace === "anidb" && parsed.numericValue && !out.anidb) out.anidb = parsed.numericValue;
    else if (parsed.namespace === "livechart" && parsed.numericValue && !out.livechart) out.livechart = parsed.numericValue;
    else if (parsed.namespace === "imdb" && !out.imdb) out.imdb = parsed.value;
    else if (parsed.namespace === "animeplanet" && !out.animeplanet) out.animeplanet = parsed.value;
  }

  return out;
}

export function mergeCanonicalIds(
  base: Partial<CanonicalIds> | undefined,
  patch: Partial<CanonicalIds> | undefined
): CanonicalIds {
  const primary: CanonicalId =
    base?.primary ||
    patch?.primary ||
    (patch?.anilist ? formatCanonicalId("anilist", patch.anilist) : null) ||
    (base?.anilist ? formatCanonicalId("anilist", base.anilist) : null) ||
    (patch?.mal ? formatCanonicalId("mal", patch.mal) : null) ||
    (patch?.kitsu ? formatCanonicalId("kitsu", patch.kitsu) : null) ||
    ("unknown:0" as CanonicalId);

  const custom: Record<string, string> = {
    ...(base?.custom ?? {}),
    ...(patch?.custom ?? {}),
  };

  return buildCanonicalIds(primary, {
    anilist: base?.anilist ?? patch?.anilist ?? null,
    mal: base?.mal ?? patch?.mal ?? null,
    kitsu: base?.kitsu ?? patch?.kitsu ?? null,
    tmdb: base?.tmdb ?? patch?.tmdb ?? null,
    tvdb: base?.tvdb ?? patch?.tvdb ?? null,
    imdb: base?.imdb ?? patch?.imdb ?? null,
    anidb: base?.anidb ?? patch?.anidb ?? null,
    livechart: base?.livechart ?? patch?.livechart ?? null,
    animeplanet: base?.animeplanet ?? patch?.animeplanet ?? null,
    custom: Object.keys(custom).length > 0 ? custom : undefined,
  });
}

export function resolveNamespaceId(
  id: CanonicalId | undefined,
  ids: Partial<CanonicalIds> | undefined,
  namespace: "anilist" | "mal" | "kitsu" | "tmdb" | "tvdb" | "anidb" | "livechart" | "imdb" | "animeplanet"
): string | number | null {
  if (ids) {
    const val = ids[namespace];
    if (val !== undefined && val !== null && val !== "") return val;
  }
  const parsed = parseCanonicalId(id);
  if (parsed && parsed.namespace === namespace) {
    return namespace === "imdb" || namespace === "animeplanet" ? parsed.value : parsed.numericValue;
  }
  return null;
}

export function makeEpisodeId(
  animeId: CanonicalId,
  number: number,
  kind: EpisodeKind = "regular"
): string {
  const tag = kind === "regular" ? "ep" : kind === "movie" ? "mv" : "sp";
  return `${animeId}:${tag}:${number}`;
}

export function cardToIdentity(card: AnimeCard): AnimeIdentity {
  return {
    id: card.id,
    ids: card.ids,
    title: card.title,
    titles: card.titles,
    format: card.format,
    year: card.year,
    season: card.season,
    episodeCount: card.episodeCount,
  };
}

// ── Anime-Aware Title & Metadata Disambiguation ──────────────────────────────

const ROMAN_MAP: Readonly<Record<string, string>> = {
  ii: "2",
  iii: "3",
  iv: "4",
  v: "5",
  vi: "6",
  vii: "7",
  viii: "8",
  ix: "9",
  x: "10",
};

const STOP_WORDS = new Set(["the", "a", "an", "of", "to", "in", "on", "no", "wa", "wo", "ga"]);

export interface TitleTraits {
  normalized: string;
  tokens: string[];
  season: number | null;
  part: number | null;
  isFinalSeason: boolean;
  isMovie: boolean;
  isOva: boolean;
  isSpecial: boolean;
}

export interface MatchCandidate {
  id: string;
  title: string;
  titles?: {
    primary?: string;
    romaji?: string | null;
    english?: string | null;
    native?: string | null;
    synonyms?: string[];
  };
  ids?: Partial<CanonicalIds>;
  format?: AnimeFormat;
  year?: number | null;
  episodeCount?: number | null;
  matchScore?: number;
}

function extractEmbeddedYear(raw: string): number | null {
  const m = (raw || "").match(/\b((?:19|20)\d{2})\b/);
  if (!m?.[1]) return null;
  const n = Number.parseInt(m[1], 10);
  return Number.isFinite(n) ? n : null;
}

export function normalizeTitle(raw: string): string {
  return (raw || "")
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/\((?:tv|uncensored|censored|dub|sub|\d{4})\)/gi, " ")
    .replace(/['’`]/g, "")
    .replace(/[^a-z0-9]+/g, " ")
    .replace(/\b(ii|iii|iv|v|vi|vii|viii|ix|x)\b/g, (m) => ROMAN_MAP[m] ?? m)
    .replace(/\b(\d+)(?:st|nd|rd|th)\s+season\b/g, "season $1")
    .replace(/\bs(\d+)\b/g, "season $1")
    .replace(/\b(\d+)(?:st|nd|rd|th)\s+cour\b/g, "part $1")
    .replace(/\bcour\s*(\d+)\b/g, "part $1")
    .replace(/\bpart\s*(\d+)\b/g, "part $1")
    .replace(/\s+/g, " ")
    .trim();
}

export function extractTitleTraits(raw: string, format?: AnimeFormat): TitleTraits {
  const normalized = normalizeTitle(raw);

  let season: number | null = null;
  const seasonMatch = normalized.match(/\bseason\s+(\d+)\b/);
  if (seasonMatch?.[1]) {
    season = Number.parseInt(seasonMatch[1], 10);
  } else {
    const trailing = normalized.match(/\s([2-9]|1[0-5])$/);
    if (trailing?.[1] && !/\bpart\s+\d+$/.test(normalized) && !/\bmovie\s+\d+$/.test(normalized)) {
      season = Number.parseInt(trailing[1], 10);
    }
  }

  let part: number | null = null;
  const partMatch = normalized.match(/\bpart\s+(\d+)\b/);
  if (partMatch?.[1]) part = Number.parseInt(partMatch[1], 10);

  const isFinalSeason = /\b(final season|the final|kanketsu hen)\b/.test(normalized);
  const isMovie = format === "MOVIE" || /\b(movie|film|gekijouban)\b/.test(normalized);
  const isOva = format === "OVA" || /\b(ova|oad)\b/.test(normalized);
  const isSpecial = format === "SPECIAL" || /\b(special|recap|picture drama)\b/.test(normalized);

  const tokens = normalized.split(" ").filter((t) => t.length > 0 && !STOP_WORDS.has(t));
  return { normalized, tokens, season, part, isFinalSeason, isMovie, isOva, isSpecial };
}

function tokenJaccard(a: string[], b: string[]): number {
  if (a.length === 0 || b.length === 0) return 0;
  const setA = new Set(a);
  const setB = new Set(b);
  let intersect = 0;
  for (const t of setA) {
    if (setB.has(t)) intersect += 1;
  }
  const union = setA.size + setB.size - intersect;
  return union > 0 ? intersect / union : 0;
}

function tokenOverlapRecall(queryTokens: string[], candTokens: string[]): number {
  if (queryTokens.length === 0 || candTokens.length === 0) return 0;
  const candSet = new Set(candTokens);
  let matched = 0;
  for (const t of queryTokens) {
    if (candSet.has(t)) matched += 1;
  }
  return matched / queryTokens.length;
}

export function scoreTitlePair(
  query: string,
  candidate: string,
  queryFormat?: AnimeFormat,
  candFormat?: AnimeFormat
): number {
  const q = extractTitleTraits(query, queryFormat);
  const c = extractTitleTraits(candidate, candFormat);
  if (!q.normalized || !c.normalized) return 0;

  let score = 0;
  if (q.normalized === c.normalized) {
    score = 800;
  } else if (c.normalized.startsWith(q.normalized) || q.normalized.startsWith(c.normalized)) {
    const ratio =
      Math.min(q.normalized.length, c.normalized.length) /
      Math.max(q.normalized.length, c.normalized.length);
    score = Math.round(580 + ratio * 180);
  } else {
    score = Math.round(tokenJaccard(q.tokens, c.tokens) * 480 + tokenOverlapRecall(q.tokens, c.tokens) * 220);
  }

  if (q.season !== null && c.season !== null) {
    score += q.season === c.season ? 100 : -280;
  } else if (q.season !== null && q.season > 1 && c.season === null) {
    score -= 240;
  } else if (q.season === null && c.season !== null && c.season > 1) {
    score -= 260;
  }

  if (q.isFinalSeason !== c.isFinalSeason) score -= 120;
  else if (q.isFinalSeason && c.isFinalSeason) score += 60;

  if (q.part !== null && c.part !== null) {
    score += q.part === c.part ? 60 : -150;
  } else if (q.part !== null && c.part === null) {
    score -= 90;
  } else if (q.part === null && c.part !== null && c.part > 1) {
    score -= 80;
  }

  if (q.isMovie !== c.isMovie) score -= 200;
  else if (q.isMovie && c.isMovie) score += 90;

  if (q.isOva !== c.isOva) score -= 140;
  if (q.isSpecial !== c.isSpecial) score -= 120;

  return Math.max(0, Math.min(1000, score));
}

function hasSharedCanonicalId(a?: Partial<CanonicalIds>, b?: Partial<CanonicalIds>): boolean {
  if (!a || !b) return false;
  if (a.anilist && b.anilist && a.anilist === b.anilist) return true;
  if (a.mal && b.mal && a.mal === b.mal) return true;
  if (a.kitsu && b.kitsu && a.kitsu === b.kitsu) return true;
  if (a.tmdb && b.tmdb && a.tmdb === b.tmdb) return true;
  if (a.tvdb && b.tvdb && a.tvdb === b.tvdb) return true;
  if (a.imdb && b.imdb && a.imdb === b.imdb) return true;
  if (a.anidb && b.anidb && a.anidb === b.anidb) return true;
  return false;
}

export function collectTitles(item: {
  title: string;
  titles?: {
    primary?: string;
    romaji?: string | null;
    english?: string | null;
    native?: string | null;
    synonyms?: string[];
  };
}): string[] {
  const list: string[] = [];
  const push = (v?: string | null): void => {
    const trimmed = (v || "").trim();
    if (trimmed && !list.includes(trimmed)) list.push(trimmed);
  };
  push(item.title);
  push(item.titles?.primary);
  push(item.titles?.english);
  push(item.titles?.romaji);
  push(item.titles?.native);
  if (item.titles?.synonyms) {
    for (const s of item.titles.synonyms) push(s);
  }
  return list;
}

export function scoreAnimeMatch(identity: AnimeIdentity, candidate: MatchCandidate): number {
  if (hasSharedCanonicalId(identity.ids, candidate.ids)) return 1000;

  const queryTitles = collectTitles(identity);
  const candTitles = collectTitles(candidate);

  let bestTitleScore = 0;
  for (const qt of queryTitles) {
    for (const ct of candTitles) {
      const s = scoreTitlePair(qt, ct, identity.format, candidate.format);
      if (s > bestTitleScore) bestTitleScore = s;
    }
  }

  let score = bestTitleScore;

  if (
    identity.format &&
    candidate.format &&
    identity.format !== "UNKNOWN" &&
    candidate.format !== "UNKNOWN"
  ) {
    if (identity.format === candidate.format) {
      score += 65;
    } else if (
      (identity.format === "TV" && (candidate.format === "ONA" || candidate.format === "TV_SHORT")) ||
      ((identity.format === "ONA" || identity.format === "TV_SHORT") && candidate.format === "TV")
    ) {
      score += 15;
    } else {
      score -= 150;
    }
  }

  const candYear =
    candidate.year ??
    candTitles.map((t) => extractEmbeddedYear(t)).find((y): y is number => y !== null) ??
    null;

  if (identity.year && candYear) {
    const diff = Math.abs(identity.year - candYear);
    if (diff === 0) score += 60;
    else if (diff === 1) score += 15;
    else score -= Math.min(180, diff * 40);
  }

  if (identity.episodeCount && candidate.episodeCount) {
    if (identity.episodeCount === candidate.episodeCount) score += 45;
    else if (identity.episodeCount === 1 && candidate.episodeCount > 3) score -= 130;
    else if (identity.episodeCount > 10 && candidate.episodeCount === 1) score -= 130;
  }

  return Math.max(0, Math.min(1000, Math.round(score)));
}

export function resolveBestAnimeMatch<T extends MatchCandidate>(
  identity: AnimeIdentity,
  candidates: T[],
  minScore = 420
): (T & { matchScore: number }) | null {
  let best: (T & { matchScore: number }) | null = null;
  let bestScore = -1;
  for (const cand of candidates) {
    const score = scoreAnimeMatch(identity, cand);
    if (score > bestScore) {
      bestScore = score;
      best = { ...cand, matchScore: score };
    }
  }
  return best && bestScore >= minScore ? best : null;
}

export function buildSearchQueries(identity: AnimeIdentity): string[] {
  const raw = collectTitles(identity);
  const queries: string[] = [];
  const seen = new Set<string>();
  const add = (q: string): void => {
    const cleaned = q
      .replace(/\((?:tv|uncensored|censored)\)/gi, "")
      .trim()
      .replace(/\s+/g, " ");
    const key = cleaned.toLowerCase();
    if (cleaned.length >= 2 && !seen.has(key)) {
      seen.add(key);
      queries.push(cleaned);
    }
  };

  for (const t of raw) {
    add(t);
    const colonIdx = t.indexOf(":");
    if (colonIdx > 4) add(t.slice(0, colonIdx));
  }
  return queries.slice(0, 4);
}

/**
 * Matches a provider episode entry against an `EpisodeRef` using:
 *   1. Direct `episode.number` match
 *   2. `episode.absoluteNumber` match (crucial for long-runners / split seasons)
 *   3. `episode.seasonEpisodeNumber` match (when a provider splits seasons separately)
 */
export function findEpisodeMatch<T extends { number: number }>(
  episodes: readonly T[],
  ref: EpisodeRef
): T | undefined {
  return (
    episodes.find((e) => e.number === ref.number) ||
    (typeof ref.absoluteNumber === "number"
      ? episodes.find((e) => e.number === ref.absoluteNumber)
      : undefined) ||
    (typeof ref.seasonEpisodeNumber === "number"
      ? episodes.find((e) => e.number === ref.seasonEpisodeNumber)
      : undefined)
  );
}
