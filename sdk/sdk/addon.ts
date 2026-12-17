/**
 * Anima SDK — Composable Addon API, Manifest & Mirror Registry Contracts
 */

import type {
  AnimeCard,
  AnimeFormat,
  AnimeIdentity,
  AnimeMeta,
  AnimeSeason,
  AnimeStatus,
  AudioCategory,
  CanonicalId,
  CanonicalIds,
  DiagnosticEvent,
  EpisodeGuide,
  EpisodeRef,
  ResourceEnvelope,
  SchedulePage,
  SkipMarker,
  StreamBundle,
  StreamQueryCategory,
  StreamSource,
  SubtitleTrack,
} from "./types";

export type AddonResource =
  | "catalog"
  | "meta"
  | "episodes"
  | "mappings"
  | "schedule"
  | "streams"
  | "subtitles"
  | "skip";

export type HealthTier = "verified" | "degraded" | "residential_only";

export type CatalogSort =
  | "TRENDING"
  | "POPULARITY"
  | "SCORE"
  | "UPDATED"
  | "START_DATE"
  | "FAVOURITES";

export interface CatalogFilter {
  query?: string;
  season?: AnimeSeason;
  year?: number;
  format?: AnimeFormat;
  status?: AnimeStatus;
  genre?: string;
  genres?: string[];
  sort?: CatalogSort;
  sfw?: boolean;
}

export type CatalogKind =
  | "trending"
  | "seasonal"
  | "popular"
  | "top_rated"
  | "upcoming"
  | "recent"
  | "movies"
  | "genre"
  | "search"
  | "custom";

export interface CatalogDescriptor {
  id: string;
  title: string;
  kind: CatalogKind;
  supportsPagination: boolean;
  supportedFacets?: Array<keyof CatalogFilter>;
  defaultPageSize?: number;
}

export interface SettingOption {
  label: string;
  value: string;
}

export interface SettingField {
  key: string;
  label: string;
  type: "select" | "toggle" | "text" | "number";
  default: string | boolean | number;
  group?: "general" | "discovery" | "network" | "playback" | "subtitles" | "cache" | "advanced";
  description?: string;
  options?: SettingOption[];
  min?: number;
  max?: number;
}

export interface InvocationContext {
  settings?: Record<string, unknown>;
  cancelToken?: string;
  budgetMs?: number;
  allowStale?: boolean;
}

export interface CatalogRequest extends InvocationContext {
  catalogId: string;
  page?: number;
  limit?: number;
  filter?: CatalogFilter;
}

export interface CatalogPage {
  catalogId: string;
  title?: string;
  items: AnimeCard[];
  page: number;
  hasNextPage: boolean;
  totalEstimate?: number;
}

export interface CatalogBatchRequest extends InvocationContext {
  catalogIds: string[];
  limit?: number;
  filter?: CatalogFilter;
}

export interface ScheduleRequest extends InvocationContext {
  startUnix?: number;
  endUnix?: number;
  page?: number;
  limit?: number;
  sfw?: boolean;
}

export interface MetaRequest extends InvocationContext {
  id: CanonicalId;
  ids?: Partial<CanonicalIds>;
}

export interface MappingRequest extends InvocationContext {
  id: CanonicalId;
  ids?: Partial<CanonicalIds>;
}

export interface EpisodesRequest extends InvocationContext {
  id: CanonicalId;
  ids?: Partial<CanonicalIds>;
  includeSpecials?: boolean;
  includeFillerTags?: boolean;
  animeTitle?: string;
}

export interface SkipRequest extends InvocationContext {
  id: CanonicalId;
  ids?: Partial<CanonicalIds>;
  episodeNumber: number;
  episodeLengthSeconds?: number;
}

export type ProgressiveEvent =
  | { type: "source"; source: StreamSource }
  | { type: "subtitle"; subtitle: SubtitleTrack }
  | { type: "skip"; marker: SkipMarker }
  | { type: "diagnostic"; diagnostic: DiagnosticEvent }
  | { type: "progress"; stage: string; completed: number; total?: number };

export interface ProgressiveSink {
  emit(event: ProgressiveEvent): void;
}

export interface StreamRequest extends InvocationContext {
  anime: AnimeIdentity;
  episode: EpisodeRef;
  category: StreamQueryCategory;
  sink?: ProgressiveSink;
}

export interface SubtitleRequest extends InvocationContext {
  anime: AnimeIdentity;
  episode: EpisodeRef;
  preferredLanguages?: string[];
  sink?: ProgressiveSink;
}

export interface AnimaAddon {
  readonly apiVersion: 1;
  readonly id: string;
  readonly name: string;
  readonly version: string;
  readonly resources: readonly AddonResource[];
  readonly idPrefixes: readonly string[];

  getSettingsSchema?(): SettingField[];

  getCatalogs?(): CatalogDescriptor[];
  getCatalog?(req: CatalogRequest): Promise<ResourceEnvelope<CatalogPage>>;
  getCatalogBatch?(req: CatalogBatchRequest): Promise<ResourceEnvelope<Record<string, CatalogPage>>>;
  getSchedule?(req: ScheduleRequest): Promise<ResourceEnvelope<SchedulePage>>;
  getMeta?(req: MetaRequest): Promise<ResourceEnvelope<AnimeMeta | null>>;
  resolveMappings?(req: MappingRequest): Promise<ResourceEnvelope<CanonicalIds | null>>;
  getEpisodes?(req: EpisodesRequest): Promise<ResourceEnvelope<EpisodeGuide>>;
  getSkipMarkers?(req: SkipRequest): Promise<ResourceEnvelope<SkipMarker[]>>;
  resolveStreams?(req: StreamRequest): Promise<ResourceEnvelope<StreamBundle>>;
  resolveSubtitles?(req: SubtitleRequest): Promise<ResourceEnvelope<SubtitleTrack[]>>;
}

export function defineAddon<T extends AnimaAddon>(addon: T): T {
  return addon;
}

/** Source descriptor placed at `src/addons/<id>/addon.json`. */
export interface AddonDescriptor {
  id: string;
  name: string;
  description: string;
  version: string;
  author: string;
  homepage?: string;
  logo?: string;
  logoPath?: string;
  resources: AddonResource[];
  idPrefixes: string[];
  mirrorServices: string[];
  transport: "https" | "http2";
  priority: number;
  defaultTimeoutBudgetMs: number;
  enabled: boolean;
  healthTier: HealthTier;
  languages: string[];
  categories?: AudioCategory[];
  requiresWebView?: boolean;
}

/** Built entry written into root `manifest.json`. */
export interface ManifestAddon extends AddonDescriptor {
  apiVersion: 1;
  sha256: string;
  sizeBytes: number;
  bundlePath: string;
  url: string;
  mirrors: string[];
  logoMirrors?: string[];
  hasSettings: boolean;
  supportsBatchCatalog: boolean;
  catalogs?: CatalogDescriptor[];
}

export interface AnimaManifest {
  schemaVersion: 1;
  minHostApi: 1;
  version: string;
  generatedBy: string;
  repository: {
    slug: string;
    branch: string;
  };
  mirrorsUrl: string;
  resourceIndex: Record<AddonResource, string[]>;
  addons: ManifestAddon[];
}

export interface MirrorServiceEntry {
  primary: string;
  fallbacks: string[];
  notes?: string;
}

export interface MirrorRegistry {
  schemaVersion: 1;
  updatedAt: string;
  ttlSeconds: number;
  services: Record<string, MirrorServiceEntry>;
}
