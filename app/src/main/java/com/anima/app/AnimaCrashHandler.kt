package com.anima.app

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Process
import android.util.Log
import kotlin.system.exitProcess

/**
 * Privacy-first uncaught exception handler that captures device metadata + sanitized stacktrace
 * locally and launches [CrashActivity] in the isolated `:crash` process. Zero trackers or telemetry.
 */
internal class AnimaCrashHandler private constructor(
    private val application: Application,
    private val defaultHandler: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        try {
            val report = buildCrashReport(thread, throwable)
            val intent = Intent(application, CrashActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION,
                )
                putExtra(CrashActivity.EXTRA_REPORT, report)
            }
            application.startActivity(intent)
        } catch (_: Throwable) {
            defaultHandler?.uncaughtException(thread, throwable)
            return
        }
        Process.killProcess(Process.myPid())
        exitProcess(10)
    }

    private fun buildCrashReport(thread: Thread, throwable: Throwable): String {
        val rawTrace = Log.getStackTraceString(throwable)
        val sanitizedTrace = sanitizeStackTrace(rawTrace).take(MAX_TRACE_CHARS)
        return buildString {
            appendLine("Anima ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(sanitizedTrace)
        }
    }

    companion object {
        private const val MAX_TRACE_CHARS = 16_000
        private val SENSITIVE_QUERY_REGEX =
            Regex("""([?&](?:token|key|secret|password|cookie|authorization|auth)=)[^&\s]+""", RegexOption.IGNORE_CASE)

        fun install(application: Application) {
            if (isCrashProcess(application)) return
            val existing = Thread.getDefaultUncaughtExceptionHandler()
            if (existing is AnimaCrashHandler) return
            Thread.setDefaultUncaughtExceptionHandler(AnimaCrashHandler(application, existing))
        }

        internal fun sanitizeStackTrace(trace: String): String =
            SENSITIVE_QUERY_REGEX.replace(trace, "$1<redacted>")

        internal fun isCrashProcess(application: Application): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return Application.getProcessName().endsWith(":crash")
            }
            val pid = Process.myPid()
            return runCatching {
                val cmdline = java.io.File("/proc/$pid/cmdline").readText().trim('\u0000')
                cmdline.endsWith(":crash")
            }.getOrDefault(false)
        }
    }
}
