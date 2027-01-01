package app.parabol.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.SideDecoder
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.SubtitleParser
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Listens to the sound of episodes as soon as it is downloaded, which is up to a minute before it
 * is played. Decodes its own copy, so it doesn't matter what the TV does with the sound.
 */
@OptIn(UnstableApi::class)
class SoundTap(private val wanted: (url: String) -> Boolean, private val onPrint: (url: String, index: Int, print: Int) -> Unit) {
    /** Sound that was downloaded but not decoded yet, in bytes. */
    private val waiting = AtomicInteger()

    val extractors: ExtractorsFactory = object : ExtractorsFactory {
        private val real = DefaultExtractorsFactory()
        override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory) =
            apply { real.setSubtitleParserFactory(subtitleParserFactory) }
        @Deprecated("In the interface")
        override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean) =
            @Suppress("DEPRECATION") apply { real.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled) }
        override fun createExtractors(): Array<Extractor> = real.createExtractors()
        override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
            val all = real.createExtractors(uri, responseHeaders)
            if (!wanted(uri.toString())) return all
            return Array(all.size) { Tapped(all[it], uri.toString()) }
        }
    }

    private inner class Tapped(private val real: Extractor, private val url: String) : Extractor {
        private var copy: Copy? = null
        override fun sniff(input: ExtractorInput) = real.sniff(input)
        override fun getSniffFailureDetails() = real.sniffFailureDetails
        override fun getUnderlyingImplementation(): Extractor = real.underlyingImplementation
        override fun read(input: ExtractorInput, seekPosition: PositionHolder) = real.read(input, seekPosition)
        override fun seek(position: Long, timeUs: Long) {
            copy?.clear()
            real.seek(position, timeUs)
        }
        override fun release() {
            copy?.close()
            real.release()
        }
        override fun init(output: ExtractorOutput) = real.init(object : ExtractorOutput by output {
            override fun track(id: Int, type: Int): TrackOutput {
                val track = output.track(id, type)
                if (type != C.TRACK_TYPE_AUDIO) return track
                // The first one, so the episodes are compared in the same language.
                val mine = copy
                if (mine != null) return if (mine.id == id) mine else track
                return Copy(id, track, url).also { copy = it }
            }
        })
    }

    /** Passes a sound track on and keeps a copy of every piece of sound. */
    private inner class Copy(val id: Int, private val real: TrackOutput, url: String) : TrackOutput {
        private var format: Format? = null
        private var data = ByteArray(16 * 1024)
        private var size = 0
        private var wrong = false
        private val packets = ArrayList<Pair<Long, ByteArray>>()

        // Only used on the worker.
        private val printer = SoundPrinter { index, print -> onPrint(url, index, print) }
        private var decoder: SideDecoder? = null
        private var decoderFormat: Format? = null

        override fun format(format: Format) {
            this.format = format
            real.format(format)
        }

        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
            room(length)
            val read = input.read(data, size, length)
            if (read == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return read
                throw java.io.EOFException()
            }
            real.sampleData(ParsableByteArray(data.copyOfRange(size, size + read)), read, sampleDataPart)
            size += read
            return read
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            room(length)
            System.arraycopy(data.data, data.position, this.data, size, length)
            size += length
            real.sampleData(data, length, sampleDataPart)
        }

        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
            real.sampleMetadata(timeUs, flags, size, offset, cryptoData)
            val end = this.size - offset
            if (end - size >= 0 && timeUs < LISTEN_US && !wrong && waiting.get() < MAX_WAITING) {
                packets.add(timeUs to data.copyOfRange(end - size, end))
                if (packets.size >= 16) hear()
            }
            System.arraycopy(data, end.coerceAtLeast(0), data, 0, offset.coerceAtMost(this.size))
            this.size = offset.coerceAtMost(this.size)
        }

        private fun room(length: Int) {
            if (size + length > data.size) data = data.copyOf(maxOf(data.size * 2, size + length))
        }

        /** Recognising an intro may never disturb the film, so an error only means not listening. */
        private fun hear() {
            val sound = packets.toList()
            val f = format ?: return
            packets.clear()
            val bytes = sound.sumOf { it.second.size }
            waiting.addAndGet(bytes)
            worker.execute {
                try {
                    if (decoderFormat != f) {
                        decoder?.release()
                        decoderFormat = f
                        decoder = SideDecoder.create(f)
                    }
                    for ((time, packet) in sound) decoder?.decode(packet, time) { pcm, channels, rate, at ->
                        printer.add(mono(pcm, channels), rate, at)
                    }
                } catch (e: Exception) { wrong = true } finally { waiting.addAndGet(-bytes) }
            }
        }

        fun clear() {
            size = 0
            packets.clear()
        }

        fun close() = worker.execute { decoder?.release(); decoder = null; decoderFormat = null }
    }

    companion object {
        /** Intros come in the first ten minutes or so, sometimes after a recap or a long opening scene. */
        const val LISTEN_SECONDS = 15 * 60
        private const val LISTEN_US = LISTEN_SECONDS * 1_000_000L
        private const val MAX_WAITING = 16 * 1024 * 1024

        /** Does everything about intros in order, also after the player has closed. */
        internal val worker = Executors.newSingleThreadExecutor { work ->
            Thread(work, "intro").apply { priority = Thread.NORM_PRIORITY - 2; isDaemon = true }
        }

        internal fun mono(buffer: ByteBuffer, channels: Int): FloatArray {
            val s = buffer.asShortBuffer()
            return FloatArray(s.remaining() / channels) { var x = 0f; repeat(channels) { x += s.get() }; x / channels / 32768f }
        }
    }
}
