package app.parabol

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import app.parabol.player.PlayerFactory
import app.parabol.player.SubtitleChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubtitleChoiceTest {
    private fun text(id: String, language: String?, label: String? = null, flags: Int = 0, supported: Boolean = true) = Tracks.Group(
        TrackGroup(id, Format.Builder().setId(id).setSampleMimeType("application/x-subrip").setLanguage(language).setLabel(label).setSelectionFlags(flags).build()),
        false, intArrayOf(if (supported) C.FORMAT_HANDLED else C.FORMAT_UNSUPPORTED_TYPE), booleanArrayOf(false)
    )
    private fun best(choice: SubtitleChoice, vararg groups: Tracks.Group) = choice.best(Tracks(groups.toList()))?.first?.mediaTrackGroup?.id

    @Test fun findsDutch() {
        val en = text("en", "eng")
        for (code in listOf("nl", "dut", "nld", "nl-BE")) assertEquals(code, "x", best(SubtitleChoice.DUTCH, en, text("x", code)))
        for (label in listOf("Nederlands", "Dutch (SRT)", "NL")) {
            assertEquals(label, "x", best(SubtitleChoice.DUTCH, en, text("x", null, label)))
            assertEquals(label, "x", best(SubtitleChoice.DUTCH, en, text("x", "und", label)))
        }
        assertNull(best(SubtitleChoice.DUTCH, en, text("de", "ger", "Deutsch"), text("x", null, "Online"), text("y", null)))
        assertNull(best(SubtitleChoice.DUTCH, text("x", "nl", supported = false)))
        assertEquals("en", best(SubtitleChoice.ENGLISH, text("x", "nl"), en))
        assertNull(best(SubtitleChoice.AUTO, en))
        assertNull(best(SubtitleChoice.OFF, en))
    }

    @Test fun prefersTheFullOnes() {
        val signs = text("signs", "nl", flags = C.SELECTION_FLAG_FORCED or C.SELECTION_FLAG_DEFAULT)
        val hearing = text("hearing", "nl", "Dutch SDH")
        assertEquals("full", best(SubtitleChoice.DUTCH, signs, hearing, text("full", "nl")))
        assertEquals("hearing", best(SubtitleChoice.DUTCH, signs, hearing))
        assertEquals("signs", best(SubtitleChoice.DUTCH, signs))
    }

    @Test fun setsUpThePlayer() {
        val player = PlayerFactory.create(RuntimeEnvironment.getApplication())
        SubtitleChoice.DUTCH.applyTo(player)
        assertEquals(listOf("nl"), player.trackSelectionParameters.preferredTextLanguages)
        val dutch = text("x", null, "Nederlands")
        SubtitleChoice.DUTCH.correct(player, Tracks(listOf(text("en", "en"), dutch)))
        assertTrue(dutch.mediaTrackGroup in player.trackSelectionParameters.overrides)
        SubtitleChoice.OFF.applyTo(player)
        assertTrue(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        SubtitleChoice.AUTO.applyTo(player)
        assertFalse(C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes)
        player.release()
        assertEquals(SubtitleChoice.AUTO, SubtitleChoice.of(null))
    }
}
