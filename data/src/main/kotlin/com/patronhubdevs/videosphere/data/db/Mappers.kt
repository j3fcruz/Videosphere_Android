package com.patronhubdevs.videosphere.data.db

import com.patronhubdevs.videosphere.core.model.HiddenItem
import com.patronhubdevs.videosphere.core.model.HiddenKind
import com.patronhubdevs.videosphere.core.model.HistoryEntry
import com.patronhubdevs.videosphere.core.model.MediaOrigin
import com.patronhubdevs.videosphere.core.model.Playlist
import com.patronhubdevs.videosphere.core.model.SafRoot
import com.patronhubdevs.videosphere.core.model.Video
import com.patronhubdevs.videosphere.core.model.VideoFolder

fun VideoEntity.toDomain() = Video(
    uri = uri, displayName = displayName, folderKey = folderKey, folderName = folderName,
    sizeBytes = sizeBytes, durationMs = durationMs.coerceAtLeast(0), dateModifiedSec = dateModifiedSec,
    width = width, height = height, mimeType = mimeType,
    origin = runCatching { MediaOrigin.valueOf(origin) }.getOrDefault(MediaOrigin.EXTERNAL),
)

fun Video.toEntity(sourceRoot: String = "") = VideoEntity(
    uri = uri, displayName = displayName, folderKey = folderKey, folderName = folderName,
    sizeBytes = sizeBytes, durationMs = durationMs, dateModifiedSec = dateModifiedSec,
    width = width, height = height, mimeType = mimeType, origin = origin.name, sourceRoot = sourceRoot,
)

fun FolderRow.toDomain() = VideoFolder(
    key = folderKey, name = folderName, videoCount = videoCount, totalBytes = totalBytes,
    origin = runCatching { MediaOrigin.valueOf(origin) }.getOrDefault(MediaOrigin.EXTERNAL),
    isHidden = isHidden,
)

fun HistoryEntity.toDomain() = HistoryEntry(uri, displayName, lastPlayedAt, positionMs, durationMs, completed)
fun PlaylistRow.toDomain() = Playlist(id, name, itemCount, createdAt)
fun HiddenEntity.toDomain() = HiddenItem(key, runCatching { HiddenKind.valueOf(kind) }.getOrDefault(HiddenKind.FOLDER), label)
fun SafRootEntity.toDomain() = SafRoot(treeUri, label)
