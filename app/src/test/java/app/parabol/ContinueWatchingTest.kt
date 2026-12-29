package app.parabol

import app.parabol.data.ContinueWatching
import app.parabol.data.Episode
import app.parabol.data.SeriesInfoResponse
import app.parabol.data.Watching
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingTest {
    private val min = 60_000L
    private fun movie(id: Int, at: Long) = Watching("vod:$id", "m$id", positionMs = at * min, durationMs = 100 * min)
    private fun ep(n: Int, at: Long = 0, of: Long = 0) =
        Watching("series:1", "s", episodeId = "$n", season = "1", episode = "$n", positionMs = at * min, durationMs = of * min)

    @Test fun lastWatchedFirstAndOnlyOnce() {
        val list = ContinueWatching.stopped(listOf(movie(1, 10), movie(2, 10)), movie(2, 20), null)
        assertEquals(listOf(movie(2, 20), movie(1, 10)), list)
    }

    @Test fun finishedMovieDisappears() =
        assertEquals(listOf(movie(1, 10)), ContinueWatching.stopped(listOf(movie(2, 50), movie(1, 10)), movie(2, 99), null))

    @Test fun finishedEpisodeMakesRoomForTheNext() {
        assertEquals(listOf(ep(2)), ContinueWatching.stopped(listOf(ep(1, 20, 45)), ep(1, 44, 45), ep(2)))
        assertEquals(emptyList<Watching>(), ContinueWatching.stopped(listOf(ep(2, 20, 45)), ep(2, 44, 45), null))
        assertEquals(listOf(ep(2)), ContinueWatching.movedTo(listOf(ep(1, 20, 45)), ep(2)))
    }

    @Test fun quickLookChangesNothing() {
        assertEquals(emptyList<Watching>(), ContinueWatching.stopped(emptyList(), movie(1, 0), null))
        assertEquals(listOf(ep(3, 20, 45)), ContinueWatching.stopped(listOf(ep(3, 20, 45)), ep(5, 0, 45), ep(6)))
    }

    @Test fun unknownDurationIsKept() {
        val w = Watching("vod:1", "m", positionMs = 5 * min)
        assertEquals(listOf(w), ContinueWatching.stopped(emptyList(), w, null))
        assertEquals(0, w.minutesLeft)
    }

    @Test fun longListIsCutOff() {
        var list = emptyList<Watching>()
        repeat(30) { list = ContinueWatching.stopped(list, movie(it, 10), null) }
        assertEquals(ContinueWatching.MAX, list.size)
        assertEquals("vod:29", list.first().key)
    }

    @Test fun seasonsAndEpisodesInOrder() {
        fun e(n: Int) = Episode(id = "$n", episodeNum = n)
        val info = SeriesInfoResponse(episodes = mapOf("10" to listOf(e(1)), "2" to listOf(e(12), e(3))))
        assertEquals(listOf("2" to listOf("3", "12"), "10" to listOf("1")), info.seasonsInOrder().map { (s, l) -> s to l.map { it.id } })
    }
}
