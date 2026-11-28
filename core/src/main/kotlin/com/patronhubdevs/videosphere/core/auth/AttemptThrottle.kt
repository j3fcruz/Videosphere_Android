package com.patronhubdevs.videosphere.core.auth

data class ThrottleState(val failures: Int = 0, val lockedUntilMs: Long = 0L)

/**
 * Failed-attempt throttling for the PIN. 1-4 failures: no delay; then 30 s, 1 min, 5 min, 15 min, 1 h.
 * After [MAX_FAILURES] failures the PIN stops working entirely until the Master Password is used.
 * If the clock is moved backwards the remaining delay is capped at the delay that applies to the current failure count.
 */
object AttemptThrottle {
    const val MAX_FAILURES = 10

    fun delayFor(failures: Int): Long = when {
        failures < 5 -> 0L
        failures == 5 -> 30_000L
        failures == 6 -> 60_000L
        failures == 7 -> 300_000L
        failures == 8 -> 900_000L
        else -> 3_600_000L
    }

    fun onFailure(s: ThrottleState, now: Long): ThrottleState {
        val f = s.failures + 1
        return ThrottleState(f, now + delayFor(f))
    }

    fun remainingMs(s: ThrottleState, now: Long): Long =
        (s.lockedUntilMs - now).coerceIn(0L, delayFor(s.failures))

    fun pinDisabled(s: ThrottleState) = s.failures >= MAX_FAILURES

    /** Failures left before the PIN is disabled outright. */
    fun attemptsBeforeDisable(s: ThrottleState) = (MAX_FAILURES - s.failures).coerceAtLeast(0)
}
