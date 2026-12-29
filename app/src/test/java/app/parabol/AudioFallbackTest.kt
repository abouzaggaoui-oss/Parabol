package app.parabol

import android.app.Application
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.test.core.app.ApplicationProvider
import app.parabol.player.PlayerFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioFallbackTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val refused = PlaybackException("refused", null, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)

    @Before @After fun reset() { PlayerFactory.stereoOnly = false }

    @Test fun refusedAudioContinuesInStereoOnce() {
        val player = PlayerFactory.create(app)
        player.setMediaItem(MediaItem.fromUri("http://server.example/movie/u/p/1.mkv"), 90_000)
        val parameters = { (player.trackSelector as DefaultTrackSelector).parameters }
        val audio = (0 until player.rendererCount).filter { player.getRendererType(it) == C.TRACK_TYPE_AUDIO }
        assertTrue(audio.size >= 2 && audio.size % 2 == 0)
        val (normal, stereo) = audio.chunked(audio.size / 2)
        assertTrue(normal.none { parameters().getRendererDisabled(it) } && stereo.all { parameters().getRendererDisabled(it) })

        assertFalse(PlayerFactory.recoverAudio(player, PlaybackException("net", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
        assertTrue(PlayerFactory.recoverAudio(player, refused))
        assertTrue(normal.all { parameters().getRendererDisabled(it) } && stereo.none { parameters().getRendererDisabled(it) })
        assertEquals(Player.STATE_BUFFERING, player.playbackState)
        assertEquals(90_000, player.currentPosition)
        assertFalse("no endless retries", PlayerFactory.recoverAudio(player, refused))
        player.release()

        val next = PlayerFactory.create(app)
        assertTrue("the next film starts in stereo", PlayerFactory.usesStereo(next))
        next.release()
    }

    @Test fun mixNeverGetsLouderThanTheSource() {
        for (channels in 1..8) {
            val mix = PlayerFactory.stereoMix(channels)
            assertEquals(channels * 2, mix.size)
            for (side in 0..1) {
                val total = mix.filterIndexed { i, _ -> i % 2 == side }.sum()
                assertTrue("$channels: $total", total in 0.99f..1.001f)
            }
        }
    }
}
