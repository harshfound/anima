/**
 * Anima SDK — Core Anime Domain, Canonical Identity & Media Types
 */

export type IdNamespace =
  | "anilist"
  | "mal"
  | "kitsu"
  | "tmdb"
  | "tvdb"
  | "imdb"
  | "anidb"
  | "livechart"
  | "animeplanet"
  | (string & {});

/** Canonical prefixed identifier, e.g. `"anilist:21"`, `"kitsu:12"`, `"imdb:tt0388629"`. */
export type CanonicalId = `${string}:${string}`;

export interface CanonicalIds {
  primary: CanonicalId;
  anilist?: number | null;
  mal?: number | null;
  kitsu?: number | null;
  tmdb?: number | null;
  tvdb?: number | null;
  imdb?: string | null;
  anidb?: number | null;
  livechart?: number | null;
  animeplanet?: string | null;
  /** Provider-specific cached slugs/IDs (e.g., `{ anikoto: "one-piece-100" }`). */
  custom?: Record<string, string>;
}

export type AnimeFormat =
  | "TV"
  | "TV_SHORT"
  | "MOVIE"
  | "OVA"
  | "ONA"
  | "SPECIAL"
  | "MUSIC"
  | "UNKNOWN";

export type AnimeStatus =
  | "RELEASING"
  | "FINISHED"
  | "NOT_YET_RELEASED"
  | "CANCELLED"
  | "HIATUS"
  | "UNKNOWN";

export type AnimeSeason = "WINTER" | "SPRING" | "SUMMER" | "FALL";

export type RelationType =
  | "PREQUEL"
  | "SEQUEL"
  | "PARENT"
  | "SIDE_STORY"
  | "SPIN_OFF"
  | "ALTERNATIVE"
  | "SUMMARY"
  | "CHARACTER"
  | "ADAPTATION"
  | "OTHER";

export interface AnimeTitles {
  primary: string;
  romaji?: string | null;
  english?: string | null;
  native?: string | null;
  synonyms?: string[];
}

export interface AiringCountdown {
  episode: number;
  airingAtUnix: number;
  timeUntilAiringSeconds: number;
}

export interface AnimeCard {
  id: CanonicalId;
  ids: CanonicalIds;
  title: string;
  titles: AnimeTitles;
  poster?: string | null;
  banner?: string | null;
  logoUrl?: string | null;
  accentColor?: string | null;
  synopsis?: string | null;
  format: AnimeFormat;
  status: AnimeStatus;
  season?: AnimeSeason | null;
  year?: number | null;
  episodeCount?: number | null;
  durationMinutes?: number | null;
  /** Normalized 0–100 score. */
  score?: number | null;
  popularity?: number | null;
  genres?: string[];
  isAdult?: boolean;
  nextAiring?: AiringCountdown | null;
  matchScore?: number;
  sourceAddon?: string;
}

export interface AnimeRelation {
  id: CanonicalId;
  ids: CanonicalIds;
  relationType: RelationType;
  title: string;
  format: AnimeFormat;
  status: AnimeStatus;
  year?: number | null;
  episodeCount?: number | null;
  poster?: string | null;
}

export interface AnimeStudio {
  id?: string | number;
  name: string;
  isAnimationStudio: boolean;
  isMain?: boolean;
}

export interface AnimeCharacter {
  id?: string | number;
  name: string;
  nativeName?: string | null;
  role: "MAIN" | "SUPPORTING" | "BACKGROUND";
  image?: string | null;
  voiceActor?: {
    name: string;
    language: string;
    image?: string | null;
  } | null;
}

export interface AnimeTag {
  name: string;
  rank?: number;
  isSpoiler?: boolean;
}

export interface AnimeTrailer {
  id: string;
  site: "youtube" | "dailymotion" | string;
  url: string;
  thumbnail?: string | null;
}

export interface AnimeMeta extends AnimeCard {
  descriptionHtml?: string | null;
  startDate?: string | null;
  endDate?: string | null;
  countryOfOrigin?: string | null;
  sourceMaterial?: string | null;
  seasonNumber?: number | null;
  courNumber?: number | null;
  tags?: AnimeTag[];
  studios?: AnimeStudio[];
  characters?: AnimeCharacter[];
  relations?: AnimeRelation[];
  recommendations?: AnimeCard[];
  trailer?: AnimeTrailer | null;
  siteUrl?: string | null;
}

/**
 * Rich, reconciled anime identity passed from Catalog/Meta/Mappings to downstream
 * Stream, Subtitle, and Skip addons so direct-ID providers resolve in zero wasted hops
 * and search/slug providers disambiguate seasons, cours, OVAs, and movies accurately.
 */
export interface AnimeIdentity {
  id: CanonicalId;
  ids?: Partial<CanonicalIds>;
  title: string;
  titles?: Partial<AnimeTitles>;
  format?: AnimeFormat;
  year?: number | null;
  season?: AnimeSeason | null;
  episodeCount?: number | null;
  seasonNumber?: number | null;
  courNumber?: number | null;
}

export type EpisodeKind = "regular" | "special" | "ova" | "movie" | "recap";
export type FillerStatus = "canon" | "mixed" | "filler" | "recap" | "unknown";
export type SkipKind = "intro" | "outro" | "recap" | "mixed_intro" | "mixed_outro";

export interface SkipMarker {
  kind: SkipKind;
  startSeconds: number;
  endSeconds: number;
  episodeLengthSeconds?: number;
  source?: string;
}

/** Precise episode coordinates bridging seasonal, absolute, and special numbering. */
export interface EpisodeRef {
  number: number;
  absoluteNumber?: number | null;
  seasonNumber?: number | null;
  seasonName?: string | null;
  seasonEpisodeNumber?: number | null;
  kind?: EpisodeKind;
  durationSeconds?: number | null;
}

export interface EpisodeMeta {
  id: string;
  number: number;
  absoluteNumber?: number | null;
  seasonNumber?: number | null;
  seasonName?: string | null;
  seasonEpisodeNumber?: number | null;
  kind: EpisodeKind;
  title?: string | null;
  localizedTitles?: Record<string, string>;
  synopsis?: string | null;
  thumbnail?: string | null;
  airDate?: string | null;
  airDateUtc?: string | null;
  durationSeconds?: number | null;
  /** Normalized 0–100 rating. */
  rating?: number | null;
  isFiller?: boolean;
  isRecap?: boolean;
  fillerStatus?: FillerStatus;
  skipMarkers?: SkipMarker[];
  externalIds?: {
    tvdb?: number | null;
    anidb?: number | null;
    kitsu?: number | null;
  };
}

export interface EpisodeGuide {
  animeId: CanonicalId;
  ids: CanonicalIds;
  totalRegular: number;
  totalSpecials: number;
  episodes: EpisodeMeta[];
  specials: EpisodeMeta[];
}

export type DayOfWeek = "SUN" | "MON" | "TUE" | "WED" | "THU" | "FRI" | "SAT";

export interface ScheduleEntry {
  scheduleId: string;
  airingAtUnix: number;
  airingAtIso: string;
  dayOfWeek: DayOfWeek;
  episode: number;
  timeUntilAiringSeconds: number;
  anime: AnimeCard;
}

export interface SchedulePage {
  startUnix: number;
  endUnix: number;
  page: number;
  hasNextPage: boolean;
  entries: ScheduleEntry[];
  byDay: Record<DayOfWeek, ScheduleEntry[]>;
}

export type AudioCategory = "sub" | "dub" | "raw";
export type StreamQueryCategory = AudioCategory | "all";
export type StreamFormat = "hls" | "mp4" | "dash";
export type SubtitleFormat = "ass" | "ssa" | "vtt" | "srt";
export type SubtitleType = "soft" | "hard" | "dub" | "raw";
export type StreamPresentation =
  | "softsub"
  | "hardsub"
  | "dub"
  | "dual-audio"
  | "multi-audio"
  | "raw";

export interface AudioTrackHint {
  language: string;
  label: string;
  isDefault?: boolean;
}

export interface StreamSource {
  /** Deterministic stream identifier used by `SubtitleTrack.boundStreamId`. */
  streamId: string;
  url: string;
  format: StreamFormat;
  /** Display quality: "4K", "1440p", "1080p", "720p", "480p", "360p", "auto". */
  quality: string;
  codec?: string;
  bitrate?: number;
  releaseTag?: string;
  addonId: string;
  providerAlias?: string;
  server: string;
  /** Optional clean upstream/mirror group shown in UI (e.g. "Sun", "Bee", "Hop", "Knob"). */
  serverGroup?: string;
  /** Clean human-readable server title without hashes or (SUB)/(DUB)/(hardsub) suffixes. */
  displayName?: string;
  category: AudioCategory;
  subType: SubtitleType;
  /** First-class player taxonomy: softsub | hardsub | dub | dual-audio | multi-audio | raw. */
  presentation: StreamPresentation;
  /** Spoken audio languages present in this stream (ISO-639-1, e.g. ["ja"], ["en"], ["ja", "en"]). */
  audioLangs: string[];
  /** Present when `presentation === "hardsub"` (e.g. "en"). */
  burnedInSubLang?: string | null;
  /**
   * Exact HTTP headers scoped to THIS stream & its media segments.
   * Media3 forwards ONLY these headers — never inject implicit Referer/Origin.
   */
  headers: Record<string, string>;
  audioTracks?: AudioTrackHint[];
  inlinePlaylist?: string;
  expiresAtMs?: number;
  /** Transparent 0–1000 health & quality score (higher is better). */
  healthScore: number;
  latencyMs?: number;
}

export interface SubtitleTrack {
  url: string;
  /** Normalized ISO-639-1 language code ("en", "ja", "es", ... or "und"). */
  language: string;
  label: string;
  format: SubtitleFormat;
  isDefault?: boolean;
  isForced?: boolean;
  addonId?: string;
  /** Alias for `addonId` for explicit attribution in merged player track pickers. */
  sourceAddonId?: string;
  /** Links provider-native synced subtitle track to its exact `StreamSource.streamId`. */
  boundStreamId?: string;
  /** True for standalone external subtitle providers (e.g., `opensubtitles`). */
  isExternal?: boolean;
  /** Exact HTTP headers required by Media3 / ass-media (libass) to fetch this track. */
  headers: Record<string, string>;
  /** Optional external font URLs needed by libass for styled `.ass` rendering. */
  fontUrls?: string[];
}

export interface StreamBundle {
  sources: StreamSource[];
  subtitles: SubtitleTrack[];
  skipMarkers: SkipMarker[];
}

export type CacheStatus = "miss" | "hit" | "stale" | "bypass";

export interface CacheHint {
  key: string;
  ttlMs: number;
  staleWhileRevalidateMs?: number;
  status: CacheStatus;
  ageMs?: number;
}

export type DiagnosticCode =
  | "OK"
  | "CACHE_HIT"
  | "CACHE_STALE"
  | "PARTIAL"
  | "ID_UNMAPPED"
  | "NOT_FOUND"
  | "CLOUDFLARE_CHALLENGE"
  | "ANTI_BOT_REQUIRED"
  | "GEO_BLOCKED"
  | "RATE_LIMITED"
  | "UPSTREAM_DOWN"
  | "SEGMENT_BLOCKED"
  | "KEY_EXPIRED"
  | "NO_MATCH"
  | "NO_EPISODES"
  | "NO_SERVERS"
  | "EXTRACTOR_BROKEN"
  | "TIMEOUT"
  | "BUDGET_EXCEEDED"
  | "CIRCUIT_OPEN"
  | "FORBIDDEN_HEADERS"
  | "MALFORMED_RESPONSE"
  | "MALFORMED_PLAYLIST"
  | "CANCELLED"
  | "INTERNAL_ERROR";

export type DiagnosticSeverity = "info" | "warn" | "error";

export type DiagnosticStage =
  | "cache"
  | "catalog"
  | "schedule"
  | "meta"
  | "mappings"
  | "episodes"
  | "skip"
  | "search"
  | "resolve"
  | "servers"
  | "extract"
  | "playlist"
  | "subtitles"
  | "webview"
  | "compose";

export interface DiagnosticEvent {
  code: DiagnosticCode;
  severity: DiagnosticSeverity;
  stage: DiagnosticStage;
  message: string;
  addonId?: string;
  resource?: string;
  server?: string;
  extractor?: string;
  url?: string;
  httpStatus?: number;
  elapsedMs?: number;
  retryable: boolean;
  hint?: string;
}

export interface ResourceEnvelope<T> {
  data: T;
  cache?: CacheHint;
  diagnostics: DiagnosticEvent[];
  partial?: boolean;
  elapsedMs: number;
}
