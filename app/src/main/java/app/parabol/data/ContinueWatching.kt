package app.parabol.data

/**
 * A movie or series the user is in the middle of (the "Continue watching" row on Home).
 * For a series this is the episode to go on with. Never contains a stream link, since
 * those hold the account's password.
 */
data class Watching(
    /** "vod:<streamId>" or "series:<seriesId>", like the favorite keys. */
    val key: String = "",
    val title: String = "",
    val image: String? = null,
    /** File type of a movie, needed to build its link again. */
    val extension: String? = null,
    val episodeId: String? = null,
    val season: String? = null,
    val episode: String? = null,
    val positionMs: Long = 0,
    /** 0 when not known (yet). */
    val durationMs: Long = 0
) {
    val isSeries: Boolean get() = key.startsWith("series:")
    val id: Int get() = key.substringAfter(':').toIntOrNull() ?: 0
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val minutesLeft: Int get() = if (durationMs > 0) ((durationMs - positionMs) / 60_000).toInt().coerceAtLeast(1) else 0
}

object ContinueWatching {
    const val MAX = 20
    private const val STARTED_MS = 30_000L
    private const val END_MS = 120_000L

    /** Barely started: not worth remembering. */
    fun started(positionMs: Long) = positionMs >= STARTED_MS

    /** Only the credits are left. */
    fun atEnd(positionMs: Long, durationMs: Long) = durationMs > 0 && positionMs > durationMs - END_MS

    /** Playback of [item] stopped at its position; [next] is the episode after it, if there is one. */
    fun stopped(list: List<Watching>, item: Watching, next: Watching?): List<Watching> = when {
        atEnd(item.positionMs, item.durationMs) ->
            if (next != null) onTop(list, next.copy(positionMs = 0, durationMs = 0)) else remove(list, item.key)
        started(item.positionMs) -> onTop(list, item)
        // A quick look at something else changes nothing, but starting a movie over does.
        else -> if (item.isSeries) list else remove(list, item.key)
    }

    /** The player went on to another episode: that is now the one to continue with. */
    fun movedTo(list: List<Watching>, item: Watching): List<Watching> =
        onTop(list, item.copy(positionMs = 0, durationMs = 0))

    /** [item] was played: remembered as the last one watched, also after it is finished. */
    fun watched(list: List<Watching>, item: Watching): List<Watching> = onTop(list, Watching(item.key, item.title))

    fun remove(list: List<Watching>, key: String): List<Watching> = list.filter { it.key != key }

    private fun onTop(list: List<Watching>, item: Watching) = (listOf(item) + remove(list, item.key)).take(MAX)
}
