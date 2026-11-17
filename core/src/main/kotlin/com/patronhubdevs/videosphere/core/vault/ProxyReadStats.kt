package com.patronhubdevs.videosphere.core.vault

import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe counters for one vault proxy-file-descriptor session. Used to diagnose whether (and how) LibVLC reads
 * through `StorageManager.openProxyFileDescriptor` on a real device. Holds only offsets and counts - never keys,
 * names or content.
 */
class ProxyReadStats(private val clockMs: () -> Long = System::currentTimeMillis) {
    private val reads = AtomicLong()
    private val bytes = AtomicLong()
    private val errors = AtomicLong()
    private val eofReads = AtomicLong()
    private val backwardSeeks = AtomicLong()
    private val nonSequentialReads = AtomicLong()
    private val maxOffset = AtomicLong(-1)
    private val firstReadAt = AtomicLong(0)
    private val lastReadAt = AtomicLong(0)
    @Volatile private var nextExpected = 0L
    @Volatile var lastError: String? = null; private set
    @Volatile var plainSize: Long = -1; private set
    @Volatile var released = false; private set

    fun onOpen(plainSize: Long) { this.plainSize = plainSize }

    @Synchronized
    fun onRead(offset: Long, requested: Int, returned: Int) {
        val t = clockMs()
        firstReadAt.compareAndSet(0, t); lastReadAt.set(t)
        reads.incrementAndGet()
        if (returned <= 0) eofReads.incrementAndGet() else bytes.addAndGet(returned.toLong())
        if (offset != nextExpected) {
            nonSequentialReads.incrementAndGet()
            if (offset < nextExpected) backwardSeeks.incrementAndGet()
        }
        nextExpected = offset + maxOf(returned, 0)
        maxOffset.accumulateAndGet(offset + maxOf(returned, 0).toLong()) { a, b -> maxOf(a, b) }
    }

    fun onError(message: String) { errors.incrementAndGet(); lastError = message.take(200) }
    fun onRelease() { released = true }

    data class Snapshot(
        val reads: Long, val bytes: Long, val errors: Long, val eofReads: Long, val nonSequentialReads: Long,
        val backwardSeeks: Long, val maxOffset: Long, val plainSize: Long, val lastError: String?, val released: Boolean,
    ) {
        /** Offsets/counts only; safe to log. */
        fun summary() = "reads=$reads bytes=$bytes errors=$errors eof=$eofReads nonSeq=$nonSequentialReads " +
            "backSeeks=$backwardSeeks maxOffset=$maxOffset size=$plainSize released=$released" +
            (lastError?.let { " lastError=$it" } ?: "")
    }

    fun snapshot() = Snapshot(
        reads.get(), bytes.get(), errors.get(), eofReads.get(), nonSequentialReads.get(), backwardSeeks.get(),
        maxOffset.get(), plainSize, lastError, released,
    )
}
