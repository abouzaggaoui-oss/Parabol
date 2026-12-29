package app.parabol.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import app.parabol.R

/** Creates ExoPlayer instances with the network settings Xtream providers need. */
@androidx.annotation.OptIn(UnstableApi::class)
object PlayerFactory {

    /** This device refused its normal audio output, so players start with plain stereo right away. */
    internal var stereoOnly = false

    fun create(context: Context): ExoPlayer {
        // Many Xtream panels redirect http -> https (load balancers/CDNs). ExoPlayer does NOT
        // follow cross-protocol redirects by default, which made such streams silently fail.
        // Some providers also reject ExoPlayer's default user agent.
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("Parabol/2.2 (Android)")
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        // DefaultDataSource keeps content:// and file:// links working.
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        // Movies often have AC3 / E-AC3 / DTS / TrueHD audio, which many
        // phones and TV boxes can't decode. The FFmpeg extension decodes those in software when
        // the device can't. Decoder fallback tries another (e.g. software) video decoder when the
        // first one fails to start.
        val renderers = RenderersWithStereo(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setTrackSelector(DefaultTrackSelector(context))
            .build()
            .also { useAudioOutput(it, stereoOnly) }
    }

    /**
     * TVs and boxes often report that they take Dolby, DTS or surround sound and then refuse it,
     * which stops the video. Continues in plain stereo, which every device plays.
     * Returns false when this error is something else, or stereo was refused as well.
     */
    fun recoverAudio(player: ExoPlayer, error: PlaybackException): Boolean {
        val refused = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
        if (!refused || usesStereo(player)) return false
        stereoOnly = true
        useAudioOutput(player, stereo = true)
        player.prepare() // keeps the position
        return true
    }

    private fun audioRenderers(player: ExoPlayer) =
        (0 until player.rendererCount).filter { player.getRendererType(it) == C.TRACK_TYPE_AUDIO }

    /** The first half of the audio renderers is the normal output, the second half plain stereo. */
    private fun useAudioOutput(player: ExoPlayer, stereo: Boolean) {
        val selector = player.trackSelector as DefaultTrackSelector
        val audio = audioRenderers(player)
        val parameters = selector.buildUponParameters()
        audio.forEachIndexed { i, renderer ->
            parameters.setRendererDisabled(renderer, (i >= audio.size / 2) != stereo)
        }
        selector.setParameters(parameters)
    }

    internal fun usesStereo(player: ExoPlayer): Boolean =
        (player.trackSelector as DefaultTrackSelector).parameters.getRendererDisabled(audioRenderers(player).first())

    /** Adds every audio renderer a second time, with an output that only gets decoded stereo. */
    private class RenderersWithStereo(context: Context) : DefaultRenderersFactory(context) {
        override fun buildAudioRenderers(
            context: Context,
            extensionRendererMode: Int,
            mediaCodecSelector: MediaCodecSelector,
            enableDecoderFallback: Boolean,
            audioSink: AudioSink,
            eventHandler: Handler,
            eventListener: AudioRendererEventListener,
            out: ArrayList<Renderer>
        ) {
            for (sink in listOf(audioSink, stereoSink())) {
                super.buildAudioRenderers(
                    context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback,
                    sink, eventHandler, eventListener, out
                )
            }
        }
    }

    // The builder without a context doesn't ask the device what it supports: no passthrough.
    @Suppress("DEPRECATION")
    private fun stereoSink(): AudioSink {
        val mixer = ChannelMixingAudioProcessor()
        for (channels in 1..8) {
            mixer.putChannelMixingMatrix(ChannelMixingMatrix(channels, 2, stereoMix(channels)))
        }
        return DefaultAudioSink.Builder()
            .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
            .setAudioProcessors(arrayOf(mixer))
            .build()
    }

    /**
     * How loud each channel is in left and right, as [L, R] per channel in Android's order
     * (front left, front right, center, bass, then surrounds). Adds up to at most 1 per side,
     * so loud scenes don't distort.
     */
    internal fun stereoMix(channels: Int): FloatArray {
        val l = 1f to 0f
        val r = 0f to 1f
        val center = 0.7f to 0.7f
        val bass = 0f to 0f
        val sl = 0.7f to 0f
        val sr = 0f to 0.7f
        val back = 0.5f to 0.5f
        val mix = when (channels) {
            1 -> listOf(1f to 1f)
            2 -> listOf(l, r)
            3 -> listOf(l, r, center)
            4 -> listOf(l, r, sl, sr)
            5 -> listOf(l, r, center, sl, sr)
            6 -> listOf(l, r, center, bass, sl, sr)
            7 -> listOf(l, r, center, bass, sl, sr, back)
            else -> listOf(l, r, center, bass, sl, sr, sl, sr)
        }
        val loudest = maxOf(1f, mix.map { it.first }.sum(), mix.map { it.second }.sum())
        return mix.flatMap { listOf(it.first / loudest, it.second / loudest) }.toFloatArray()
    }

    /** A short Dutch/English explanation of why playback failed, for the error message. */
    fun describe(context: Context, error: PlaybackException): String {
        val cause = error.cause
        val res = when {
            cause is HttpDataSource.InvalidResponseCodeException ->
                return context.getString(R.string.player_error_http, cause.responseCode)
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                R.string.player_error_network
            error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                R.string.player_error_codec
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ->
                R.string.player_error_audio
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ->
                return context.getString(R.string.player_error_read) + " (" + PlaybackRetry.cause(error) + ")"
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                R.string.player_error_container
            else -> R.string.player_error_vod
        }
        return context.getString(res) + " (" + error.errorCodeName + ")"
    }
}
