package com.patronhubdevs.videosphere.core.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SleepTimer(
    private val scope: CoroutineScope,
    private val onExpire: () -> Unit,
) {
    private val _remainingMs = MutableStateFlow<Long?>(null)
    val remainingMs: StateFlow<Long?> = _remainingMs.asStateFlow()
    private var job: Job? = null

    fun start(durationMs: Long) {
        require(durationMs > 0) { "durationMs must be positive" }
        cancel()
        _remainingMs.value = durationMs
        job = scope.launch {
            var left = durationMs
            while (left > 0) {
                val step = minOf(TICK_MS, left)
                delay(step)
                left -= step
                _remainingMs.value = left
            }
            _remainingMs.value = null
            onExpire()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _remainingMs.value = null
    }

    private companion object {
        const val TICK_MS = 1_000L
    }
}
