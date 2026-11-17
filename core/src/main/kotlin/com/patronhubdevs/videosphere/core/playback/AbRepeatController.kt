package com.patronhubdevs.videosphere.core.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A-B repeat: tap once to set A, again to set B (loop starts), a third time to clear. */
class AbRepeatController {
    enum class Phase { OFF, A_SET, ACTIVE }

    data class State(val phase: Phase = Phase.OFF, val aMs: Long = 0, val bMs: Long = 0)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun mark(positionMs: Long) {
        val s = _state.value
        _state.value = when (s.phase) {
            Phase.OFF -> State(Phase.A_SET, positionMs, 0)
            Phase.A_SET ->
                if (positionMs - s.aMs >= MIN_LOOP_MS) State(Phase.ACTIVE, s.aMs, positionMs) else s
            Phase.ACTIVE -> State()
        }
    }

    fun clear() {
        _state.value = State()
    }

    /**
     * Call on every position update while playing.
     * @return the position to seek to (A) when the loop end was just reached, otherwise null.
     * If the user seeks well past B the loop is dropped instead of dragging them back.
     */
    fun onPosition(positionMs: Long): Long? {
        val s = _state.value
        if (s.phase != Phase.ACTIVE) return null
        return when {
            positionMs >= s.bMs + ESCAPE_MS -> { clear(); null }
            positionMs >= s.bMs -> s.aMs
            else -> null
        }
    }

    companion object {
        const val MIN_LOOP_MS = 500L
        const val ESCAPE_MS = 2_000L
    }
}
