package com.anima.app.core.engine

import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.HttpFetchRawResponse
import com.anima.app.core.network.HttpFetchRequest
import com.anima.app.core.network.SsrfBlockedException
import com.anima.app.core.network.WebViewChallengeOptions
import com.dokar.quickjs.binding.JsObject
import com.dokar.quickjs.binding.toJsObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import org.jsoup.Jsoup
import java.net.SocketTimeoutException
import java.util.concurrent.TimeoutException
import java.util.Locale

internal class HostHttpTranslator(
    private val httpExecutor: AnimaCronetHttpExecutor,
    private val cancelTokenRegistry: CancelTokenRegistry,
    private val json: Json,
) {
    data class HttpInput(
        val url: String,
        val method: String = "GET",
        val headers: Map<String, String> = emptyMap(),
        val body: String? = null,
        val timeoutMs: Long = 10_000L,
        val followRedirects: Boolean = true,
        val transport: String = "auto",
        val responseType: String = "utf8",
        val cancelToken: String? = null,
    )

    suspend fun executeHttpRequest(input: HttpInput): JsObject =
        withContext(Dispatchers.IO) {
            val startedMs = System.currentTimeMillis()
            if (cancelTokenRegistry.isCancelled(input.cancelToken)) {
                return@withContext errorResponse(status = 499, url = input.url, elapsedMs = 0L)
            }

            val request = HttpFetchRequest(
                url = input.url,
                method = input.method,
                headers = input.headers,
                body = input.body,
                timeoutMs = input.timeoutMs.coerceIn(500L, 30_000L),
                followRedirects = input.followRedirects,
                useCookieJar = true,
                transport = input.transport,
                cancelToken = input.cancelToken,
            )

            val raw = try {
                httpExecutor.execute(request)
            } catch (err: Throwable) {
                if (err is SsrfBlockedException) throw err
                if (err is CancellationException &&
                    err !is TimeoutCancellationException &&
                    !cancelTokenRegistry.isCancelled(input.cancelToken)
                ) {
                    throw err
                }
                val elapsed = (System.currentTimeMillis() - startedMs).coerceAtLeast(0L)
                val status = when {
                    cancelTokenRegistry.isCancelled(input.cancelToken) -> 499
                    err is CancellationException -> 499
                    err is TimeoutCancellationException ||
                        err is SocketTimeoutException ||
                        err is TimeoutException ||
                        err.message?.contains("timeout", ignoreCase = true) == true -> 504
                    else -> 0
                }
                return@withContext errorResponse(status = status, url = input.url, elapsedMs = elapsed)
            }

            toJsResponseObject(raw, input.responseType)
        }

    fun selectHtmlElements(html: String, cssSelector: String): List<JsObject> {
        val doc = Jsoup.parse(html)
        return doc.select(cssSelector).map { el ->
            val attrs = linkedMapOf<String, String>()
            for (attr in el.attributes()) {
                attrs[attr.key] = attr.value
            }
            mapOf(
                "tag" to el.tagName().lowercase(Locale.ROOT),
                "text" to el.text(),
                "html" to el.html(),
                "attrs" to attrs.toJsObject(),
            ).toJsObject()
        }
    }

    fun parseHttpRequest(url: String, optionsArg: Any?): HttpInput {
        if (optionsArg == null) return HttpInput(url = url)
        val obj = parseTopLevelJsonElement(optionsArg).jsonObject
        val method = (obj["method"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: "GET"
        val headersObj = obj["headers"] as? JsonObject
        val headers = headersObj?.entries
            ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }
            ?.toMap()
            .orEmpty()
        val body = obj["body"]?.let { el ->
            when (el) {
                is JsonNull -> null
                is JsonPrimitive -> el.contentOrNull
                else -> el.toString()
            }
        }
        val timeoutMs = (obj["timeoutMs"] as? JsonPrimitive)?.doubleOrNull?.toLong() ?: 10_000L
        val followRedirects = (obj["followRedirects"] as? JsonPrimitive)?.booleanOrNull ?: true
        val transport = (obj["transport"] as? JsonPrimitive)?.contentOrNull ?: "auto"
        val responseType = (obj["responseType"] as? JsonPrimitive)?.contentOrNull ?: "utf8"
        val cancelToken = (obj["cancelToken"] as? JsonPrimitive)?.contentOrNull

        return HttpInput(
            url = url,
            method = method,
            headers = headers,
            body = body,
            timeoutMs = timeoutMs,
            followRedirects = followRedirects,
            transport = transport,
            responseType = responseType,
            cancelToken = cancelToken,
        )
    }

    fun parseWebViewChallengeOptions(raw: Any?): WebViewChallengeOptions {
        if (raw == null) return WebViewChallengeOptions()
        val obj = runCatching { parseTopLevelJsonElement(raw).jsonObject }.getOrNull()
            ?: return WebViewChallengeOptions()
        return WebViewChallengeOptions(
            timeoutMs = (obj["timeoutMs"] as? JsonPrimitive)?.intOrNull?.toLong() ?: 15_000L,
            userAgent = (obj["userAgent"] as? JsonPrimitive)?.contentOrNull,
            waitForCookie = (obj["waitForCookie"] as? JsonPrimitive)?.contentOrNull,
            waitForSelector = (obj["waitForSelector"] as? JsonPrimitive)?.contentOrNull,
        )
    }

    fun toJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is JsonElement -> value
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject(
            value.entries.mapNotNull { (k, v) ->
                val key = k?.toString() ?: return@mapNotNull null
                key to toJsonElement(v)
            }.toMap(),
        )
        is Iterable<*> -> JsonArray(value.map { toJsonElement(it) })
        is Array<*> -> JsonArray(value.map { toJsonElement(it) })
        else -> JsonPrimitive(value.toString())
    }

    private fun toJsResponseObject(raw: HttpFetchRawResponse, responseType: String): JsObject {
        val isBase64 = responseType.equals("base64", ignoreCase = true)
        val b64 = if (isBase64) EngineCrypto.base64Encode(raw.bodyBytes) else ""
        val text = if (!isBase64) raw.bodyBytes.decodeToString() else ""
        return mapOf(
            "ok" to raw.ok,
            "status" to raw.status,
            "url" to raw.finalUrl,
            "headers" to raw.headers.toJsObject(),
            "body" to text,
            "bodyBase64" to b64,
            "elapsedMs" to raw.latencyMs,
        ).toJsObject()
    }

    private fun errorResponse(status: Int, url: String, elapsedMs: Long): JsObject = mapOf(
        "ok" to false,
        "status" to status,
        "url" to url,
        "headers" to emptyMap<String, String>().toJsObject(),
        "body" to "",
        "bodyBase64" to "",
        "elapsedMs" to elapsedMs,
    ).toJsObject()

    private fun parseTopLevelJsonElement(value: Any?): JsonElement = when (value) {
        is String -> {
            val trimmed = value.trim()
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                runCatching { json.parseToJsonElement(trimmed) }.getOrElse { JsonPrimitive(value) }
            } else {
                JsonPrimitive(value)
            }
        }
        else -> toJsonElement(value)
    }
}
