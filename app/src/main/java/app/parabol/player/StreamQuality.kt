package app.parabol.player

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import app.parabol.data.MediaQuality

/** Picture and sound that are really coming in now; null while the stream is still starting. */
@androidx.annotation.OptIn(UnstableApi::class)
fun ExoPlayer.streamQuality(): MediaQuality? {
    if (playbackState != Player.STATE_READY) return null
    val video = videoFormat
    val audio = audioFormat
    val quality = MediaQuality(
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
    )
    return quality.takeIf { it.labels.isNotEmpty() }
}
