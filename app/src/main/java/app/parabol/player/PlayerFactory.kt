package app.parabol.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.Format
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
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.parabol.R

/** Creates ExoPlayer instances with the network settings Xtream providers need. */
@androidx.annotation.OptIn(UnstableApi::class)
object PlayerFactory {

    /** This device refused its normal audio output, so players start with plain stereo right away. */
    internal var stereoOnly = false

    /** [tap] hears the sound of what is downloaded. */
    fun create(context: Context, tap: SoundTap? = null): ExoPlayer {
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
        val output = AudioOutput(stereoOnly)
        val renderers = RenderersWithStereo(context, output)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(if (tap == null) DefaultMediaSourceFactory(dataSourceFactory) else DefaultMediaSourceFactory(dataSourceFactory, tap.extractors))
            .build()
            .also { outputs[it] = output }
    }

    /**
     * TVs and boxes often report that they take Dolby, DTS or surround sound and then refuse it,
     * which stops the video. Continues in plain stereo, which every device plays.
     * Returns false when this error is something else, or stereo was refused as well.
     */
    fun recoverAudio(player: ExoPlayer, error: PlaybackException): Boolean {
        val refused = error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED
        val output = outputs[player]
        if (!refused || output == null || output.stereo) return false
        stereoOnly = true
        output.stereo = true
        player.prepare() // keeps the position, and chooses the sound track again
        return true
    }

    /** Which of its two audio outputs a player uses. */
    internal class AudioOutput(@Volatile var stereo: Boolean)

    private val outputs = java.util.WeakHashMap<ExoPlayer, AudioOutput>()

    internal fun usesStereo(player: ExoPlayer): Boolean = outputs[player]?.stereo == true

    /**
     * Says it can't play anything while the other output is in use. ExoPlayer gives a sound track
     * to the first renderer that can play it, even when that renderer is switched off, and the
     * film then goes on without sound. So the renderers have to say no themselves.
     */
    private class SwitchedSink(sink: AudioSink, private val active: () -> Boolean) : ForwardingAudioSink(sink) {
        override fun supportsFormat(format: Format) = active() && super.supportsFormat(format)
        override fun getFormatSupport(format: Format) =
            if (active()) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED
    }

    /** Adds every audio renderer a second time, with an output that only gets decoded stereo. */
    private class RenderersWithStereo(context: Context, private val output: AudioOutput) : DefaultRenderersFactory(context) {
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
            val sinks = listOf(
                SwitchedSink(audioSink) { !output.stereo },
                SwitchedSink(stereoSink()) { output.stereo }
            )
            for (sink in sinks) {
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
