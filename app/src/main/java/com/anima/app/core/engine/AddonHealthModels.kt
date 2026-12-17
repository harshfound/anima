package com.anima.app.core.engine

import androidx.compose.runtime.Immutable
import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.DiagnosticEvent

enum class HealthStatus {
    UNKNOWN,
    HEALTHY,
    DEGRADED,
    FAILING,
}

@Immutable
data class AddonRuntimeHealth(
    val addonId: String,
    val lastLatencyMs: Long? = null,
    val lastStatus: HealthStatus = HealthStatus.UNKNOWN,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val lastError: String? = null,
    val lastDiagnosticCode: DiagnosticCode? = null,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
    val lastCheckedEpochMs: Long? = null,
)

@Immutable
data class AddonTestResult(
    val addonId: String,
    val success: Boolean,
    val latencyMs: Long,
    val itemCount: Int = 0,
    val diagnosticCode: DiagnosticCode = if (success) DiagnosticCode.OK else DiagnosticCode.INTERNAL_ERROR,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
    val errorMessage: String? = null,
)
