package com.patronhubdevs.videosphere.data.scan

import android.content.ContentResolver
import android.content.ContentUris
import android.provider.MediaStore
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Video

/** Reads videos from MediaStore. Requires only the media read permission, never all-files access. */
class MediaStoreScanner(private val resolver: ContentResolver) {
    fun scan(): List<Video> {
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        )
        val out = ArrayList<Video>()
        resolver.query(collection, projection, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iDate = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val iW = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
            val iBucketName = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val name = c.getString(iName) ?: continue
                out += Video(
                    uri = ContentUris.withAppendedId(collection, id).toString(),
                    displayName = name,
                    folderKey = "ms:" + c.getString(iBucket),
                    folderName = c.getString(iBucketName) ?: "Internal storage",
                    sizeBytes = c.getLong(iSize),
                    durationMs = c.getLong(iDur),
                    dateModifiedSec = c.getLong(iDate),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    mimeType = c.getString(iMime),
                    origin = MediaOrigin.MEDIA_STORE,
                )
            }
        }
        return out
    }
}
