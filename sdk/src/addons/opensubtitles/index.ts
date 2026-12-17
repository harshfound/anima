import {
  defineAddon,
  type DiagnosticEvent,
  type ResourceEnvelope,
  type SettingField,
  type SubtitleRequest,
  type SubtitleTrack,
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
import { resolveNamespaceId } from "../../lib/identity";
import { dedupeAndSortSubtitles, normalizeSubtitleLanguage, normalizeSubtitleTrack } from "../../lib/media";
import { isCircuitOpen, recordCircuitFailure, recordCircuitSuccess } from "../../lib/net";

const ADDON_ID = "opensubtitles";
const BAKED_ORIGINS = ["https://opensubtitles-v3.strem.io"] as const;

interface OpenSubtitlesSettings extends Record<string, unknown> {
  baseUrl: string;
  maxTracksPerLanguage: number;
  cacheHours: number;
  timeoutMs: number;
}

const DEFAULT_SETTINGS: OpenSubtitlesSettings = {
  baseUrl: "",
  maxTracksPerLanguage: 4,
  cacheHours: 12,
  timeoutMs: 5_000,
};

interface RawOpenSubEntry {
  id?: string | number;
  url?: string;
  lang?: string;
  SubEncoding?: string;
  subtitleFileName?: string;
  m?: string;
}

const LANG_DISPLAY: Readonly<Record<string, string>> = {
  en: "English",
  es: "Spanish",
  pt: "Portuguese",
  fr: "French",
  de: "German",
  it: "Italian",
  ar: "Arabic",
  ru: "Russian",
  id: "Indonesian",
  ms: "Malay",
  th: "Thai",
  vi: "Vietnamese",
  tr: "Turkish",
  pl: "Polish",
  zh: "Chinese",
  ko: "Korean",
  ja: "Japanese",
  hi: "Hindi",
  nl: "Dutch",
  ro: "Romanian",
  cs: "Czech",
  uk: "Ukrainian",
};

function buildLabel(langCode: string, rawLang: string, fileName?: string, idx = 1): string {
  const base = LANG_DISPLAY[langCode] || rawLang.toUpperCase() || "Subtitle";
  const cleanFile = (fileName || "")
    .replace(/\.[a-z0-9]{2,4}$/i, "")
    .replace(/[._]+/g, " ")
    .trim();
  const suffix = cleanFile ? cleanFile.slice(0, 42) : `#${idx}`;
  return `${base} (OpenSubtitles · ${suffix})`;
}

export default defineAddon({
  apiVersion: 1,
  id: ADDON_ID,
  name: "OpenSubtitles",
  version: "1.1.0",
  resources: ["subtitles"],
  idPrefixes: ["anilist:", "mal:", "kitsu:", "imdb:", "tmdb:", "tvdb:"],

  getSettingsSchema(): SettingField[] {
    return [
      { key: "maxTracksPerLanguage", label: "Max Tracks Per Language", type: "number", default: 4, min: 1, max: 12, group: "subtitles" },
      { key: "cacheHours", label: "Subtitle Cache (hours)", type: "number", default: 12, min: 1, max: 72, group: "cache" },
      { key: "baseUrl", label: "OpenSubtitles API Override", type: "text", default: "", group: "network" },
    ];
  },

  async resolveSubtitles(req: SubtitleRequest): Promise<ResourceEnvelope<SubtitleTrack[]>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const diagnostics: DiagnosticEvent[] = [];

    const imdbId = resolveNamespaceId(req.anime.id, req.anime.ids, "imdb");
    if (typeof imdbId !== "string" || !/^tt\d+$/i.test(imdbId.trim())) {
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "subtitles", `OpenSubtitles requires an IMDb ID for "${req.anime.title}"`, {
          addonId: ADDON_ID,
          resource: "subtitles",
          hint: "Ensure AniZip/ARM mapping reconciliation ran before resolveSubtitles.",
        })
      );
      return createEnvelope([], { startedAtMs: startedAt, diagnostics });
    }

    const cleanImdb = imdbId.trim();
    const isMovie = req.anime.format === "MOVIE" || req.episode.kind === "movie";
    const seasonNum = Math.max(1, Math.trunc(req.episode.seasonNumber ?? req.anime.seasonNumber ?? 1));
    const epNum = Math.max(1, Math.trunc(req.episode.seasonEpisodeNumber ?? req.episode.number ?? 1));
    const mediaType = isMovie ? "movie" : "series";
    const pathId = isMovie ? cleanImdb : `${cleanImdb}:${seasonNum}:${epNum}`;
    const preferred = new Set(
      (req.preferredLanguages ?? []).map((l) => normalizeSubtitleLanguage(l)).filter((l) => l !== "und")
    );

    const ttlMs = settings.cacheHours * 60 * 60_000;
    const origins = resolveMirrors("opensubtitles", BAKED_ORIGINS, settings.baseUrl);

    const { value, cache } = await withSwrCache<SubtitleTrack[]>(
      {
        key: `osub:${mediaType}:${pathId}:m${settings.maxTracksPerLanguage}`,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 2,
        allowStale: req.allowStale,
        shouldCache: (list) => list.length > 0,
      },
      async () => {
        if (isCancelled(req.cancelToken)) return [];
        for (const origin of origins) {
          const circuitKey = `osub:${origin}`;
          if (isCircuitOpen(circuitKey)) continue;

          const pathSegment = isMovie
            ? encodeURIComponent(cleanImdb)
            : `${encodeURIComponent(cleanImdb)}:${seasonNum}:${epNum}`;
          const url = `${origin}/subtitles/${mediaType}/${pathSegment}.json`;
          const res = await httpText(url, {
            headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
            timeoutMs: computeBudgetedTimeout(settings.timeoutMs, req.budgetMs, startedAt),
            cancelToken: req.cancelToken,
          });

          if (!res.ok || !res.body) {
            const classified = classifyHttpFailure(res);
            if (res.status === 429 || res.status >= 500 || res.status === 0) {
              recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
            }
            diagnostics.push(
              makeDiagnostic(classified.code, "subtitles", `OpenSubtitles returned HTTP ${res.status}`, {
                addonId: ADDON_ID,
                resource: "subtitles",
                url,
                httpStatus: res.status,
                elapsedMs: res.elapsedMs,
                retryable: classified.retryable,
              })
            );
            continue;
          }

          recordCircuitSuccess(circuitKey);
          try {
            const parsed = JSON.parse(res.body) as { subtitles?: RawOpenSubEntry[] };
            const rawList = Array.isArray(parsed.subtitles) ? parsed.subtitles : [];
            const langCounts = new Map<string, number>();
            const tracks: SubtitleTrack[] = [];

            for (const item of rawList) {
              if (!item.url) continue;
              const langCode = normalizeSubtitleLanguage(item.lang);
              if (preferred.size > 0 && !preferred.has(langCode)) continue;

              const count = (langCounts.get(langCode) ?? 0) + 1;
              if (count > settings.maxTracksPerLanguage) continue;
              langCounts.set(langCode, count);

              const fileHint = item.subtitleFileName || item.m;
              const formatHint = fileHint?.toLowerCase().endsWith(".ass")
                ? "ass"
                : fileHint?.toLowerCase().endsWith(".vtt")
                  ? "vtt"
                  : "srt";
              const norm = normalizeSubtitleTrack({
                url: item.url,
                language: langCode,
                label: buildLabel(langCode, item.lang || langCode, fileHint, count),
                format: formatHint,
                isDefault: false,
                addonId: ADDON_ID,
                sourceAddonId: ADDON_ID,
                isExternal: true,
                headers: { "User-Agent": BROWSER_USER_AGENT },
              });
              if (norm) {
                tracks.push(norm);
                req.sink?.emit({ type: "subtitle", subtitle: norm });
              }
            }
            return dedupeAndSortSubtitles(tracks);
          } catch {
            diagnostics.push(
              makeDiagnostic("MALFORMED_RESPONSE", "subtitles", "OpenSubtitles returned malformed JSON", {
                addonId: ADDON_ID,
                resource: "subtitles",
                url,
              })
            );
          }
        }
        return [];
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },
});
