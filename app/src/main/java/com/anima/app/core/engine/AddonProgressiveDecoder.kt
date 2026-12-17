package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.UUID

internal class AddonProgressiveDecoder(
    private val json: Json,
) {
    private val log = Logger.withTag("AddonRuntime")

    fun newCancelToken(): String = UUID.randomUUID().toString()

    fun jsonQuote(value: String): String =
        json.encodeToString(String.serializer(), value)

    fun sourceDedupKey(s: StreamSource): String =
        "${s.url}|${s.addonId}|${s.server}|${s.presentation}|${s.category.wireValue}|${s.quality}"

    fun buildReqObject(
        settingsJson: String,
        cancelToken: String,
        budgetMs: Long,
        allowStale: Boolean,
        block: JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val parsedSettings = runCatching {
            json.parseToJsonElement(settingsJson.ifBlank { "{}" }).jsonObject
        }.getOrNull() ?: buildJsonObject {}

        return buildJsonObject {
            put("settings", parsedSettings)
            put("cancelToken", cancelToken)
            put("budgetMs", budgetMs)
            put("allowStale", allowStale)
            block()
        }
    }

    fun parseProgressiveEvent(eventJson: String, addonId: String): ProgressiveEvent? =
        runCatching {
            val obj = json.parseToJsonElement(eventJson).jsonObject
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull ?: return null
            when (type) {
                "source" -> {
                    val elem = obj["source"] ?: return null
                    val source = json.decodeFromJsonElement(StreamSource.serializer(), elem)
                    ProgressiveEvent.Source(
                        if (source.addonId.isBlank()) source.copy(addonId = addonId) else source,
                    )
                }
                "subtitle" -> {
                    val elem = obj["subtitle"] ?: return null
                    val sub = json.decodeFromJsonElement(SubtitleTrack.serializer(), elem)
                    ProgressiveEvent.Subtitle(
                        if (sub.addonId.isNullOrBlank()) sub.copy(addonId = addonId) else sub,
                    )
                }
                "skip" -> {
                    val elem = obj["marker"] ?: return null
                    val marker = json.decodeFromJsonElement(SkipMarker.serializer(), elem)
                    ProgressiveEvent.Skip(marker = marker, addonId = addonId)
                }
                "diagnostic" -> {
                    val elem = obj["diagnostic"] ?: return null
                    val diag = json.decodeFromJsonElement(DiagnosticEvent.serializer(), elem)
                    ProgressiveEvent.Diagnostic(
                        if (diag.addonId.isNullOrBlank()) diag.copy(addonId = addonId) else diag,
                    )
                }
                "progress" -> {
                    val stage = (obj["stage"] as? JsonPrimitive)?.contentOrNull ?: "extract"
                    val completed = (obj["completed"] as? JsonPrimitive)?.intOrNull ?: 0
                    val total = (obj["total"] as? JsonPrimitive)?.intOrNull
                    ProgressiveEvent.Progress(addonId = addonId, stage = stage, completed = completed, total = total)
                }
                else -> null
            }
        }.onFailure { err ->
            log.w(err) { "Failed to decode ProgressiveEvent from $addonId" }
        }.getOrNull()
}
