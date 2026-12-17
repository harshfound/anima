import {
  defineAddon,
  type DiagnosticEvent,
  type ResourceEnvelope,
  type SettingField,
  type SkipKind,
  type SkipMarker,
  type SkipRequest,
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
import { dedupeSkipMarkers, normalizeSkipMarker } from "../../lib/media";
import { isCircuitOpen, recordCircuitFailure, recordCircuitSuccess } from "../../lib/net";

const ADDON_ID = "aniskip";
const BAKED_ANISKIP = ["https://api.aniskip.com"] as const;
const BAKED_INTRODB = ["https://api.introdb.app"] as const;

interface AniSkipSettings extends Record<string, unknown> {
  aniskipBaseUrl: string;
  introdbBaseUrl: string;
  enableIntroDbFallback: boolean;
  cacheHours: number;
  timeoutMs: number;
}

const DEFAULT_SETTINGS: AniSkipSettings = {
  aniskipBaseUrl: "",
  introdbBaseUrl: "",
  enableIntroDbFallback: true,
  cacheHours: 12,
  timeoutMs: 4_000,
};

function mapAniSkipType(raw: string): SkipKind | null {
  switch ((raw || "").toLowerCase()) {
    case "op": return "intro";
    case "ed": return "outro";
    case "recap": return "recap";
    case "mixed-op": return "mixed_intro";
    case "mixed-ed": return "mixed_outro";
    default: return null;
  }
}

async function queryAniSkip(
  malId: number,
  epNum: number,
  epLen: number,
  settings: AniSkipSettings,
  opts: { cancelToken?: string; budgetMs?: number; startedAtMs: number; diagnostics: DiagnosticEvent[] }
): Promise<SkipMarker[]> {
  const origins = resolveMirrors("aniskip", BAKED_ANISKIP, settings.aniskipBaseUrl);
  for (const origin of origins) {
    const circuitKey = `aniskip:${origin}`;
    if (isCircuitOpen(circuitKey)) continue;

    const url =
      `${origin}/v2/skip-times/${malId}/${encodeURIComponent(String(epNum))}` +
      `?types=op&types=ed&types=recap&types=mixed-op&types=mixed-ed&episodeLength=${epLen}`;
    const res = await httpText(url, {
      headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
      timeoutMs: computeBudgetedTimeout(settings.timeoutMs, opts.budgetMs, opts.startedAtMs),
      cancelToken: opts.cancelToken,
    });

    if (res.status === 404) {
      recordCircuitSuccess(circuitKey);
      return [];
    }
    if (!res.ok || !res.body) {
      const classified = classifyHttpFailure(res);
      if (res.status === 429 || res.status >= 500 || res.status === 0) {
        recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
      }
      opts.diagnostics.push(
        makeDiagnostic(classified.code, "skip", `AniSkip returned HTTP ${res.status}`, {
          addonId: ADDON_ID,
          resource: "skip",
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
      const parsed = JSON.parse(res.body) as {
        found?: boolean;
        results?: Array<{
          skipType?: string;
          episodeLength?: number;
          interval?: { startTime?: number; endTime?: number };
        }>;
      };
      if (!parsed.found || !Array.isArray(parsed.results)) return [];
      const markers: SkipMarker[] = [];
      for (const r of parsed.results) {
        const kind = mapAniSkipType(r.skipType || "");
        if (!kind || !r.interval) continue;
        const norm = normalizeSkipMarker({
          kind,
          startSeconds: r.interval.startTime ?? -1,
          endSeconds: r.interval.endTime ?? -1,
          episodeLengthSeconds: r.episodeLength,
          source: "aniskip",
        });
        if (norm) markers.push(norm);
      }
      return dedupeSkipMarkers(markers);
    } catch {
      opts.diagnostics.push(
        makeDiagnostic("MALFORMED_RESPONSE", "skip", "AniSkip returned invalid JSON", {
          addonId: ADDON_ID,
          resource: "skip",
          url,
        })
      );
      return [];
    }
  }
  return [];
}

async function queryIntroDb(
  imdbId: string,
  seasonNumber: number,
  episodeNumber: number,
  settings: AniSkipSettings,
  opts: { cancelToken?: string; budgetMs?: number; startedAtMs: number; diagnostics: DiagnosticEvent[] }
): Promise<SkipMarker[]> {
  const cleanImdb = imdbId.trim();
  if (!/^tt\d+$/i.test(cleanImdb)) return [];
  const origins = resolveMirrors("introdb", BAKED_INTRODB, settings.introdbBaseUrl);

  for (const origin of origins) {
    const circuitKey = `introdb:${origin}`;
    if (isCircuitOpen(circuitKey)) continue;

    const url = `${origin}/intro?imdb_id=${encodeURIComponent(cleanImdb)}&season=${seasonNumber}&episode=${episodeNumber}`;
    const res = await httpText(url, {
      headers: { Accept: "application/json", "User-Agent": BROWSER_USER_AGENT },
      timeoutMs: computeBudgetedTimeout(settings.timeoutMs, opts.budgetMs, opts.startedAtMs),
      cancelToken: opts.cancelToken,
    });

    if (res.status === 404) {
      recordCircuitSuccess(circuitKey);
      return [];
    }
    if (!res.ok || !res.body) {
      if (res.status === 429 || res.status >= 500 || res.status === 0) {
        recordCircuitFailure(circuitKey, { threshold: 3, cooldownMs: 30_000 });
      }
      continue;
    }

    recordCircuitSuccess(circuitKey);
    try {
      const parsed = JSON.parse(res.body) as {
        start_sec?: number;
        end_sec?: number;
        start_ms?: number;
        end_ms?: number;
      };
      const start =
        typeof parsed.start_sec === "number"
          ? parsed.start_sec
          : typeof parsed.start_ms === "number"
            ? parsed.start_ms / 1000
            : -1;
      const end =
        typeof parsed.end_sec === "number"
          ? parsed.end_sec
          : typeof parsed.end_ms === "number"
            ? parsed.end_ms / 1000
            : -1;
      const norm = normalizeSkipMarker({
        kind: "intro",
        startSeconds: start,
        endSeconds: end,
        source: "introdb",
      });
      return norm ? [norm] : [];
    } catch {
      return [];
    }
  }
  return [];
}

export default defineAddon({
  apiVersion: 1,
  id: ADDON_ID,
  name: "AniSkip",
  version: "1.1.0",
  resources: ["skip"],
  idPrefixes: ["anilist:", "mal:", "kitsu:", "imdb:", "tvdb:", "tmdb:"],

  getSettingsSchema(): SettingField[] {
    return [
      { key: "enableIntroDbFallback", label: "Enable IntroDB IMDb Fallback", type: "toggle", default: true, group: "general" },
      { key: "cacheHours", label: "Skip Marker Cache (hours)", type: "number", default: 12, min: 1, max: 72, group: "cache" },
      { key: "aniskipBaseUrl", label: "AniSkip URL Override", type: "text", default: "", group: "network" },
      { key: "introdbBaseUrl", label: "IntroDB URL Override", type: "text", default: "", group: "network" },
    ];
  },

  async getSkipMarkers(req: SkipRequest): Promise<ResourceEnvelope<SkipMarker[]>> {
    const startedAt = Date.now();
    const settings = readSettings(DEFAULT_SETTINGS, req.settings);
    const diagnostics: DiagnosticEvent[] = [];

    const malId = resolveNamespaceId(req.id, req.ids, "mal");
    const imdbId = resolveNamespaceId(req.id, req.ids, "imdb");
    const epNum = Math.max(1, Math.trunc(req.episodeNumber || 1));
    const epLen = Math.max(0, Math.round(req.episodeLengthSeconds ?? 0));

    if (typeof malId !== "number" && typeof imdbId !== "string") {
      diagnostics.push(
        makeDiagnostic("ID_UNMAPPED", "skip", `AniSkip/IntroDB requires a MAL or IMDb ID for "${req.id}"`, {
          addonId: ADDON_ID,
          resource: "skip",
        })
      );
      return createEnvelope([], { startedAtMs: startedAt, diagnostics });
    }

    const ttlMs = settings.cacheHours * 60 * 60_000;
    const cacheKey = `aniskip:m${malId ?? "none"}:i${imdbId ?? "none"}:ep${epNum}`;

    const { value, cache } = await withSwrCache<SkipMarker[]>(
      {
        key: cacheKey,
        ttlMs,
        staleWhileRevalidateMs: ttlMs * 3,
        allowStale: req.allowStale,
        shouldCache: (arr) => arr.length > 0,
      },
      async () => {
        if (isCancelled(req.cancelToken)) return [];

        let markers: SkipMarker[] = [];
        if (typeof malId === "number") {
          markers = await queryAniSkip(malId, epNum, epLen, settings, {
            cancelToken: req.cancelToken,
            budgetMs: req.budgetMs,
            startedAtMs: startedAt,
            diagnostics,
          });
        }

        if (markers.length === 0 && settings.enableIntroDbFallback && typeof imdbId === "string") {
          markers = await queryIntroDb(imdbId, 1, epNum, settings, {
            cancelToken: req.cancelToken,
            budgetMs: req.budgetMs,
            startedAtMs: startedAt,
            diagnostics,
          });
        }

        return dedupeSkipMarkers(markers);
      }
    );

    return createEnvelope(value, { startedAtMs: startedAt, cache, diagnostics });
  },
});
