package com.patronhubdevs.videosphere.core.playback

class PlaybackQueue {
    private var items: List<QueueItem> = emptyList()

    var index: Int = -1
        private set

    val current: QueueItem? get() = items.getOrNull(index)
    val size: Int get() = items.size
    val snapshot: List<QueueItem> get() = items
    val hasNext: Boolean get() = index in 0 until items.lastIndex
    val hasPrevious: Boolean get() = index > 0

    fun set(newItems: List<QueueItem>, startIndex: Int) {
        items = newItems.toList()
        index = if (items.isEmpty()) -1 else startIndex.coerceIn(0, items.lastIndex)
    }

    fun moveNext(): QueueItem? = if (hasNext) items[++index] else null

    fun movePrevious(): QueueItem? = if (hasPrevious) items[--index] else null
}
