package com.anima.app.core.engine

import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.DiagnosticEvent
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

internal class AddonHealthTracker {
    private val healthByAddon = ConcurrentHashMap<String, AddonRuntimeHealth>()
    private val _healthFlow = MutableStateFlow<Map<String, AddonRuntimeHealth>>(emptyMap())
    val healthFlow: StateFlow<Map<String, AddonRuntimeHealth>> = _healthFlow.asStateFlow()

    fun getHealth(addonId: String): AddonRuntimeHealth =
        healthByAddon[addonId] ?: AddonRuntimeHealth(addonId = addonId)

    fun recordTestHealth(
        addonId: String,
        ok: Boolean,
        latencyMs: Long,
        code: DiagnosticCode,
        diagnostics: List<DiagnosticEvent>,
    ) {
        if (ok) {
            recordSuccess(addonId, latencyMs, diagnostics, code, emptyResult = false)
        } else {
            recordFailure(addonId, latencyMs, diagnostics.firstOrNull()?.message, code, diagnostics)
        }
    }

    fun recordSuccess(
        addonId: String,
        latencyMs: Long,
        diagnostics: List<DiagnosticEvent>,
        diagnosticCode: DiagnosticCode,
        emptyResult: Boolean,
    ) {
        val status = if (emptyResult && diagnosticCode != DiagnosticCode.OK) HealthStatus.DEGRADED else HealthStatus.HEALTHY
        updateHealth(addonId) { prev ->
            prev.copy(
                lastLatencyMs = latencyMs,
                lastStatus = status,
                successCount = prev.successCount + 1,
                lastError = if (emptyResult) diagnostics.firstOrNull()?.message else null,
                lastDiagnosticCode = diagnosticCode,
                diagnostics = diagnostics,
                lastCheckedEpochMs = System.currentTimeMillis(),
            )
        }
    }

    fun recordFailure(
        addonId: String,
        latencyMs: Long,
        errorMessage: String?,
        code: DiagnosticCode,
        diagnostics: List<DiagnosticEvent> = emptyList(),
    ) {
        updateHealth(addonId) { prev ->
            prev.copy(
                lastLatencyMs = latencyMs,
                lastStatus = HealthStatus.FAILING,
                failureCount = prev.failureCount + 1,
                lastError = errorMessage,
                lastDiagnosticCode = code,
                diagnostics = diagnostics,
                lastCheckedEpochMs = System.currentTimeMillis(),
            )
        }
    }

    fun classifyErrorCode(err: Throwable): DiagnosticCode {
        val msg = err.message.orEmpty()
        return when {
            err is TimeoutCancellationException -> DiagnosticCode.BUDGET_EXCEEDED
            msg.contains("timeout", ignoreCase = true) -> DiagnosticCode.TIMEOUT
            msg.contains("cloudflare", ignoreCase = true) -> DiagnosticCode.CLOUDFLARE_CHALLENGE
            msg.contains("cancel", ignoreCase = true) -> DiagnosticCode.CANCELLED
            else -> DiagnosticCode.INTERNAL_ERROR
        }
    }

    private fun updateHealth(
        addonId: String,
        transform: (AddonRuntimeHealth) -> AddonRuntimeHealth,
    ) {
        var nextSnapshot: AddonRuntimeHealth? = null
        val stored = healthByAddon.compute(addonId) { _, existing ->
            transform(existing ?: AddonRuntimeHealth(addonId = addonId)).also { nextSnapshot = it }
        }
        val finalState = stored ?: nextSnapshot ?: return
        _healthFlow.update { it + (addonId to finalState) }
    }
}
