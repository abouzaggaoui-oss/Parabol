package app.parabol

/**
 * Hands the playback queue to PlayerActivity (movies, episodes, catch-up).
 * For a series this holds all its episodes, so playback goes on into the next season. Live TV is played inside
 * the Live TV screen itself and does not use this.
 */
object PlayerQueue {
    /** [watching] is what to remember under "Continue watching"; null for catch-up programmes. */
    data class Item(val url: String, val title: String, val watching: app.parabol.data.Watching? = null)

    var items: List<Item> = emptyList()
    var startIndex: Int = 0
    /** Ignore the place where the user stopped before. */
    var fromStart: Boolean = false
}
