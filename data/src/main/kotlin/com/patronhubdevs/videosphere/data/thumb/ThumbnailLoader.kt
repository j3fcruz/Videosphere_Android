package com.patronhubdevs.videosphere.data.thumb

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Video
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Two-level thumbnail cache: in-memory LRU (1/8 of the heap) + JPEG files in cacheDir/thumbs, keyed by
 * uri+size+mtime so edited files regenerate. Decoding is limited to [PARALLELISM] concurrent jobs to keep
 * scrolling a large library smooth. Vault items never get thumbnails (nothing decrypted is ever persisted).
 */
class ThumbnailLoader(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val dir = File(context.cacheDir, "thumbs").apply { mkdirs() }
    private val gate = Semaphore(PARALLELISM)
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(video: Video, widthPx: Int = 480, heightPx: Int = 270): Bitmap? {
        if (video.origin == MediaOrigin.VAULT) return null
        val key = cacheKey(video, widthPx)
        memory.get(key)?.let { return it }
        return withContext(io) {
            gate.withPermit {
                memory.get(key)?.let { return@withPermit it }
                val file = File(dir, "$key.jpg")
                val bmp = readDisk(file) ?: generate(video, widthPx, heightPx)?.also { writeDisk(file, it) }
                bmp?.also { memory.put(key, it) }
            }
        }
    }

    fun clear() {
        memory.evictAll()
        dir.listFiles()?.forEach { it.delete() }
    }

    fun diskSizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun cacheKey(v: Video, w: Int): String {
        val raw = "${v.uri}|${v.sizeBytes}|${v.dateModifiedSec}|$w"
        return MessageDigest.getInstance("SHA-1").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun readDisk(f: File): Bitmap? =
        if (f.exists()) runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() else null

    private fun writeDisk(f: File, b: Bitmap) {
        runCatching { f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 82, it) } }
        trimDisk()
    }

    private fun trimDisk() {
        val files = dir.listFiles() ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        for (f in files.sortedBy { it.lastModified() }) {
            total -= f.length()
            f.delete()
            if (total <= MAX_DISK_BYTES * 3 / 4) break
        }
    }

    private fun generate(v: Video, w: Int, h: Int): Bitmap? {
        val uri = Uri.parse(v.uri)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching { return context.contentResolver.loadThumbnail(uri, Size(w, h), null) }
        }
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val at = if (v.durationMs > 0) minOf(v.durationMs * 1000 / 10, 10_000_000L) else 1_000_000L
            val frame = r.getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val scale = minOf(w.toFloat() / frame.width, h.toFloat() / frame.height, 1f)
            if (scale < 1f) {
                Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true)
                    .also { if (it !== frame) frame.recycle() }
            } else frame
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    private companion object {
        const val PARALLELISM = 3
        const val MAX_DISK_BYTES = 200L * 1024 * 1024
    }
}
