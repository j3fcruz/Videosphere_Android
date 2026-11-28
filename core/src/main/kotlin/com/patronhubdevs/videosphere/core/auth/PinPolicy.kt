package com.patronhubdevs.videosphere.core.auth

/** Rules for a numeric PIN: 6-8 digits, no trivially guessable patterns. Pure logic; the PIN is never stored or logged here. */
object PinPolicy {
    const val MIN_LENGTH = 6
    const val MAX_LENGTH = 8

    enum class Problem { TOO_SHORT, TOO_LONG, NOT_DIGITS, ALL_SAME, SEQUENCE }

    fun validate(pin: CharArray): Problem? {
        if (pin.any { it !in '0'..'9' }) return Problem.NOT_DIGITS
        if (pin.size < MIN_LENGTH) return Problem.TOO_SHORT
        if (pin.size > MAX_LENGTH) return Problem.TOO_LONG
        if (pin.all { it == pin[0] }) return Problem.ALL_SAME
        val up = (1 until pin.size).all { pin[it] - pin[it - 1] == 1 }
        val down = (1 until pin.size).all { pin[it - 1] - pin[it] == 1 }
        if (up || down) return Problem.SEQUENCE
        return null
    }

    fun message(p: Problem) = when (p) {
        Problem.TOO_SHORT -> "Use at least $MIN_LENGTH digits."
        Problem.TOO_LONG -> "Use at most $MAX_LENGTH digits."
        Problem.NOT_DIGITS -> "A PIN can only contain digits."
        Problem.ALL_SAME -> "Choose a PIN that is not one repeated digit."
        Problem.SEQUENCE -> "Choose a PIN that is not a simple sequence such as 123456."
    }
}
