package app.parabol

import app.parabol.data.SeriesStream
import app.parabol.data.TitleOrder
import app.parabol.data.TitleYear
import app.parabol.data.VodStream
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleOrderTest {
    @Test fun yearFromTheName() {
        mapOf(
            "Stad van Glas (2019)" to 2019, "NL | Stad van Glas [2019] 4K" to 2019, "Reeks (2019-2023)" to 2019, "Reeks (2021 - )" to 2021,
            "NL | Stad van Glas 2019 4K" to 2019, "Stad van Glas - 2019" to 2019,
            "1917 (2019)" to 2019, "2012 (2009)" to 2009, "Titel 2049 (2017)" to 2017
        ).forEach { (name, year) -> assertEquals(name, year, TitleYear.of(name)) }
        listOf("Stad van Glas", "1917", "NL | 1917", "Titel 2049", "Titel 20199", "").forEach { assertNull(it, TitleYear.of(it)) }
    }

    @Test fun yearFromTheProvider() {
        assertEquals(2020, TitleYear.of("Vrouw 1984", "2020"))
        assertEquals(2019, TitleYear.of("1917", null, "", "2019-12-25"))
        assertEquals(2019, TitleYear.of("Titel (2019)", "2020"))
        assertNull(TitleYear.of("Titel", "0", "n/a", null))
    }

    @Test fun readsEveryKindOfAnswer() {
        val gson = Gson()
        assertEquals("2019", gson.fromJson("""{"name":"A","year":2019}""", VodStream::class.java).year)
        assertNull(gson.fromJson("""{"name":"A","year":{}}""", VodStream::class.java).year)
        val s = gson.fromJson("""{"name":"A","year":null,"releaseDate":"2018-01-02","release_date":""}""", SeriesStream::class.java)
        assertEquals(2018, TitleYear.of(s.name, s.year, s.releaseDate, s.releaseDate2))
    }

    @Test fun order() {
        val items = listOf("a" to 2001, "b" to null, "c" to 2020, "d" to 2001, "e" to null)
        fun sorted(o: TitleOrder) = o.sort(items) { it.second }.joinToString("") { it.first }
        assertEquals("cadbe", sorted(TitleOrder.NEWEST))
        assertEquals("adcbe", sorted(TitleOrder.OLDEST))
        assertEquals("abcde", sorted(TitleOrder.PROVIDER))
        assertEquals(TitleOrder.NEWEST, TitleOrder.of(null))
    }
}
