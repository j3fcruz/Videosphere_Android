package com.patronhubdevs.videosphere.core.playback

import com.patronhubdevs.videosphere.core.engine.MediaSource
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Video

data class QueueItem(
    val key: String,
    val title: String,
    val origin: MediaOrigin,
    val folderKey: String? = null,
)

fun Video.toQueueItem() = QueueItem(uri, displayName, origin, folderKey)

data class SubtitleCandidate(val uri: String, val name: String)

/** Turns a queue item into something the engine can open (plain URI, or a decrypting descriptor for the vault). */
fun interface SourceResolver {
    suspend fun resolve(item: QueueItem): MediaSource
}

/** Finds subtitle files that sit next to a video. May return nothing where storage access rules forbid listing. */
fun interface SubtitleFinder {
    suspend fun find(item: QueueItem): List<SubtitleCandidate>
}
