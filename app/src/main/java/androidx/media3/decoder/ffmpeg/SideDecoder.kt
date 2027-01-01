package androidx.media3.decoder.ffmpeg

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** FFmpeg's sound decoder without a player around it. In this package because the decoder isn't public. */
@OptIn(UnstableApi::class)
class SideDecoder private constructor(private val decoder: FfmpegAudioDecoder) {

    /** [onSound] gets 16-bit sound with its number of channels, rate and time. */
    fun decode(data: ByteArray, timeUs: Long, onSound: (ByteBuffer, Int, Int, Long) -> Unit) {
        var input = decoder.dequeueInputBuffer()
        var tries = 0
        while (input == null && tries++ < 50) {
            drain(onSound)
            Thread.sleep(2)
            input = decoder.dequeueInputBuffer()
        }
        if (input == null) return
        input.ensureSpaceForWrite(data.size)
        input.data!!.put(data)
        input.flip()
        input.timeUs = timeUs
        decoder.queueInputBuffer(input)
        drain(onSound)
    }

    private fun drain(onSound: (ByteBuffer, Int, Int, Long) -> Unit) {
        while (true) {
            val output = decoder.dequeueOutputBuffer() ?: return
            output.data?.let {
                if (it.hasRemaining()) onSound(it.duplicate().order(ByteOrder.nativeOrder()), decoder.channelCount, decoder.sampleRate, output.timeUs)
            }
            output.release()
        }
    }

    fun release() = decoder.release()

    companion object {
        fun create(format: Format): SideDecoder? {
            val type = format.sampleMimeType ?: return null
            if (!FfmpegLibrary.isAvailable() || !FfmpegLibrary.supportsFormat(type)) return null
            return SideDecoder(FfmpegAudioDecoder(format, 8, 8, 64 * 1024, false))
        }
    }
}
