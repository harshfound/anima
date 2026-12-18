package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.anima.app.core.network.NoOpCfChallengeSolver
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.define
import com.dokar.quickjs.binding.toJsObject
import kotlinx.serialization.json.Json
import java.util.Locale

/**
 * Implements Anima `globalThis.AnimaHost` (`apiVersion = 1`) inside QuickJS,
 * delegating HTTP/HTML/JSON marshalling to [HostHttpTranslator].
 */
internal class AnimaHostBridge(
    private val addonId: String,
    httpExecutor: AnimaCronetHttpExecutor,
    private val swrCacheStore: SwrCacheStore = SwrCacheStore(),
    private val mirrorRegistryManager: MirrorRegistryManager? = null,
    private val cfChallengeSolver: CfChallengeSolver = NoOpCfChallengeSolver,
    private val cancelTokenRegistry: CancelTokenRegistry = CancelTokenRegistry(),
    json: Json = defaultJson,
) {
    private val log = Logger.withTag("AnimaHostBridge")
    private val translator = HostHttpTranslator(httpExecutor, cancelTokenRegistry, json)

    fun attach(quickJs: QuickJs) {
        quickJs.define("AnimaHost") {
            property("apiVersion") {
                getter { HOST_API_VERSION }
            }

            property("capabilities") {
                getter {
                    mapOf(
                        "apiVersion" to HOST_API_VERSION,
                        "platform" to "android-quickjs",
                        "supportsHttp2" to true,
                        "supportsSwrCache" to true,
                        "supportsMirrors" to true,
                        "supportsWebView" to cfChallengeSolver.available,
                        "supportsProgressiveSinks" to true,
                    ).toJsObject()
                }
            }

            define("http") {
                asyncFunction("request") { args ->
                    val url = args.getOrNull(0)?.toString()
                        ?: throw IllegalArgumentException("AnimaHost.http.request requires url")
                    translator.executeHttpRequest(translator.parseHttpRequest(url, args.getOrNull(1)))
                }
            }

            define("crypto") {
                function("aesDecryptUtf8") { args ->
                    EngineCrypto.aesDecryptBase64ToUtf8(
                        cipherBase64 = args.getOrNull(0)?.toString()
                            ?: throw IllegalArgumentException("aesDecryptUtf8 requires cipherBase64"),
                        keyBase64 = args.getOrNull(1)?.toString()
                            ?: throw IllegalArgumentException("aesDecryptUtf8 requires keyBase64"),
                        ivBase64 = args.getOrNull(2)?.toString().orEmpty(),
                        mode = args.getOrNull(3)?.toString()?.takeIf { it.isNotBlank() } ?: "AES-CBC",
                    )
                }

                function("aesDecryptBase64") { args ->
                    val decrypted = EngineCrypto.aesDecryptBase64ToBytes(
                        cipherBase64 = args.getOrNull(0)?.toString()
                            ?: throw IllegalArgumentException("aesDecryptBase64 requires cipherBase64"),
                        keyBase64 = args.getOrNull(1)?.toString()
                            ?: throw IllegalArgumentException("aesDecryptBase64 requires keyBase64"),
                        ivBase64 = args.getOrNull(2)?.toString().orEmpty(),
                        mode = args.getOrNull(3)?.toString()?.takeIf { it.isNotBlank() } ?: "AES-CBC",
                    )
                    EngineCrypto.base64Encode(decrypted)
                }

                function("aesEncryptBase64") { args ->
                    EngineCrypto.aesEncryptBase64(
                        plainBase64 = args.getOrNull(0)?.toString()
                            ?: throw IllegalArgumentException("aesEncryptBase64 requires plainBase64"),
                        keyBase64 = args.getOrNull(1)?.toString()
                            ?: throw IllegalArgumentException("aesEncryptBase64 requires keyBase64"),
                        ivBase64 = args.getOrNull(2)?.toString().orEmpty(),
                        mode = args.getOrNull(3)?.toString()?.takeIf { it.isNotBlank() } ?: "AES-GCM",
                    )
                }

                function("hashUtf8") { args ->
                    val algo = args.getOrNull(0)?.toString() ?: "SHA-256"
                    val input = args.getOrNull(1)?.toString().orEmpty()
                    val enc = args.getOrNull(2)?.toString()?.takeIf { it.isNotBlank() } ?: "hex"
                    EngineCrypto.hash(algo, input.encodeToByteArray(), enc)
                }

                function("hashBase64") { args ->
                    val algo = args.getOrNull(0)?.toString() ?: "SHA-256"
                    val inputB64 = args.getOrNull(1)?.toString().orEmpty()
                    val enc = args.getOrNull(2)?.toString()?.takeIf { it.isNotBlank() } ?: "hex"
                    EngineCrypto.hash(algo, EngineCrypto.base64Decode(inputB64), enc)
                }

                function("hmacSha256") { args ->
                    val secret = args.getOrNull(0)?.toString().orEmpty()
                    val msg = args.getOrNull(1)?.toString().orEmpty()
                    val enc = args.getOrNull(2)?.toString()?.takeIf { it.isNotBlank() } ?: "hex"
                    EngineCrypto.hmac("HmacSHA256", secret.encodeToByteArray(), msg.encodeToByteArray(), enc)
                }

                function("pbkdf2Sha256Base64") { args ->
                    EngineCrypto.pbkdf2Sha256Base64(
                        passwordB64 = args.getOrNull(0)?.toString()
                            ?: throw IllegalArgumentException("pbkdf2Sha256Base64 requires passwordBase64"),
                        saltB64 = args.getOrNull(1)?.toString()
                            ?: throw IllegalArgumentException("pbkdf2Sha256Base64 requires saltBase64"),
                        iterations = (args.getOrNull(2) as? Number)?.toInt()
                            ?: throw IllegalArgumentException("pbkdf2Sha256Base64 requires iterations"),
                        keyLengthBytes = (args.getOrNull(3) as? Number)?.toInt()
                            ?: throw IllegalArgumentException("pbkdf2Sha256Base64 requires keyLengthBytes"),
                    )
                }

                function("hkdfSha256Base64") { args ->
                    EngineCrypto.hkdfSha256Base64(
                        ikmBase64 = args.getOrNull(0)?.toString()
                            ?: throw IllegalArgumentException("hkdfSha256Base64 requires ikmBase64"),
                        saltBase64 = args.getOrNull(1)?.toString().orEmpty(),
                        infoUtf8 = args.getOrNull(2)?.toString().orEmpty(),
                        keyLengthBytes = (args.getOrNull(3) as? Number)?.toInt()
                            ?: throw IllegalArgumentException("hkdfSha256Base64 requires keyLengthBytes"),
                    )
                }

                function("base64EncodeUtf8") { args ->
                    EngineCrypto.base64EncodeUtf8(args.getOrNull(0)?.toString().orEmpty())
                }

                function("base64DecodeToUtf8") { args ->
                    EngineCrypto.base64DecodeToUtf8(args.getOrNull(0)?.toString().orEmpty())
                }
            }

            define("compress") {
                function("gunzipBase64ToUtf8") { args ->
                    val b64 = args.getOrNull(0)?.toString()
                        ?: throw IllegalArgumentException("gunzipBase64ToUtf8 requires bytesBase64")
                    EngineCrypto.gunzipBase64ToUtf8(b64)
                }

                function("xorAndGunzipToUtf8") { args ->
                    val b64 = args.getOrNull(0)?.toString()
                        ?: throw IllegalArgumentException("xorAndGunzipToUtf8 requires bytesBase64")
                    val key = args.getOrNull(1)?.toString()?.takeIf { it.isNotEmpty() }
                        ?: throw IllegalArgumentException("xorAndGunzipToUtf8 requires non-empty key")
                    EngineCrypto.xorAndGunzipBase64ToUtf8(b64, key)
                }

                function("inflateBase64ToUtf8") { args ->
                    val b64 = args.getOrNull(0)?.toString()
                        ?: throw IllegalArgumentException("inflateBase64ToUtf8 requires bytesBase64")
                    EngineCrypto.inflateBase64ToUtf8(b64)
                }
            }

            define("html") {
                function("select") { args ->
                    val html = args.getOrNull(0)?.toString().orEmpty()
                    val selector = args.getOrNull(1)?.toString()
                        ?: throw IllegalArgumentException("html.select requires cssSelector")
                    translator.selectHtmlElements(html, selector)
                }

                function("selectOne") { args ->
                    val html = args.getOrNull(0)?.toString().orEmpty()
                    val selector = args.getOrNull(1)?.toString()
                        ?: throw IllegalArgumentException("html.selectOne requires cssSelector")
                    translator.selectHtmlElements(html, selector).firstOrNull()
                }
            }

            define("cache") {
                asyncFunction("get") { args ->
                    val key = args.getOrNull(0)?.toString() ?: return@asyncFunction null
                    swrCacheStore.get(addonId, key)
                }

                asyncFunction("getEntry") { args ->
                    val key = args.getOrNull(0)?.toString() ?: return@asyncFunction null
                    val entry = swrCacheStore.getEntry(addonId, key) ?: return@asyncFunction null
                    mapOf(
                        "value" to entry.value,
                        "storedAtMs" to entry.storedAtMs,
                        "ttlMs" to entry.ttlMs,
                        "staleWhileRevalidateMs" to entry.staleWhileRevalidateMs,
                        "state" to entry.state,
                        "ageMs" to entry.ageMs,
                    ).toJsObject()
                }

                asyncFunction("set") { args ->
                    val key = args.getOrNull(0)?.toString() ?: return@asyncFunction Unit
                    val value = args.getOrNull(1)?.toString() ?: return@asyncFunction Unit
                    val ttlMs = (args.getOrNull(2) as? Number)?.toLong() ?: 0L
                    val swrMs = (args.getOrNull(3) as? Number)?.toLong() ?: 0L
                    swrCacheStore.set(addonId, key, value, ttlMs, swrMs)
                    Unit
                }

                asyncFunction("delete") { args ->
                    val key = args.getOrNull(0)?.toString() ?: return@asyncFunction Unit
                    swrCacheStore.delete(addonId, key)
                    Unit
                }
            }

            define("mirrors") {
                function("get") { args ->
                    val serviceId = args.getOrNull(0)?.toString().orEmpty()
                    mirrorRegistryManager?.getMirrors(serviceId).orEmpty()
                }
            }

            define("webview") {
                property("available") { getter { cfChallengeSolver.available } }

                asyncFunction("solveChallenge") { args ->
                    val url = args.getOrNull(0)?.toString()
                        ?: throw IllegalArgumentException("webview.solveChallenge requires url")
                    val opts = translator.parseWebViewChallengeOptions(args.getOrNull(1))
                    val res = cfChallengeSolver.solve(url, opts)
                    mapOf(
                        "ok" to res.solved,
                        "status" to res.status,
                        "url" to res.url.ifBlank { url },
                        "userAgent" to (res.userAgent ?: ""),
                        "cookieHeader" to (res.cookieHeader ?: ""),
                        "cookies" to res.cookies.toJsObject(),
                        "html" to res.html,
                        "error" to res.error,
                    ).toJsObject()
                }
            }

            function("isCancelled") { args ->
                cancelTokenRegistry.isCancelled(args.getOrNull(0)?.toString())
            }

            function("log") { args ->
                val level = args.getOrNull(0)?.toString()?.lowercase(Locale.ROOT) ?: "info"
                val message = args.getOrNull(1)?.toString().orEmpty()
                val extra = args.getOrNull(2)?.let { data ->
                    runCatching { " | ${translator.toJsonElement(data)}" }.getOrElse { " | $data" }
                }.orEmpty()
                val line = "[$addonId] $message$extra"
                when (level) {
                    "error", "e" -> log.e { line }
                    "warn", "warning", "w" -> log.w { line }
                    "debug", "d" -> log.d { line }
                    else -> log.i { line }
                }
                Unit
            }
        }

        quickJs.define("console") {
            function("log") { args ->
                log.d { "[$addonId] ${args.joinToString(" ") { it?.toString() ?: "null" }}" }
                Unit
            }
            function("info") { args ->
                log.i { "[$addonId] ${args.joinToString(" ") { it?.toString() ?: "null" }}" }
                Unit
            }
            function("warn") { args ->
                log.w { "[$addonId] ${args.joinToString(" ") { it?.toString() ?: "null" }}" }
                Unit
            }
            function("error") { args ->
                log.e { "[$addonId] ${args.joinToString(" ") { it?.toString() ?: "null" }}" }
                Unit
            }
        }
    }

    companion object {
        const val HOST_API_VERSION = 1

        val defaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }
}
