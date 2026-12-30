package app.parabol

import app.parabol.data.Blockbusters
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
    private fun rows(groups: Map<String, String>, movies: List<Title>, series: List<Title> = emptyList(), saved: List<Title> = emptyList(), at: Long = now) =
        HomeRows(groups, at, Locale("nl", "NL")).rows(movies, series, saved).associate { row -> row.kind to row.titles.map { it.key.substringAfter(':').toInt() } }

    @Test fun providersOwnGroups() {
        val groups = mapOf("1" to "NL | Films", "2" to "NL | BIOSCOOP", "3" to "Blockbusters", "4" to "Top 10 deze week")
        val movies = (1..4).map { movie(it, "Bios $it", "2", days = it) } + (11..14).map { movie(it, "Knal $it", "3", year = 2020) } + movie(15, "Oude knal", "3", year = 2015) + movie(16, "Wie weet", "3") +
            (21..32).map { movie(it, "Top $it", "4", days = 50 - it) }
        val rows = rows(groups, movies)
        assertEquals(listOf(1, 2, 3, 4), rows[Kind.CINEMA])
        assertEquals(setOf(11, 12, 13, 14), rows[Kind.BLOCKBUSTERS]!!.toSet())
        assertEquals("in the provider's order", (21..30).toList(), rows[Kind.TOP])
        assertTrue("already in the cinema row", rows[Kind.NEW_MOVIES]!!.none { it < 10 })
        assertNull(rows[Kind.NEW_SERIES])
        assertNull(rows[Kind.SAVED])
    }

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

    @Test fun topTenIsTheSameAllWeek() {
        val groups = mapOf("1" to "Films")
        val movies = (1..20).map { movie(it, "Film $it", score = 5 + it / 10.0, days = 10) } + movie(50, "Tien", score = 10.0, days = 10)
        val top = rows(groups, movies)[Kind.TOP]!!
        assertEquals((20 downTo 11).toList(), top)
        val better = movie(99, "Beter", score = 9.0, days = 0) // came in on Thursday
        assertEquals(top, rows(groups, movies + better)[Kind.TOP])
        assertEquals("next week", 99, rows(groups, movies + better, at = now + 5 * 86_400_000L)[Kind.TOP]!!.first())
    }

    @Test fun knownBlockbusters() {
        listOf("NL | Avengers: Endgame (2019) 4K", "Fast & Furious 9", "Pirates of the Caribbean: Salazar’s Revenge", "SPIDER-MAN: No Way Home", "1917")
            .forEach { assertTrue(it, Blockbusters.has(movie(1, it))) }
        listOf("Avatar Kids", "Op zoek naar Titanic", "").forEach { assertTrue(it, !Blockbusters.has(movie(1, it))) }
        val movies = listOf("Joker", "NL | Joker 4K", "Barbie", "Dune (2021)", "Titanic", "Onbekend", "Dune (1984)", "De Leeuwenkoning", "Wonder Woman (1975)").mapIndexed { i, n -> movie(i + 1, n) }
        assertEquals(setOf(1, 3, 4), rows(mapOf("1" to "Films"), movies)[Kind.BLOCKBUSTERS]!!.toSet())
    }

    @Test fun savedAndAdult() {
        val saved = listOf(movie(2, "NL | Zee"), Title("series:3", "Appel", null, "9", null), movie(4, "XXX Nee"))
        assertEquals(listOf(3, 2), rows(emptyMap(), emptyList(), saved = saved)[Kind.SAVED])
        val movies = (1..4).map { movie(it, "Film $it") } + movie(9, "18+ Nee", days = 0)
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
