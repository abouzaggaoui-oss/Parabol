package app.parabol.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.parabol.data.MediaQuality
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Picture and sound that are really coming in now; null while the stream is still starting. */
@androidx.annotation.OptIn(UnstableApi::class)
fun ExoPlayer.streamQuality(): MediaQuality? =
    if (playbackState != Player.STATE_READY) null else qualityOf(videoFormat, audioFormat)

/** The best picture and sound a file offers. */
@androidx.annotation.OptIn(UnstableApi::class)
internal fun qualityOf(tracks: Tracks): MediaQuality? {
    fun formats(type: Int) = tracks.groups.filter { it.type == type }.flatMap { g -> (0 until g.length).map { g.getTrackFormat(it) } }
    return qualityOf(
        formats(C.TRACK_TYPE_VIDEO).maxByOrNull { it.height },
        formats(C.TRACK_TYPE_AUDIO).maxByOrNull { it.channelCount }
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun qualityOf(video: Format?, audio: Format?): MediaQuality? = MediaQuality(
    width = video?.width ?: 0,
    height = video?.height ?: 0,
    hdr = when {
        video?.sampleMimeType == MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
        video?.colorInfo?.colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR"
        video?.colorInfo?.colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
        else -> null
    },
    audioCodec = audio?.sampleMimeType,
    channels = audio?.channelCount ?: 0
).takeIf { it.labels.isNotEmpty() }

/**
 * Reads picture and sound from the start of a file, for providers that don't list them.
 * Nothing is played. [stop] closes the connection at once: many subscriptions allow only one.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class QualityProbe {
    private var player: ExoPlayer? = null

    fun stop() {
        player?.release()
        player = null
    }

    suspend fun read(context: Context, url: String): MediaQuality? {
        known[url]?.let { return it }
        // Someone who is only passing by doesn't need a connection.
        delay(400)
        val exo = PlayerFactory.create(context)
        player = exo
        try {
            exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            exo.setMediaItem(MediaItem.fromUri(url))
            exo.prepare()
            return withTimeoutOrNull(12_000) {
                while (player === exo && exo.playerError == null && exo.currentTracks.isEmpty) delay(100)
                if (player === exo) qualityOf(exo.currentTracks) else null
            }?.also { known[url] = it }
        } finally {
            if (player === exo) stop()
        }
    }

    private companion object {
        /** Until the app closes. Links contain the password, so this is never stored. */
        val known = java.util.concurrent.ConcurrentHashMap<String, MediaQuality>()
    }
}
