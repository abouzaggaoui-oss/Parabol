package app.parabol

import app.parabol.data.HomeRow.Kind
import app.parabol.data.HomeRows
import app.parabol.data.SeriesStream
import app.parabol.data.Title
import app.parabol.data.TitleYear
import app.parabol.data.VodStream
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class HomeRowsTest {
    private val now = Calendar.getInstance().apply { clear(); set(2026, Calendar.OCTOBER, 15, 12, 0) }.timeInMillis // a Thursday
    private val today = now / 1000
    private fun movie(id: Int, name: String, group: String = "1", score: Double? = null, days: Int = 1, year: Int? = null) =
        Title("vod:$id", name, null, group, score, added = today - days * 86_400L, date = year?.toString())
    private fun rows(groups: Map<String, String>, movies: List<Title>) =
        HomeRows(groups, now, Locale("nl", "NL")).rows(movies).associate { row -> row.kind to row.titles.map { it.key.substringAfter(':').toInt() } }

    @Test fun ownLanguageFirst() {
        val groups = mapOf("1" to "NL | Films", "2" to "IN | Bollywood", "3" to "Films NL SUBS")
        val foreign = (100..150).map { movie(it, "Ver $it", "2", days = 0) }
        val own = (1..12).map { movie(it, "Eigen $it", if (it % 2 == 0) "1" else "3", days = it) }
        assertEquals((1..12).toList(), rows(groups, foreign + own)[Kind.NEW_MOVIES])
        assertEquals("too few of our own", 100, rows(groups, foreign + own.take(3))[Kind.NEW_MOVIES]!!.first())
    }

    @Test fun newMeansMadeLately() {
        val old = (1..5).map { movie(it, "Oud $it", days = 1, year = 1994) }
        val new = (11..14).map { movie(it, "Nieuw $it", days = it, year = 2026) }
        assertEquals(listOf(11, 12, 13, 14), rows(mapOf("1" to "Films"), old + new)[Kind.NEW_MOVIES])
        assertEquals("nothing better", 1, rows(mapOf("1" to "Films"), old)[Kind.NEW_MOVIES]!!.first())
        assertTrue("no dates, nothing new", rows(mapOf("1" to "Films"), (1..5).map { Title("vod:$it", "F $it", null, "1", 8.0) }).keys == setOf(Kind.RECOMMENDED))
    }

    @Test fun nothingForAdultsAndEveryMovieOnce() {
        val movies = (1..4).map { movie(it, "Film $it") } + movie(9, "18+ Nee", days = 0) + movie(10, "NL | Film: 1 (2026) 4K", days = 3)
        assertEquals(listOf(1, 2, 3, 4), rows(mapOf("1" to "Films"), movies)[Kind.NEW_MOVIES])
    }

    @Test fun readsEveryKindOfAnswer() {
        val gson = Gson()
        val m = gson.fromJson("""{"name":"A","added":"1700000000","year":2019}""", VodStream::class.java)
        assertEquals(1_700_000_000L to "2019", m.added to m.year)
        assertEquals(0L, gson.fromJson("""{"name":"A","added":null,"year":{}}""", VodStream::class.java).added)
        val s = gson.fromJson("""{"name":"A","last_modified":1700000000,"releaseDate":"2018-01-02","release_date":""}""", SeriesStream::class.java)
        assertEquals(1_700_000_000L, s.added)
        assertEquals("2018-01-02", s.releaseDate)
        assertEquals("a stored copy reads back", s, gson.fromJson(gson.toJson(s), SeriesStream::class.java))
    }

    @Test fun year() {
        mapOf("Stad (2019)" to 2019, "NL | Stad [2019] 4K" to 2019, "Reeks (2019-2023)" to 2019, "NL | Stad 2019 4K" to 2019, "1917 (2019)" to 2019, "Titel 2049 (2017)" to 2017)
            .forEach { (name, year) -> assertEquals(name, year, TitleYear.of(name)) }
        listOf("Stad", "1917", "NL | 1917", "Titel 2049", "").forEach { assertNull(it, TitleYear.of(it)) }
        assertEquals(2020, TitleYear.of("Vrouw 1984", "2020-05-01"))
    }
}
