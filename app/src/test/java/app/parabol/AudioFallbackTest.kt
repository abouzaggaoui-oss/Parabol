package app.parabol

import android.app.Application
import android.media.MediaFormat
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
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
import org.robolectric.shadows.MediaCodecInfoBuilder
import org.robolectric.shadows.ShadowMediaCodecList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioFallbackTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val refused = PlaybackException("refused", null, PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)

    @Before @After fun reset() { PlayerFactory.stereoOnly = false }

    /** In stereo a film must really have a sound track selected: 2.11.0 went on silently. */
    @Test fun soundIsSelectedBeforeAndAfterTheFallback() {
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(MediaFormat.createAudioFormat("audio/ac3", 48_000, 6)).build()
        ShadowMediaCodecList.addCodec(
            MediaCodecInfoBuilder.newBuilder().setName("test.ac3").setCapabilities(capabilities).build()
        )
        val player = PlayerFactory.create(app)
        assertEquals(listOf("audio/ac3"), selectedAudio(player))
        assertTrue(PlayerFactory.recoverAudio(player, refused))
        assertEquals(listOf("audio/ac3"), selectedAudio(player))
        player.release()
    }

    private fun selectedAudio(player: ExoPlayer): List<String?> {
        val film = TrackGroup(Format.Builder().setSampleMimeType("audio/ac3").setChannelCount(6).setSampleRate(48_000).build())
        val result = player.trackSelector!!.selectTracks(
            Array(player.rendererCount) { player.getRenderer(it).capabilities }, TrackGroupArray(film),
            MediaSource.MediaPeriodId(Any()), Timeline.EMPTY
        )
        return result.selections.filterNotNull().map { it.selectedFormat.sampleMimeType }
    }

    @Test fun refusedAudioContinuesInStereoOnce() {
        val player = PlayerFactory.create(app)
        player.setMediaItem(MediaItem.fromUri("http://server.example/movie/u/p/1.mkv"), 90_000)
        assertFalse(PlayerFactory.usesStereo(player))

        assertFalse(PlayerFactory.recoverAudio(player, PlaybackException("net", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
        assertTrue(PlayerFactory.recoverAudio(player, refused))
        assertTrue(PlayerFactory.usesStereo(player))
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
