package com.anima.app.core.engine

import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.DiagnosticSeverity
import com.anima.app.core.model.DiagnosticStage
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.StreamBundle
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.CancelTokenRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put
import java.util.Collections

internal class AddonStreamRunner(
    private val sessionPool: AddonSessionPool,
    private val decoder: AddonProgressiveDecoder,
    private val cancelTokenRegistry: CancelTokenRegistry,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val budgetGraceMs: Long,
) {
    fun streamStreams(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Flow<ProgressiveEvent> = callbackFlow {
        val cancelToken = decoder.newCancelToken()
        val startedMs = System.currentTimeMillis()
        val emittedSourceKeys = Collections.synchronizedSet(HashSet<String>())
        val emittedSubUrls = Collections.synchronizedSet(HashSet<String>())
        val emittedSkipKeys = Collections.synchronizedSet(HashSet<String>())

        val job = launch {
            try {
                val req = decoder.buildReqObject(settingsJson, cancelToken, budgetMs, allowStale) {
                    put("anime", json.encodeToJsonElement(AnimeIdentity.serializer(), anime))
                    put("episode", json.encodeToJsonElement(EpisodeRef.serializer(), episode))
                    put("category", category.wireValue)
                }
                val raw = sessionPool.withSession(addonId, bundleSource) { session ->
                    session.invoke(
                        methodName = "resolveStreams",
                        reqJson = req.toString(),
                        timeoutMs = budgetMs + budgetGraceMs,
                        cancelToken = cancelToken,
                        onSinkEventJson = { evJson ->
                            val ev = decoder.parseProgressiveEvent(evJson, addonId) ?: return@invoke
                            when (ev) {
                                is ProgressiveEvent.Source ->
                                    if (emittedSourceKeys.add(decoder.sourceDedupKey(ev.source))) trySend(ev)
                                is ProgressiveEvent.Subtitle ->
                                    if (emittedSubUrls.add(ev.subtitle.url.trim())) trySend(ev)
                                is ProgressiveEvent.Skip -> {
                                    val m = ev.marker
                                    if (emittedSkipKeys.add("${m.kind}|${m.startSeconds}|${m.endSeconds}")) trySend(ev)
                                }
                                else -> trySend(ev)
                            }
                        },
                    )
                }

                val envelope = json.decodeFromString(
                    ResourceEnvelope.serializer(StreamBundle.serializer()),
                    raw,
                )
                envelope.data.sources.forEach { s ->
                    if (emittedSourceKeys.add(decoder.sourceDedupKey(s))) trySend(ProgressiveEvent.Source(s))
                }
                envelope.data.subtitles.forEach { sub ->
                    if (emittedSubUrls.add(sub.url.trim())) trySend(ProgressiveEvent.Subtitle(sub))
                }
                envelope.data.skipMarkers.forEach { m ->
                    if (emittedSkipKeys.add("${m.kind}|${m.startSeconds}|${m.endSeconds}")) {
                        trySend(ProgressiveEvent.Skip(m, addonId = addonId))
                    }
                }
                envelope.diagnostics.forEach { diag ->
                    trySend(
                        ProgressiveEvent.Diagnostic(
                            if (diag.addonId.isNullOrBlank()) diag.copy(addonId = addonId) else diag,
                        ),
                    )
                }
                trySend(
                    ProgressiveEvent.AddonCompleted(
                        addonId = addonId,
                        elapsedMs = envelope.elapsedMs.takeIf { it > 0L }
                            ?: (System.currentTimeMillis() - startedMs),
                    ),
                )
            } catch (t: Throwable) {
                if (t is CancellationException && t !is TimeoutCancellationException) throw t
                val elapsed = System.currentTimeMillis() - startedMs
                val code = when {
                    t is TimeoutCancellationException -> {
                        cancelTokenRegistry.cancel(cancelToken)
                        DiagnosticCode.BUDGET_EXCEEDED
                    }
                    cancelTokenRegistry.isCancelled(cancelToken) -> DiagnosticCode.CANCELLED
                    else -> DiagnosticCode.INTERNAL_ERROR
                }
                trySend(
                    ProgressiveEvent.Diagnostic(
                        DiagnosticEvent(
                            code = code,
                            severity = DiagnosticSeverity.ERROR,
                            stage = DiagnosticStage.COMPOSE,
                            message = t.message ?: code.name,
                            addonId = addonId,
                            resource = "streams",
                            elapsedMs = elapsed,
                            retryable = code == DiagnosticCode.BUDGET_EXCEEDED,
                        ),
                    ),
                )
                trySend(
                    ProgressiveEvent.AddonCompleted(
                        addonId = addonId,
                        elapsedMs = elapsed,
                        error = t.message ?: code.name,
                    ),
                )
            } finally {
                close()
            }
        }

        awaitClose {
            cancelTokenRegistry.cancel(cancelToken)
            job.cancel()
        }
    }.flowOn(ioDispatcher)

    fun streamSubtitles(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String>,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Flow<ProgressiveEvent> = callbackFlow {
        val cancelToken = decoder.newCancelToken()
        val startedMs = System.currentTimeMillis()
        val emittedSubUrls = Collections.synchronizedSet(HashSet<String>())

        val job = launch {
            try {
                val req = decoder.buildReqObject(settingsJson, cancelToken, budgetMs, allowStale) {
                    put("anime", json.encodeToJsonElement(AnimeIdentity.serializer(), anime))
                    put("episode", json.encodeToJsonElement(EpisodeRef.serializer(), episode))
                    put(
                        "preferredLanguages",
                        json.encodeToJsonElement(ListSerializer(String.serializer()), preferredLanguages),
                    )
                }
                val raw = sessionPool.withSession(addonId, bundleSource) { session ->
                    session.invoke(
                        methodName = "resolveSubtitles",
                        reqJson = req.toString(),
                        timeoutMs = budgetMs + budgetGraceMs,
                        cancelToken = cancelToken,
                        onSinkEventJson = { evJson ->
                            val ev = decoder.parseProgressiveEvent(evJson, addonId) ?: return@invoke
                            if (ev is ProgressiveEvent.Subtitle) {
                                if (emittedSubUrls.add(ev.subtitle.url.trim())) trySend(ev)
                            } else {
                                trySend(ev)
                            }
                        },
                    )
                }
                val envelope = json.decodeFromString(
                    ResourceEnvelope.serializer(ListSerializer(SubtitleTrack.serializer())),
                    raw,
                )
                envelope.data.forEach { sub ->
                    if (emittedSubUrls.add(sub.url.trim())) trySend(ProgressiveEvent.Subtitle(sub))
                }
                envelope.diagnostics.forEach { diag ->
                    trySend(
                        ProgressiveEvent.Diagnostic(
                            if (diag.addonId.isNullOrBlank()) diag.copy(addonId = addonId) else diag,
                        ),
                    )
                }
                trySend(
                    ProgressiveEvent.AddonCompleted(
                        addonId = addonId,
                        elapsedMs = envelope.elapsedMs.takeIf { it > 0L }
                            ?: (System.currentTimeMillis() - startedMs),
                    ),
                )
            } catch (t: Throwable) {
                if (t is CancellationException && t !is TimeoutCancellationException) throw t
                val elapsed = System.currentTimeMillis() - startedMs
                trySend(
                    ProgressiveEvent.AddonCompleted(
                        addonId = addonId,
                        elapsedMs = elapsed,
                        error = t.message ?: "INTERNAL_ERROR",
                    ),
                )
            } finally {
                close()
            }
        }

        awaitClose {
            cancelTokenRegistry.cancel(cancelToken)
            job.cancel()
        }
    }.flowOn(ioDispatcher)
}
