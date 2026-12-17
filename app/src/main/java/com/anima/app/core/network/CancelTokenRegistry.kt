package com.anima.app.core.network

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks cooperative cancellation tokens for QuickJS addon invocations and aborts in-flight
 * OkHttp/Cronet/HttpEngine requests when an invocation times out or the user navigates back.
 */
class CancelTokenRegistry {
    private val cancelledTokens = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val activeCancellers = ConcurrentHashMap<String, MutableSet<() -> Unit>>()

    fun isCancelled(token: String?): Boolean =
        !token.isNullOrBlank() && cancelledTokens.contains(token)

    fun cancel(token: String?) {
        if (token.isNullOrBlank()) return
        cancelledTokens.add(token)
        activeCancellers.remove(token)?.forEach { cancelAction ->
            runCatching { cancelAction() }
        }
    }

    fun clear(token: String?) {
        if (token.isNullOrBlank()) return
        cancelledTokens.remove(token)
        activeCancellers.remove(token)
    }

    fun registerInFlight(token: String?, onCancel: () -> Unit): () -> Unit {
        if (token.isNullOrBlank()) return {}
        if (isCancelled(token)) {
            runCatching { onCancel() }
            return {}
        }
        val set = activeCancellers.computeIfAbsent(token) {
            Collections.newSetFromMap(ConcurrentHashMap())
        }
        set.add(onCancel)
        if (isCancelled(token)) {
            set.remove(onCancel)
            runCatching { onCancel() }
            return {}
        }
        return {
            activeCancellers[token]?.remove(onCancel)
        }
    }
}
