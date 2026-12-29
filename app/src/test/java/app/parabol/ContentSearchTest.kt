package app.parabol

import app.parabol.data.ContentSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentSearchTest {
    private val names = listOf(
        "NL | NPO 1 HD", "NL | NPO 10 Extra", "NL: RTL4", "NL: RTL 45", "Één tegen 100", "Pokémon", "Tele Tubbies",
        "Tom & Jerry", "Disney+ Kids", "The Lion King (1994)", "The Lion King 2", "Play Misty for Me"
    )
    private val index = ContentSearch.index(names) { it }
    private fun find(q: String) = ContentSearch.find(index, q)

    @Test fun numbersSpokenAsWords() {
        assertEquals(listOf("NL | NPO 1 HD"), find("npo een"))
        assertEquals(listOf("NL: RTL4"), find("RTL vier"))
        assertEquals(listOf("NL: RTL4"), find("rtl4"))
    }

    @Test fun accentsPunctuationAndSpaces() {
        assertEquals(listOf("Pokémon"), find("pokemon"))
        assertEquals(listOf("Tele Tubbies"), find("teletubbies"))
        assertEquals(listOf("Tom & Jerry"), find("tom en jerry"))
        assertEquals(listOf("Disney+ Kids"), find("disney plus"))
    }

    @Test fun bestMatchFirst() {
        assertEquals(listOf("The Lion King 2", "The Lion King (1994)"), find("lion king"))
        assertEquals("The Lion King 2", find("the lion king two").first())
    }

    @Test fun nothingForEmptyOrUnknown() {
        assertTrue(find(" ").isEmpty())
        assertTrue(find("?!").isEmpty())
        assertTrue(find("titanic").isEmpty())
    }

    @Test fun wordsAroundTheTitle() {
        fun first(said: String) = ContentSearch.spokenCandidates(listOf(said)).firstOrNull { find(it).isNotEmpty() }
        assertEquals("the lion king", first("zoek naar the lion king"))
        assertEquals("npo 1", first("Ik wil npo 1 kijken"))
        assertEquals("RTL 4", first("zet RTL 4 op"))
        assertEquals("play misty for me", first("play misty for me")) // a title that looks like a command
    }
}
