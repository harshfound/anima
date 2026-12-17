package com.anima.app.core.engine

import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.ManifestAddon

sealed interface AddonUpdateStatus {
    data object UpToDate : AddonUpdateStatus
    data class Updated(val version: String, val fromMirror: Boolean) : AddonUpdateStatus
    data class QuarantinedSkipped(val version: String) : AddonUpdateStatus
    data class Failed(val reason: String) : AddonUpdateStatus
}

data class OtaSyncReport(
    val manifestFromCache: Boolean,
    val manifestFromMirror: Boolean,
    val manifest: AddonManifest?,
    val addonStatuses: Map<String, AddonUpdateStatus>,
)

data class RollbackOutcome(
    val rolledBack: Boolean,
    val quarantinedVersion: String?,
    val restoredVersion: String?,
    val strikes: Int,
)

sealed interface RepoFetchOutcome {
    data class Success(val manifest: AddonManifest) : RepoFetchOutcome
    data class Error(val reason: String) : RepoFetchOutcome
}

internal object OtaHelpers {
    private val jsDelivrRegex = Regex("^https://raw\\.githubusercontent\\.com/([^/]+)/([^/]+)/([^/]+)/(.+)$")

    fun compareSemVer(lhs: String, rhs: String): Int {
        val a = lhs.trim().removePrefix("v").split('.').map { it.substringBefore('-').toIntOrNull() ?: 0 }
        val b = rhs.trim().removePrefix("v").split('.').map { it.substringBefore('-').toIntOrNull() ?: 0 }
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    fun deriveJsDelivrMirrorUrl(rawUrl: String): String? {
        val match = jsDelivrRegex.matchEntire(rawUrl.trim()) ?: return null
        val (owner, repo, branch, filePath) = match.destructured
        return "https://cdn.jsdelivr.net/gh/$owner/$repo@$branch/$filePath"
    }

    fun buildResourceIndex(
        addons: List<ManifestAddon>,
        preferredOrder: Map<AddonResource, List<String>> = emptyMap(),
    ): Map<AddonResource, List<String>> {
        val out = linkedMapOf<AddonResource, List<String>>()
        for (resource in AddonResource.entries) {
            val preferred = preferredOrder[resource].orEmpty()
            val ordered = addons
                .filter { it.enabled && resource in it.resources }
                .sortedWith(
                    compareBy<ManifestAddon>(
                        { addon -> preferred.indexOf(addon.id).let { if (it < 0) Int.MAX_VALUE else it } },
                        { it.priority },
                    ),
                )
                .map { it.id }
            out[resource] = ordered
        }
        return out
    }
}
