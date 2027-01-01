package app.parabol.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.SideDecoder
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Listens along with the sound of an episode, on its way to the TV. Dolby and DTS often go to the TV
 * undecoded; then a copy is decoded here.
 */
@OptIn(UnstableApi::class)
class SoundTap(private val onPrint: (index: Int, print: Int) -> Unit) {
    @Volatile var listening = false

    // Only used on the worker.
    private val printer = SoundPrinter { index, print -> onPrint(index, print) }
    private var decoder: SideDecoder? = null
    private var decoderFormat: Format? = null
    private val waiting = AtomicInteger()

    fun release() {
        listening = false
        worker.execute { closeDecoder() }
    }

    private fun closeDecoder() {
        decoder?.release(); decoder = null; decoderFormat = null
    }

    private fun hear(format: Format, buffer: ByteBuffer, timeUs: Long) {
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) {
            val mono = mono(buffer, format.pcmEncoding, format.channelCount) ?: return
            later { printer.add(mono, format.sampleRate, timeUs) }
        } else {
            val copy = ByteArray(buffer.remaining()).also { buffer.get(it) }
            later {
                if (decoderFormat != format) {
                    closeDecoder()
                    decoderFormat = format
                    decoder = SideDecoder.create(format)
                }
                decoder?.decode(copy, timeUs) { sound, channels, rate, at ->
                    mono(sound, C.ENCODING_PCM_16BIT, channels)?.let { printer.add(it, rate, at) }
                }
            }
        }
    }

    /** Recognising an intro may never disturb the film: too busy, or an error, means not listening. */
    private fun later(work: () -> Unit) {
        if (waiting.get() > 200) return
        waiting.incrementAndGet()
        worker.execute {
            try { work() } catch (e: Exception) { listening = false } finally { waiting.decrementAndGet() }
        }
    }

    fun on(sink: AudioSink): AudioSink = object : ForwardingAudioSink(sink) {
        private var format: Format? = null
        private var offsetUs = 0L
        /** The sink didn't take all of the last buffer, and will be offered it again. */
        private var again = false

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            format = inputFormat
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
        }

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            offsetUs = outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            val f = format
            if (listening && !again && f != null) {
                hear(f, buffer.duplicate().order(ByteOrder.nativeOrder()), presentationTimeUs - offsetUs)
            }
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount).also { again = !it }
        }

        override fun flush() { again = false; super.flush() }
        override fun reset() { again = false; super.reset() }
    }

    companion object {
        /** One thread for everything about intros, also after the player has closed. */
        internal val worker = Executors.newSingleThreadExecutor { work ->
            Thread(work, "intro").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
        }

        internal fun mono(buffer: ByteBuffer, encoding: Int, channels: Int): FloatArray? {
            if (channels < 1) return null
            return when (encoding) {
                C.ENCODING_PCM_16BIT -> {
                    val s = buffer.asShortBuffer()
                    FloatArray(s.remaining() / channels) { var x = 0f; repeat(channels) { x += s.get() }; x / channels / 32768f }
                }
                C.ENCODING_PCM_FLOAT -> {
                    val s = buffer.asFloatBuffer()
                    FloatArray(s.remaining() / channels) { var x = 0f; repeat(channels) { x += s.get() }; x / channels }
                }
                else -> null
            }
        }
    }
}
