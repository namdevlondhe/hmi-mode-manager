package dev.namdev.hmimode.vehicle

/**
 * The valet PIN and the count of wrong attempts: the chart's extended state. Guards read it and actions change
 * it, always on the machine's thread.
 */
class ValetPin(val maxAttempts: Int = MAX_ATTEMPTS) {
    private var pin: String? = null

    var failedAttempts: Int = 0
        private set

    val attemptsLeft: Int get() = maxAttempts - failedAttempts

    fun isWellFormed(candidate: String): Boolean = candidate.length == PIN_LENGTH && candidate.all(Char::isDigit)

    fun matches(candidate: String): Boolean = pin != null && pin == candidate

    fun store(newPin: String) {
        pin = newPin
        failedAttempts = 0
    }

    fun recordFailure() {
        failedAttempts++
    }

    fun resetAttempts() {
        failedAttempts = 0
    }

    fun clear() {
        pin = null
        failedAttempts = 0
    }

    companion object {
        const val PIN_LENGTH = 4
        const val MAX_ATTEMPTS = 3
    }
}
