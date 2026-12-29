package app.parabol

import androidx.media3.common.PlaybackException
import app.parabol.player.PlaybackRetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.EOFException
import java.io.IOException

class PlaybackRetryTest {
    private val cutOff = PlaybackException.ERROR_CODE_IO_UNSPECIFIED

    @Test fun triesThreeTimesAndStartsCountingAgainAfterPlayingOn() {
        val retry = PlaybackRetry()
        val waits = List(4) { retry.delayFor(cutOff, 600_000) }
        assertEquals(listOf(1_000L, 3_000L, 6_000L, null), waits)
        assertEquals(1_000L, retry.delayFor(cutOff, 700_000))
    }

    @Test fun otherErrorsAreShownRightAway() {
        assertNull(PlaybackRetry().delayFor(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 0))
        assertNull(PlaybackRetry().delayFor(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, 0))
    }

    @Test fun causeNeverShowsTheAddress() {
        assertEquals("EOFException", PlaybackRetry.cause(IOException("outer", EOFException())))
        assertEquals(
            "IOException: Failed for … now",
            PlaybackRetry.cause(IOException("Failed for http://tv.example/movie/user/secret/1.mkv now"))
        )
    }

    @Test fun aBusyProviderGetsAnotherChanceButAMissingFileDoesNot() {
        val http = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        assertEquals(1_000L, PlaybackRetry().delayFor(http, 0, 403))
        assertEquals(1_000L, PlaybackRetry().delayFor(http, 0, 503))
        assertEquals(null, PlaybackRetry().delayFor(http, 0, 404))
    }
}
