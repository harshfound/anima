package com.anima.app.core.engine

import android.content.Context
import com.anima.app.core.model.ManifestAddon
import java.io.File

/**
 * Provides read-only access to bundled Anima `manifest.json`, `mirrors.json`, `*.mjs` bundles,
 * and `logos/<id>.png` assets packaged inside the APK under `assets/addons/`.
 */
interface BundledAddonAssetSource {
    fun readManifestJson(): String?
    fun readMirrorsJson(): String? = null
    fun readBundleBytes(addonId: String, bundlePath: String? = null): ByteArray?
    fun hasLogo(addonId: String): Boolean = false
    fun resolveLogoModel(addonId: String, manifestAddon: ManifestAddon? = null): String? =
        if (hasLogo(addonId)) "file:///android_asset/addons/logos/$addonId.png"
        else manifestAddon?.logo ?: manifestAddon?.logoMirrors?.firstOrNull()
}

class AndroidBundledAddonAssetSource(
    private val context: Context,
    private val assetDir: String = DEFAULT_ASSET_DIR,
) : BundledAddonAssetSource {
    private val bundledLogos: Set<String> by lazy {
        runCatching { context.assets.list("$assetDir/logos")?.toSet().orEmpty() }
            .getOrDefault(emptySet())
    }

    override fun readManifestJson(): String? = runCatching {
        context.assets.open("$assetDir/manifest.json").bufferedReader().use { it.readText() }
    }.getOrNull()

    override fun readMirrorsJson(): String? = runCatching {
        context.assets.open("$assetDir/mirrors.json").bufferedReader().use { it.readText() }
    }.getOrNull()

    override fun readBundleBytes(addonId: String, bundlePath: String?): ByteArray? {
        val candidates = buildList {
            bundlePath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { add("$assetDir/$it") }
            bundlePath?.trimStart('/')?.takeIf { it.isNotBlank() }?.let { add("$assetDir/$it") }
            add("$assetDir/$addonId.mjs")
            add("$assetDir/dist/$addonId.mjs")
        }.distinct()

        for (assetPath in candidates) {
            val bytes = runCatching {
                context.assets.open(assetPath).use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) return bytes
        }
        return null
    }

    override fun hasLogo(addonId: String): Boolean = "$addonId.png" in bundledLogos

    override fun resolveLogoModel(addonId: String, manifestAddon: ManifestAddon?): String? =
        if (hasLogo(addonId)) {
            "file:///android_asset/$assetDir/logos/$addonId.png"
        } else {
            manifestAddon?.logo ?: manifestAddon?.logoMirrors?.firstOrNull()
        }

    companion object {
        const val DEFAULT_ASSET_DIR = "addons"
    }
}

internal class DirectoryBundledAddonAssetSource(
    private val rootDir: File,
) : BundledAddonAssetSource {
    override fun readManifestJson(): String? {
        val file = File(rootDir, "manifest.json")
        return if (file.isFile) file.readText() else null
    }

    override fun readMirrorsJson(): String? {
        val file = File(rootDir, "mirrors.json")
        return if (file.isFile) file.readText() else null
    }

    override fun readBundleBytes(addonId: String, bundlePath: String?): ByteArray? {
        val candidates = buildList {
            bundlePath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }?.let { add(File(rootDir, it)) }
            bundlePath?.trimStart('/')?.takeIf { it.isNotBlank() }?.let { add(File(rootDir, it)) }
            add(File(rootDir, "$addonId.mjs"))
            add(File(rootDir, "dist/$addonId.mjs"))
        }
        return candidates.firstOrNull { it.isFile }?.readBytes()
    }

    override fun hasLogo(addonId: String): Boolean =
        File(rootDir, "logos/$addonId.png").isFile
}
