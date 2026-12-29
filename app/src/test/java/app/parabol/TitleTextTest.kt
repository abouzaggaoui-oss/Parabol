package app.parabol

import app.parabol.data.Surprise
import app.parabol.data.TitleText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TitleTextTest {
    @Test fun removesWhatProvidersAdd() {
        mapOf(
            "NL | Stad van Glas" to "Stad van Glas",
            "| 4K HDR10+ Stad van Glas" to "Stad van Glas",
            "NL | 4K HDR10+ | Stad van Glas (2024)" to "Stad van Glas (2024)",
            "|NL| Stad van Glas [4K]" to "Stad van Glas",
            "4K-NL - Stad van Glas" to "Stad van Glas",
            "EN - Noorderzon UHD" to "Noorderzon",
            "[NL] Noorderzon (HDR, NL)" to "Noorderzon",
            "MULTI SUBS | Noorderzon" to "Noorderzon"
        ).forEach { (name, clean) -> assertEquals(name, clean, TitleText.clean(name)) }
    }

    @Test fun leavesRealTitlesAlone() {
        for (title in listOf("1917", "IT", "UP", "Us", "In de Tuin", "NL | IT", "De Mist", "Spider-Boy: Ver van Huis", "Be Kind", "Atmosfeer", "HDtest", "A - Z", "Maan 3")) {
            assertEquals(title.removePrefix("NL | "), TitleText.clean(title))
        }
        assertEquals("", TitleText.clean(""))
    }

    private fun pick(count: Int, score: (Int) -> Double?, recent: List<Int> = emptyList()) =
        Surprise.pick((1..count).toList(), { it }, score, recent, Random(1))

    @Test fun surprisePrefersGoodTitlesAndNewOnes() {
        assertNull(pick(0, { 9.0 }))
        repeat(50) { assertTrue(Surprise.pick((1..100).toList(), { it }, { if (it > 50) 8.0 else 3.0 }, emptyList())!! > 50) }
        assertEquals(3, pick(3, { null }, recent = listOf(1, 2)))
        assertTrue(pick(2, { null }, recent = listOf(1, 2)) in 1..2)
    }

    @Test fun adultGroupsAreRecognized() {
        for (name in listOf("XXX | Films", "NL | Adults", "18+", "For Adult Only", "Erotiek")) assertTrue(name, Surprise.isAdult(name))
        for (name in listOf("Actie", "Adulting", "Essex", "Kids 6+", "Drama 2018")) assertFalse(name, Surprise.isAdult(name))
    }
}
