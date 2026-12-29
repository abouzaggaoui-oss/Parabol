package app.parabol.player

import androidx.media3.common.PlaybackException

/**
 * When a movie stops because the connection was cut off, decides whether to try again at the
 * same spot. Providers do this when they are busy or still count an earlier stream.
 */
class PlaybackRetry {
    private var attempts = 0
    private var lastPositionMs = 0L

    /** How long to wait before the next attempt, or null to give up and show the error. */
    fun delayFor(errorCode: Int, positionMs: Long, httpStatus: Int? = null): Long? {
        val busy = httpStatus != null && (httpStatus in busyStatuses || httpStatus >= 500)
        if (errorCode !in retryable && !busy) return null
        // It played on for a while since the last time: a new hiccup, not the same one.
        if (kotlin.math.abs(positionMs - lastPositionMs) > 30_000) attempts = 0
        lastPositionMs = positionMs
        return delays.getOrNull(attempts++)
    }

    companion object {
        private val delays = listOf(1_000L, 3_000L, 6_000L)
        /** How providers say "too many connections", also when an earlier stream has only just stopped. */
        private val busyStatuses = setOf(403, 429, 458)
        private val retryable = setOf(
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        )

        /** The technical cause in a few words, without addresses: those contain the password. */
        fun cause(error: Throwable): String {
            val root = generateSequence(error) { it.cause }.take(10).last()
            val message = root.message.orEmpty().replace(Regex("\\S*(://|/)\\S*"), "…").take(80)
            return listOf(root.javaClass.simpleName, message).filter { it.isNotBlank() }.joinToString(": ")
        }
    }
}
