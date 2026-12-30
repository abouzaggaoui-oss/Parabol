package app.parabol

import app.parabol.data.SeriesStream
import app.parabol.data.Suggestions
import app.parabol.data.Title
import app.parabol.data.Watching
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    private fun movie(id: Int, name: String, group: String = "1", score: Double? = null) = Title("vod:$id", name, null, group, score)
    private fun saw(key: String, title: String) = Watching(key, title)

    @Test fun sameGroupWithoutWhatWasSeen() {
        val titles = listOf(
            movie(1, "NL | Noorderzon"), movie(2, "4K Noorderzon"), movie(3, "Rood"), movie(4, "NL | Blauw"), movie(5, "Blauw 4K"),
            movie(6, "Groen"), movie(7, "XXX | Geel"), movie(8, "Elders", group = "2")
        )
        val row = Suggestions.movies(listOf(saw("vod:1", "NL | Noorderzon")), titles, 1)
        assertEquals(setOf("Rood", "Blauw", "Groen"), row.map { app.parabol.data.TitleText.clean(it.name) }.toSet())
        assertEquals(3, row.size)
        assertEquals("the same all day", row, Suggestions.movies(listOf(saw("vod:1", "NL | Noorderzon")), titles, 1))
    }

    @Test fun theLastMoviesTakeTurns() {
        val titles = (1..30).map { movie(it, "Actie $it") } + (31..60).map { movie(it, "Drama $it", group = "2") }
        // vod:99 is hidden or gone; a series says nothing about movies.
        val row = Suggestions.movies(listOf(saw("vod:99", "Weg"), saw("series:1", "Serie 1"), saw("vod:1", "Actie 1"), saw("vod:31", "Drama 31")), titles, 1)
        assertEquals(15, row.size)
        assertEquals(listOf("1", "2", "1", "2"), row.take(4).map { it.group })
    }

    @Test fun goodOnesFirstAndToFillUp() {
        val movies = (1..100).map { movie(it, "Film $it", score = if (it > 80) 8.0 else 3.0) }
        val good = Suggestions.movies(listOf(saw("vod:1", "Film 1")), movies, 1)
        assertEquals(15, good.size)
        assertTrue(good.all { it.score == 8.0 })
        assertEquals(15, Suggestions.movies(emptyList(), movies, 1, movies.filter { it.score == 8.0 }).size)
        assertTrue(Suggestions.movies(emptyList(), movies, 1).isEmpty())
    }

    @Test fun recognizesAdultNames() {
        for (name in listOf("XXX | Films", "NL | Adults", "18+", "For Adult Only", "Erotiek")) assertTrue(name, Suggestions.isAdult(name))
        for (name in listOf("Actie", "Adulting", "Essex", "Kids 6+", "Drama 2018")) assertFalse(name, Suggestions.isAdult(name))
    }

    @Test fun oddGenresDoNotBreakTheList() {
        val list = Gson().fromJson(
            """[{"series_id":1,"genre":"Drama"},{"series_id":2,"genre":["Drama","Crime"]},{"series_id":3,"genre":null},{"series_id":4,"genre":{}},{"series_id":5,"genre":[]},{"series_id":6}]""",
            Array<SeriesStream>::class.java
        )
        assertEquals(listOf("Drama", "Drama, Crime", null, null, null, null), list.map { it.genre })
        assertEquals(list.toList(), Gson().fromJson(Gson().toJson(list), Array<SeriesStream>::class.java).toList()) // as stored on the device
    }

    @Test fun aHugeListIsQuick() {
        val movies = (1..150_000).map { movie(it, "NL | Film $it", group = "${it % 5}") }
        val watched = listOf(saw("vod:1", "Film 1"))
        Suggestions.movies(watched, movies, 1)
        val start = System.nanoTime()
        Suggestions.movies(watched, movies, 1)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("$ms ms", ms < 1_500)
    }
}
