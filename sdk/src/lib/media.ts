/**
 * Media Primitives: HLS Master Parser & URI Rewriter, Transparent Stream Health
 * Scoring (0–1000), Smart Subtitle / libass Font Normalization, and Skip Markers.
 */

import type {
  AudioCategory,
  AudioTrackHint,
  SkipKind,
  SkipMarker,
  StreamFormat,
  StreamPresentation,
  StreamSource,
  SubtitleFormat,
  SubtitleTrack,
  SubtitleType,
} from "../../sdk";
import { resolveUrl } from "./net";

// ── HLS Parsing & Rewriting ──────────────────────────────────────────────────

export interface HlsVariant {
  url: string;
  bandwidth?: number;
  width?: number;
  height?: number;
  quality: string;
  codecs?: string;
}

export interface ParsedHlsMaster {
  isMaster: boolean;
  variants: HlsVariant[];
  audioTracks: AudioTrackHint[];
  subtitleUrls: Array<{ url: string; language: string; name: string; isDefault: boolean }>;
  bestQuality: string;
  bestBitrate?: number;
  bestCodec?: string;
}

function parseHlsAttributes(raw: string): Record<string, string> {
  const attrs: Record<string, string> = {};
  const re = /([A-Z0-9-]+)=("([^"]*)"|([^,\r\n]*))/g;
  let match: RegExpExecArray | null;
  while ((match = re.exec(raw)) !== null) {
    const key = match[1];
    const value = match[3] !== undefined ? match[3] : (match[4] ?? "");
    if (key) attrs[key] = value.trim();
  }
  return attrs;
}

export function heightToQuality(height?: number): string {
  if (!height || !Number.isFinite(height) || height <= 0) return "auto";
  if (height >= 2000) return "4K";
  if (height >= 1400) return "1440p";
  if (height >= 1000) return "1080p";
  if (height >= 700) return "720p";
  if (height >= 450) return "480p";
  return "360p";
}

export function isValidHlsPlaylist(text: string): boolean {
  return (text || "").trimStart().startsWith("#EXTM3U");
}

export function parseHlsMaster(manifestText: string, baseUrl: string): ParsedHlsMaster {
  const lines = (manifestText || "").replace(/\r\n/g, "\n").split("\n");
  const variants: HlsVariant[] = [];
  const audioTracks: AudioTrackHint[] = [];
  const subtitleUrls: Array<{ url: string; language: string; name: string; isDefault: boolean }> = [];
  let isMaster = false;

  for (let i = 0; i < lines.length; i += 1) {
    const line = (lines[i] ?? "").trim();
    if (!line) continue;

    if (line.startsWith("#EXT-X-MEDIA:")) {
      isMaster = true;
      const attrs = parseHlsAttributes(line.slice("#EXT-X-MEDIA:".length));
      const mediaType = (attrs["TYPE"] || "").toUpperCase();
      if (mediaType === "AUDIO") {
        const lang = normalizeSubtitleLanguage(attrs["LANGUAGE"] || attrs["NAME"] || "und");
        const label = attrs["NAME"] || lang.toUpperCase();
        const isDefault = (attrs["DEFAULT"] || "").toUpperCase() === "YES";
        if (!audioTracks.some((t) => t.language === lang && t.label === label)) {
          audioTracks.push({ language: lang, label, isDefault });
        }
      } else if (mediaType === "SUBTITLES" && attrs["URI"]) {
        subtitleUrls.push({
          url: resolveUrl(baseUrl, attrs["URI"]),
          language: normalizeSubtitleLanguage(attrs["LANGUAGE"] || attrs["NAME"] || "und"),
          name: attrs["NAME"] || attrs["LANGUAGE"] || "Subtitle",
          isDefault: (attrs["DEFAULT"] || "").toUpperCase() === "YES",
        });
      }
      continue;
    }

    if (line.startsWith("#EXT-X-STREAM-INF:")) {
      isMaster = true;
      const attrs = parseHlsAttributes(line.slice("#EXT-X-STREAM-INF:".length));
      let nextUri = "";
      for (let j = i + 1; j < lines.length; j += 1) {
        const cand = (lines[j] ?? "").trim();
        if (!cand || cand.startsWith("#")) continue;
        nextUri = cand;
        i = j;
        break;
      }
      if (!nextUri) continue;

      let width: number | undefined;
      let height: number | undefined;
      const res = attrs["RESOLUTION"];
      if (res && res.includes("x")) {
        const [w, h] = res.split("x");
        const parsedW = Number.parseInt(w ?? "", 10);
        const parsedH = Number.parseInt(h ?? "", 10);
        if (Number.isFinite(parsedW)) width = parsedW;
        if (Number.isFinite(parsedH)) height = parsedH;
      }
      const bw = attrs["BANDWIDTH"] ? Number.parseInt(attrs["BANDWIDTH"], 10) : undefined;
      variants.push({
        url: resolveUrl(baseUrl, nextUri),
        bandwidth: Number.isFinite(bw) ? bw : undefined,
        width,
        height,
        quality: heightToQuality(height),
        codecs: attrs["CODECS"],
      });
    }
  }

  variants.sort((a, b) => (b.height ?? 0) - (a.height ?? 0) || (b.bandwidth ?? 0) - (a.bandwidth ?? 0));
  return {
    isMaster,
    variants,
    audioTracks,
    subtitleUrls,
    bestQuality: variants[0]?.quality || "auto",
    bestBitrate: variants[0]?.bandwidth,
    bestCodec: variants[0]?.codecs,
  };
}

export function rewriteHlsPlaylistUrls(playlistText: string, baseUrl: string): string {
  return (playlistText || "")
    .replace(/\r\n/g, "\n")
    .split("\n")
    .map((rawLine) => {
      const trimmed = rawLine.trim();
      if (!trimmed) return "";
      if (trimmed.startsWith("#")) {
        return trimmed.replace(/URI="([^"]+)"/g, (_m, uri: string) => `URI="${resolveUrl(baseUrl, uri)}"`);
      }
      return resolveUrl(baseUrl, trimmed);
    })
    .join("\n");
}

// ── Stream Quality, Taxonomy & 0–1000 Health Scoring ─────────────────────────

const QUALITY_POINTS: Readonly<Record<string, number>> = {
  "4K": 620,
  "1440p": 580,
  "1080p": 540,
  auto: 490,
  "720p": 440,
  "480p": 360,
  "360p": 280,
};

const PRESENTATION_POINTS: Readonly<Record<StreamPresentation, number>> = {
  softsub: 110,
  "dual-audio": 105,
  "multi-audio": 105,
  dub: 85,
  hardsub: 55,
  raw: 45,
};

export function normalizeQuality(raw?: string | number | null): string {
  if (typeof raw === "number" && Number.isFinite(raw)) {
    return heightToQuality(raw);
  }
  const s = (raw || "").toString().trim().toLowerCase();
  if (!s || s === "auto" || s === "adaptive" || s === "hls" || s === "default") return "auto";
  if (s.includes("2160") || s.includes("4k")) return "4K";
  if (s.includes("1440")) return "1440p";
  if (s.includes("1080") || s.includes("fhd")) return "1080p";
  if (s.includes("720") || s === "hd") return "720p";
  if (s.includes("480") || s === "sd") return "480p";
  if (s.includes("360")) return "360p";
  return "auto";
}

export function inferStreamFormat(url: string, explicit?: StreamFormat): StreamFormat {
  if (explicit) return explicit;
  const clean = url.split(/[?#]/)[0]?.toLowerCase() ?? "";
  if (clean.endsWith(".mpd")) return "dash";
  if (clean.endsWith(".mp4") || clean.endsWith(".m4v") || clean.endsWith(".mkv")) return "mp4";
  return "hls";
}

function derivePresentation(input: {
  presentation?: StreamPresentation;
  category: AudioCategory;
  subType?: SubtitleType;
  audioLangs?: string[];
  audioTracks?: AudioTrackHint[];
}): StreamPresentation {
  if (input.presentation) return input.presentation;
  const distinctAudio = new Set(
    [...(input.audioLangs ?? []), ...(input.audioTracks?.map((a) => a.language) ?? [])]
      .map((l) => normalizeSubtitleLanguage(l))
      .filter((l) => l !== "und")
  );
  if (distinctAudio.size >= 3) return "multi-audio";
  if (distinctAudio.size === 2) return "dual-audio";
  if (input.subType === "hard") return "hardsub";
  if (input.category === "dub" || input.subType === "dub") return "dub";
  if (input.category === "raw" || input.subType === "raw") return "raw";
  return "softsub";
}

function deriveAudioLangs(
  category: AudioCategory,
  presentation: StreamPresentation,
  explicit?: string[],
  audioTracks?: AudioTrackHint[]
): string[] {
  const langs: string[] = [];
  const push = (raw: string): void => {
    const norm = normalizeSubtitleLanguage(raw);
    if (norm !== "und" && !langs.includes(norm)) langs.push(norm);
  };
  for (const l of explicit ?? []) push(l);
  for (const t of audioTracks ?? []) push(t.language);
  if (langs.length > 0) return langs;
  if (presentation === "dual-audio") return ["ja", "en"];
  if (category === "dub" || presentation === "dub") return ["en"];
  return ["ja"];
}

export function makeStreamId(addonId: string, server: string, presentation: StreamPresentation, quality: string): string {
  const clean = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-+|-+$/g, "");
  return `${clean(addonId)}:${clean(server)}:${clean(presentation)}:${clean(quality)}`;
}

/**
 * Transparent 0–1000 stream health score (higher = better playback choice).
 */
export function scoreStreamHealth(input: {
  format: StreamFormat;
  quality: string;
  subType: SubtitleType;
  presentation?: StreamPresentation;
  hasStyledAssSubtitles?: boolean;
  audioTrackCount?: number;
  latencyMs?: number;
  serverBonus?: number;
}): number {
  let score = QUALITY_POINTS[input.quality] ?? 420;
  score += input.format === "hls" ? 120 : input.format === "mp4" ? 80 : 60;
  const pres =
    input.presentation ??
    (input.subType === "hard"
      ? "hardsub"
      : input.subType === "dub"
        ? "dub"
        : input.subType === "raw"
          ? "raw"
          : "softsub");
  score += PRESENTATION_POINTS[pres] ?? 60;
  if (input.hasStyledAssSubtitles) score += 25;
  if ((input.audioTrackCount ?? 0) > 1) score += 20;
  if (typeof input.latencyMs === "number" && Number.isFinite(input.latencyMs)) {
    score -= Math.min(120, Math.floor(Math.max(0, input.latencyMs) / 100));
  }
  score += input.serverBonus ?? 0;
  return Math.max(0, Math.min(1000, Math.round(score)));
}

function titleCaseWord(word: string): string {
  if (!word) return "";
  return word.charAt(0).toUpperCase() + word.slice(1);
}

export function deriveServerLabels(
  server: string,
  explicitGroup?: string,
  explicitName?: string
): { serverGroup?: string; displayName: string } {
  const raw = (server || "").trim();
  let group = explicitGroup?.trim() || undefined;
  let body = raw;

  const colonIdx = raw.indexOf(":");
  if (colonIdx > 0 && colonIdx < 16 && !raw.includes("://")) {
    const prefix = raw.slice(0, colonIdx).trim();
    const rest = raw.slice(colonIdx + 1).trim();
    if (!group && /^[a-z0-9_-]+$/i.test(prefix)) {
      group = titleCaseWord(prefix.toLowerCase());
    }
    body = rest || raw;
  }

  if (explicitName?.trim()) {
    return { ...(group ? { serverGroup: group } : {}), displayName: explicitName.trim() };
  }

  let cleaned = body
    .replace(/\s*\((?:dub|sub|softsub|hardsub|raw|multi|dual|[a-z]{2}-[a-z]{2})\)\s*$/i, "")
    .trim();

  if (/^cf[0-9a-f]{10,}-cloudflare(?:-\d+)*$/i.test(cleaned)) {
    cleaned = "Cloudflare";
  } else {
    const vaultMatch = cleaned.match(/^vault-(\d+)-direct(?:-\d+)*$/i);
    if (vaultMatch) {
      cleaned = `Vault ${vaultMatch[1]}`;
    } else if (/^icarus(?:-\d+)+$/i.test(cleaned)) {
      cleaned = "Icarus";
    } else if (/^vidstream-1$/i.test(cleaned) && group?.toLowerCase() === "bee") {
      cleaned = "Vidstream";
    } else if (/^vidstream-(\d+)$/i.test(cleaned)) {
      cleaned = cleaned.replace(/^vidstream-(\d+)$/i, "Vidstream $1");
    } else if (/^(?:yuki|sora|zuna|nero|megacloud|vidplay|vidcloud|filemoon|streamtape)$/i.test(cleaned)) {
      cleaned = titleCaseWord(cleaned);
    }
  }

  return {
    ...(group ? { serverGroup: group } : {}),
    displayName: cleaned || raw,
  };
}

export function createStreamSource(input: {
  streamId?: string;
  url: string;
  format?: StreamFormat;
  quality?: string | number | null;
  codec?: string;
  bitrate?: number;
  releaseTag?: string;
  addonId: string;
  providerAlias?: string;
  server: string;
  serverGroup?: string;
  displayName?: string;
  category: AudioCategory;
  subType?: SubtitleType;
  presentation?: StreamPresentation;
  audioLangs?: string[];
  burnedInSubLang?: string | null;
  hasStyledAssSubtitles?: boolean;
  headers?: Record<string, string>;
  audioTracks?: AudioTrackHint[];
  inlinePlaylist?: string;
  expiresAtMs?: number;
  latencyMs?: number;
  serverBonus?: number;
}): StreamSource {
  const format = inferStreamFormat(input.url, input.format);
  const quality = normalizeQuality(input.quality);
  const presentation = derivePresentation(input);
  const subType: SubtitleType =
    input.subType ??
    (presentation === "hardsub"
      ? "hard"
      : presentation === "dub"
        ? "dub"
        : presentation === "raw"
          ? "raw"
          : "soft");
  const audioLangs = deriveAudioLangs(input.category, presentation, input.audioLangs, input.audioTracks);
  const burnedInSubLang =
    presentation === "hardsub"
      ? normalizeSubtitleLanguage(input.burnedInSubLang || "en")
      : (input.burnedInSubLang ?? undefined);

  const healthScore = scoreStreamHealth({
    format,
    quality,
    subType,
    presentation,
    hasStyledAssSubtitles: input.hasStyledAssSubtitles,
    audioTrackCount: Math.max(audioLangs.length, input.audioTracks?.length ?? 0),
    latencyMs: input.latencyMs,
    serverBonus: input.serverBonus,
  });

  const streamId = input.streamId || makeStreamId(input.addonId, input.server, presentation, quality);

  const labels = deriveServerLabels(input.server, input.serverGroup, input.displayName);

  return {
    streamId,
    url: input.url.trim(),
    format,
    quality,
    codec: input.codec,
    bitrate: input.bitrate,
    releaseTag: input.releaseTag,
    addonId: input.addonId,
    providerAlias: input.providerAlias,
    server: input.server,
    ...(labels.serverGroup ? { serverGroup: labels.serverGroup } : {}),
    displayName: labels.displayName,
    category: input.category,
    subType,
    presentation,
    audioLangs,
    burnedInSubLang,
    headers: { ...(input.headers ?? {}) },
    audioTracks: input.audioTracks && input.audioTracks.length > 0 ? input.audioTracks : undefined,
    inlinePlaylist: input.inlinePlaylist,
    expiresAtMs: input.expiresAtMs,
    healthScore,
    latencyMs: input.latencyMs,
  };
}

export function dedupeAndRankStreams(sources: StreamSource[]): StreamSource[] {
  const byKey = new Map<string, StreamSource>();
  for (const s of sources) {
    if (!s.url || !/^https?:\/\//i.test(s.url)) continue;
    const key = `${s.url}|${s.addonId}|${s.server}|${s.presentation}|${s.category}|${s.quality}`;
    const prev = byKey.get(key);
    if (!prev || s.healthScore > prev.healthScore) byKey.set(key, s);
  }
  return [...byKey.values()].sort((a, b) => b.healthScore - a.healthScore);
}

// ── Subtitle & libass Normalization (Zero-Loss Pipeline) ─────────────────────

const LANG_MAP: Readonly<Record<string, string>> = {
  english: "en", eng: "en", en: "en", "en-us": "en", "en-gb": "en",
  japanese: "ja", jpn: "ja", ja: "ja",
  spanish: "es", español: "es", espanol: "es", spa: "es", es: "es", "es-419": "es", "es-la": "es",
  portuguese: "pt", português: "pt", por: "pt", pt: "pt", "pt-br": "pt",
  french: "fr", français: "fr", fra: "fr", fre: "fr", fr: "fr",
  german: "de", deutsch: "de", deu: "de", ger: "de", ge: "de", de: "de",
  italian: "it", italiano: "it", ita: "it", it: "it",
  arabic: "ar", ara: "ar", ar: "ar",
  russian: "ru", rus: "ru", ru: "ru",
  indonesian: "id", ind: "id", ba: "id", "bahasa indonesia": "id", id: "id",
  malay: "ms", msa: "ms", may: "ms", ms: "ms",
  thai: "th", tha: "th", th: "th",
  vietnamese: "vi", vie: "vi", vi: "vi",
  turkish: "tr", tur: "tr", tr: "tr",
  polish: "pl", pol: "pl", pl: "pl",
  chinese: "zh", zho: "zh", chi: "zh", ch: "zh", zh: "zh",
  korean: "ko", kor: "ko", ko: "ko",
  hindi: "hi", hin: "hi", hi: "hi",
  dutch: "nl", nld: "nl", dut: "nl", nl: "nl",
  swedish: "sv", swe: "sv", sv: "sv",
  romanian: "ro", ron: "ro", rum: "ro", ro: "ro",
  czech: "cs", ces: "cs", cze: "cs", cs: "cs",
  hungarian: "hu", hun: "hu", hu: "hu",
  greek: "el", ell: "el", gre: "el", el: "el",
  ukrainian: "uk", ukr: "uk", uk: "uk",
  hebrew: "he", heb: "he", he: "he",
  tagalog: "tl", tgl: "tl", fil: "tl", tl: "tl",
};

const SUB_FORMAT_RANK: Readonly<Record<SubtitleFormat, number>> = {
  ass: 0,
  ssa: 1,
  vtt: 2,
  srt: 3,
};

export function normalizeSubtitleLanguage(raw?: string | null): string {
  const cleaned = (raw || "").trim().toLowerCase();
  if (!cleaned) return "und";
  if (LANG_MAP[cleaned]) return LANG_MAP[cleaned]!;
  const base = cleaned.replace(/\s*\([^)]*\)\s*/g, "").trim();
  if (LANG_MAP[base]) return LANG_MAP[base]!;
  const prefix = base.split(/[-_\s]/)[0] || "";
  if (LANG_MAP[prefix]) return LANG_MAP[prefix]!;
  return /^[a-z]{2}$/.test(prefix) ? prefix : "und";
}

export function inferSubtitleFormat(url: string, hint?: string | null): SubtitleFormat {
  const h = (hint || "").trim().toLowerCase();
  const cleanUrl = url.split(/[?#]/)[0]?.toLowerCase() ?? "";
  if (h === "ass" || cleanUrl.endsWith(".ass") || h.includes("text/x-ass")) return "ass";
  if (h === "ssa" || cleanUrl.endsWith(".ssa") || h.includes("text/x-ssa")) return "ssa";
  if (h === "srt" || cleanUrl.endsWith(".srt") || h.includes("subrip")) return "srt";
  return "vtt";
}

export function isForcedSubtitleLabel(label: string): boolean {
  const lower = label.toLowerCase();
  return (
    lower.includes("signs") ||
    lower.includes("songs") ||
    lower.includes("forced") ||
    lower.includes("s&s")
  );
}

export function normalizeSubtitleTrack(input: {
  url: string;
  label?: string | null;
  language?: string | null;
  format?: SubtitleFormat | string | null;
  isDefault?: boolean;
  isForced?: boolean;
  addonId?: string;
  sourceAddonId?: string;
  boundStreamId?: string;
  isExternal?: boolean;
  headers?: Record<string, string>;
  fontUrls?: string[];
}): SubtitleTrack | null {
  const url = (input.url || "").trim();
  if (!url || !/^https?:\/\//i.test(url)) return null;
  const label = (input.label || input.language || "Subtitle").trim();
  const lower = label.toLowerCase();
  if (
    lower === "thumbnails" ||
    lower === "thumbnail" ||
    lower === "storyboard" ||
    url.toLowerCase().includes("thumbnails.vtt") ||
    url.toLowerCase().includes("sprite")
  ) {
    return null;
  }

  let language = normalizeSubtitleLanguage(input.language);
  if (language === "und") language = normalizeSubtitleLanguage(label);
  const format = inferSubtitleFormat(url, input.format);
  const isForced = input.isForced ?? isForcedSubtitleLabel(label);
  const addonId = input.addonId ?? input.sourceAddonId;

  return {
    url,
    language,
    label,
    format,
    isDefault: Boolean(input.isDefault),
    isForced,
    addonId,
    sourceAddonId: input.sourceAddonId ?? addonId,
    boundStreamId: input.boundStreamId,
    isExternal: Boolean(input.isExternal),
    headers: { ...(input.headers ?? {}) },
    fontUrls: input.fontUrls && input.fontUrls.length > 0 ? [...new Set(input.fontUrls)] : undefined,
  };
}

/**
 * Zero-loss subtitle deduplication & player-priority ranking:
 * - Dedupes strictly by normalized URL (never collapses distinct tracks sharing `language === "en"`).
 * - Never lets `.vtt`/`.srt` overwrite `.ass`/`.ssa` or strips `fontUrls`/`boundStreamId`.
 * - Ranks provider-native synced tracks ahead of external (`isExternal: true`, e.g. OpenSubtitles),
 *   English full dialogue ahead of forced/signs ahead of other languages, and `.ass` > `.ssa` > `.vtt` > `.srt`.
 */
export function dedupeAndSortSubtitles(tracks: SubtitleTrack[]): SubtitleTrack[] {
  const byUrl = new Map<string, SubtitleTrack>();
  for (const t of tracks) {
    if (!t.url) continue;
    const key = t.url.trim();
    const prev = byUrl.get(key);
    if (!prev) {
      byUrl.set(key, t);
    } else {
      byUrl.set(key, {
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
  return [...byUrl.values()].sort((a, b) => {
    // 1. Provider-native synced subtitles before external subtitles
    const aExt = a.isExternal ? 1 : 0;
    const bExt = b.isExternal ? 1 : 0;
    if (aExt !== bExt) return aExt - bExt;
    // 2. English full dialogue -> English signs/forced -> other languages
    const aEn = a.language === "en" && !a.isForced ? 0 : a.language === "en" ? 1 : 2;
    const bEn = b.language === "en" && !b.isForced ? 0 : b.language === "en" ? 1 : 2;
    if (aEn !== bEn) return aEn - bEn;
    // 3. Styled ASS/SSA ahead of VTT/SRT
    const fmtDiff = (SUB_FORMAT_RANK[a.format] ?? 9) - (SUB_FORMAT_RANK[b.format] ?? 9);
    if (fmtDiff !== 0) return fmtDiff;
    // 4. Default track first
    if (Boolean(a.isDefault) !== Boolean(b.isDefault)) return a.isDefault ? -1 : 1;
    return a.label.localeCompare(b.label);
  });
}

// ── Skip Markers ─────────────────────────────────────────────────────────────

export function normalizeSkipMarker(input: {
  kind: SkipKind;
  startSeconds: number;
  endSeconds: number;
  episodeLengthSeconds?: number;
  source?: string;
}): SkipMarker | null {
  const start = Number(input.startSeconds);
  const end = Number(input.endSeconds);
  if (!Number.isFinite(start) || !Number.isFinite(end)) return null;
  if (start < 0 || end <= start || end - start < 3) return null;
  return {
    kind: input.kind,
    startSeconds: Math.round(start * 100) / 100,
    endSeconds: Math.round(end * 100) / 100,
    episodeLengthSeconds:
      input.episodeLengthSeconds && Number.isFinite(input.episodeLengthSeconds) && input.episodeLengthSeconds > 0
        ? Math.round(input.episodeLengthSeconds * 100) / 100
        : undefined,
    source: input.source,
  };
}

export function dedupeSkipMarkers(markers: SkipMarker[]): SkipMarker[] {
  const seen = new Map<string, SkipMarker>();
  for (const m of markers) {
    const key = `${m.kind}:${Math.round(m.startSeconds)}:${Math.round(m.endSeconds)}`;
    if (!seen.has(key)) seen.set(key, m);
  }
  return [...seen.values()].sort((a, b) => a.startSeconds - b.startSeconds);
}
