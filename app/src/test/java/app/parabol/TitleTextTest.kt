package app.parabol

import app.parabol.data.TitleText
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
