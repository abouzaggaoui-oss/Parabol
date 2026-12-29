package app.parabol

import app.parabol.data.ContentSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSearchTest {
    private val names = listOf(
        "NL | Lumen 1 HD", "NL | Lumen 10 Extra", "NL: KADE4", "NL: KADE 45", "Één op de 100", "Café Zomer", "Water Molen",
        "Kunst & Kraam", "Ster+ Kids", "The Silver Hour (1994)", "The Silver Hour 2", "Play Along with Me"
    )
    private val index = ContentSearch.index(names) { it }
    private fun find(q: String) = ContentSearch.find(index, q)

    @Test fun numbersSpokenAsWords() {
        assertEquals(listOf("NL | Lumen 1 HD"), find("lumen een"))
        assertEquals(listOf("NL: KADE4"), find("KADE vier"))
        assertEquals(listOf("NL: KADE4"), find("kade4"))
    }

    @Test fun accentsPunctuationAndSpaces() {
        assertEquals(listOf("Café Zomer"), find("cafe zomer"))
        assertEquals(listOf("Water Molen"), find("watermolen"))
        assertEquals(listOf("Kunst & Kraam"), find("kunst en kraam"))
        assertEquals(listOf("Ster+ Kids"), find("ster plus"))
    }

    @Test fun bestMatchFirst() {
        assertEquals(listOf("The Silver Hour 2", "The Silver Hour (1994)"), find("silver hour"))
        assertEquals("The Silver Hour 2", find("the silver hour two").first())
    }

    @Test fun nothingForEmptyOrUnknown() {
        assertTrue(find(" ").isEmpty())
        assertTrue(find("?!").isEmpty())
        assertTrue(find("onbekend").isEmpty())
    }

    @Test fun wordsAroundTheTitle() {
        fun first(said: String) = ContentSearch.spokenCandidates(listOf(said)).firstOrNull { find(it).isNotEmpty() }
        assertEquals("the silver hour", first("zoek naar the silver hour"))
        assertEquals("lumen 1", first("Ik wil lumen 1 kijken"))
        assertEquals("KADE 4", first("zet KADE 4 op"))
        assertEquals("play along with me", first("play along with me")) // a title that looks like a command
    }
}
