package com.patronhubdevs.videosphere.core.engine

import com.patronhubdevs.videosphere.core.model.DecoderMode

/**
 * Decides whether a playback error should trigger a one-shot retry with software decoding.
 * Only AUTO mode ever falls back; an explicit HARDWARE choice is respected and reported as an error.
 */
class DecoderFallbackPolicy {
    private var fallbackUsed = false

    val fallbackActive: Boolean get() = fallbackUsed

    fun reset() {
        fallbackUsed = false
    }

    /** @return true if the caller should reload the current media with software decoding. */
    fun shouldFallBack(mode: DecoderMode): Boolean {
        if (mode != DecoderMode.AUTO || fallbackUsed) return false
        fallbackUsed = true
        return true
    }
}
