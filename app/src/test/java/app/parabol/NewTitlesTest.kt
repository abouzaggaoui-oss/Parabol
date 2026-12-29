package app.parabol

import app.parabol.data.NewTitles
import app.parabol.data.SeriesStream
import app.parabol.data.VodStream
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewTitlesTest {
    private val now = 1_800_000_000L

    @Test fun newestFirstWithoutDoublesOrUnknownDates() {
        val movies = listOf(
            VodStream("NL | Noorderzon", 1, added = now - 50), VodStream("4K HDR10+ Noorderzon", 2, added = now - 60),
            VodStream("Oud", 3, added = now - 900), VodStream("Zonder datum", 4), VodStream("Toekomst", 5, added = now * 1000),
            VodStream("XXX | Iets", 6, added = now)
        )
        val series = listOf(SeriesStream("Ruis", 1, added = now - 55))
        assertEquals(listOf("vod:1", "series:1", "vod:3"), NewTitles.newest(movies, series, now).map { it.key })
    }

    @Test fun manyNewEpisodesLeaveRoomForMovies() {
        val series = (1..500).map { SeriesStream("Serie $it", it, added = now - it) }
        val movies = (1..500).map { VodStream("Film $it", it, added = now - 100_000 - it) }
        val found = NewTitles.newest(movies, series, now)
        assertEquals(15, found.count { it.isMovie })
        assertEquals(30, found.size)
    }

    @Test fun oddDatesDoNotBreakTheList() {
        val list = Gson().fromJson(
            """[{"stream_id":1,"added":"1700000000"},{"stream_id":2,"added":1700000001},{"stream_id":3,"added":""},{"stream_id":4,"added":null},{"stream_id":5,"added":[]},{"stream_id":6}]""",
            Array<VodStream>::class.java
        )
        assertEquals(listOf(1_700_000_000L, 1_700_000_001L, 0L, 0L, 0L, 0L), list.map { it.added })
        val series = Gson().fromJson("""{"series_id":1,"last_modified":"1700000000"}""", SeriesStream::class.java)
        assertEquals(series, Gson().fromJson(Gson().toJson(series), SeriesStream::class.java)) // as stored on the device
        assertEquals(1_700_000_000L, series.added)
    }

    @Test fun aHugeListIsQuick() {
        val movies = (1..150_000).map { VodStream("NL | Film $it", it, added = now - it) }
        NewTitles.newest(movies, emptyList(), now)
        val start = System.nanoTime()
        NewTitles.newest(movies, emptyList(), now)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("$ms ms", ms < 1_500)
    }
}
