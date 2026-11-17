package com.patronhubdevs.videosphere.data.scan

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

data class VideoMeta(val durationMs: Long, val width: Int, val height: Int)

fun interface MetadataReader {
    /** Returns null when the file cannot be read (corrupt, unsupported by the platform retriever, no access). */
    fun read(uri: String): VideoMeta?
}

/**
 * Uses the platform MediaMetadataRetriever purely for cheap library metadata. Playback never depends on it:
 * a file the platform cannot probe may still play in LibVLC.
 */
class PlatformMetadataReader(private val context: Context) : MetadataReader {
    override fun read(uri: String): VideoMeta? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, Uri.parse(uri))
            fun key(k: Int) = r.extractMetadata(k)?.toLongOrNull()
            VideoMeta(
                durationMs = key(MediaMetadataRetriever.METADATA_KEY_DURATION) ?: 0L,
                width = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0,
                height = key(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0,
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }
}
