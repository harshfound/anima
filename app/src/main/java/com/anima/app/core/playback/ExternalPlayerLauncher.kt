package com.anima.app.core.playback

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import java.io.File

object ExternalPlayerLauncher {
    fun buildIntent(
        context: Context,
        stream: StreamSource,
        title: String,
        subtitle: SubtitleTrack? = null,
    ): Intent {
        val videoUri = resolvePlayableUri(context, stream.url)
        val mimeType = if (stream.url.endsWith(".mp4", ignoreCase = true)) {
            "video/mp4"
        } else {
            "video/*"
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(videoUri, mimeType)
            putExtra("title", title)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        if (stream.headers.isNotEmpty()) {
            val headerArray = stream.headers.entries
                .flatMap { (k, v) -> listOf(k, v) }
                .toTypedArray()
            intent.putExtra("headers", headerArray)
            val bundle = Bundle().apply {
                stream.headers.forEach { (k, v) -> putString(k, v) }
            }
            intent.putExtra("android.media.intent.extra.HTTP_HEADERS", bundle)
        }

        subtitle?.url?.takeIf { it.isNotBlank() }?.let { rawSub ->
            val subUri = resolvePlayableUri(context, rawSub)
            intent.putExtra("sub_uri", subUri)
            intent.putExtra("subs", arrayOf(subUri))
            intent.putExtra("subtitles", arrayOf(subUri))
            intent.putExtra("subs.name", arrayOf(subtitle.label))
            intent.putExtra("subs.enable", arrayOf(subUri))
        }

        return intent
    }

    fun launch(
        context: Context,
        stream: StreamSource,
        title: String,
        subtitle: SubtitleTrack? = null,
    ): Result<Unit> = try {
        val intent = buildIntent(context, stream, title, subtitle)
        val chooser = Intent.createChooser(intent, "Open in External Player").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        Result.success(Unit)
    } catch (_: ActivityNotFoundException) {
        Result.failure(IllegalStateException("No compatible external video player installed"))
    } catch (t: Throwable) {
        Result.failure(t)
    }

    private fun resolvePlayableUri(context: Context, rawUrl: String): Uri {
        val parsed = rawUrl.toUri()
        if (parsed.scheme.equals("file", ignoreCase = true)) {
            val path = parsed.path
            if (!path.isNullOrBlank()) {
                val file = File(path)
                if (file.exists()) {
                    return FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                }
            }
        }
        return parsed
    }
}
