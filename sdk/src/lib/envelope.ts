/**
 * Structured Diagnostics, ResourceEnvelope Builder & Progressive Stream Collector
 */

import type {
  CacheHint,
  DiagnosticCode,
  DiagnosticEvent,
  DiagnosticSeverity,
  DiagnosticStage,
  ProgressiveSink,
  ResourceEnvelope,
  SkipMarker,
  StreamBundle,
  StreamSource,
  SubtitleTrack,
} from "../../sdk";
import { dedupeAndRankStreams, dedupeAndSortSubtitles, dedupeSkipMarkers } from "./media";

export function makeDiagnostic(
  code: DiagnosticCode,
  stage: DiagnosticStage,
  message: string,
  extra: Partial<Omit<DiagnosticEvent, "code" | "stage" | "message">> = {}
): DiagnosticEvent {
  const severity: DiagnosticSeverity =
    extra.severity ??
    (code === "OK" || code === "CACHE_HIT" || code === "CACHE_STALE"
      ? "info"
      : code === "NO_SERVERS" || code === "NO_MATCH" || code === "PARTIAL" || code === "NOT_FOUND"
        ? "warn"
        : "error");

  return {
    code,
    severity,
    stage,
    message,
    addonId: extra.addonId,
    resource: extra.resource,
    server: extra.server,
    extractor: extra.extractor,
    url: extra.url,
    httpStatus: extra.httpStatus,
    elapsedMs: extra.elapsedMs,
    retryable: extra.retryable ?? false,
    hint: extra.hint,
  };
}

export function createEnvelope<T>(
  data: T,
  opts: {
    startedAtMs: number;
    cache?: CacheHint;
    diagnostics?: DiagnosticEvent[];
    partial?: boolean;
  }
): ResourceEnvelope<T> {
  return {
    data,
    cache: opts.cache,
    diagnostics: opts.diagnostics ?? [],
    partial: opts.partial,
    elapsedMs: Math.max(0, Date.now() - opts.startedAtMs),
  };
}

export interface StreamCollector {
  emitSource(source: StreamSource): void;
  emitSubtitle(subtitle: SubtitleTrack): void;
  emitSkip(marker: SkipMarker): void;
  emitDiagnostic(event: DiagnosticEvent): void;
  emitProgress(stage: string, completed: number, total?: number): void;
  diag(
    code: DiagnosticCode,
    stage: DiagnosticStage,
    message: string,
    extra?: Partial<Omit<DiagnosticEvent, "code" | "stage" | "message">>
  ): void;
  sourceCount(): number;
  finalize(cache?: CacheHint): ResourceEnvelope<StreamBundle>;
}

export function createStreamCollector(addonId: string, sink?: ProgressiveSink): StreamCollector {
  const startedAt = Date.now();
  const sources: StreamSource[] = [];
  const subtitles: SubtitleTrack[] = [];
  const skipMarkers: SkipMarker[] = [];
  const diagnostics: DiagnosticEvent[] = [];
  const emittedSourceKeys = new Set<string>();
  const emittedSubUrls = new Set<string>();
  const emittedSkipKeys = new Set<string>();

  const safeEmit = (fn: () => void): void => {
    if (!sink) return;
    try {
      fn();
    } catch {
      // Never allow a faulty host listener to break extraction
    }
  };

  return {
    emitSource(source) {
      if (!source.url) return;
      const key = `${source.url}|${source.addonId}|${source.server}|${source.presentation}|${source.category}|${source.quality}`;
      sources.push(source);
      if (!emittedSourceKeys.has(key)) {
        emittedSourceKeys.add(key);
        safeEmit(() => sink?.emit({ type: "source", source }));
      }
    },

    emitSubtitle(subtitle) {
      if (!subtitle.url) return;
      subtitles.push(subtitle);
      if (!emittedSubUrls.has(subtitle.url)) {
        emittedSubUrls.add(subtitle.url);
        safeEmit(() => sink?.emit({ type: "subtitle", subtitle }));
      }
    },

    emitSkip(marker) {
      const key = `${marker.kind}:${Math.round(marker.startSeconds)}:${Math.round(marker.endSeconds)}`;
      skipMarkers.push(marker);
      if (!emittedSkipKeys.has(key)) {
        emittedSkipKeys.add(key);
        safeEmit(() => sink?.emit({ type: "skip", marker }));
      }
    },

    emitDiagnostic(event) {
      const enriched = event.addonId ? event : { ...event, addonId };
      diagnostics.push(enriched);
      safeEmit(() => sink?.emit({ type: "diagnostic", diagnostic: enriched }));
    },

    emitProgress(stage, completed, total) {
      safeEmit(() => sink?.emit({ type: "progress", stage, completed, total }));
    },

    diag(code, stage, message, extra = {}) {
      this.emitDiagnostic(makeDiagnostic(code, stage, message, { addonId, resource: "streams", ...extra }));
    },

    sourceCount() {
      return sources.length;
    },

    finalize(cache) {
      const rankedSources = dedupeAndRankStreams(sources);
      const cleanSubs = dedupeAndSortSubtitles(subtitles);
      const cleanSkips = dedupeSkipMarkers(skipMarkers);
      const hasErrors = diagnostics.some((d) => d.severity === "error");
      return {
        data: { sources: rankedSources, subtitles: cleanSubs, skipMarkers: cleanSkips },
        cache,
        diagnostics,
        partial: rankedSources.length > 0 && hasErrors,
        elapsedMs: Math.max(0, Date.now() - startedAt),
      };
    },
  };
}
