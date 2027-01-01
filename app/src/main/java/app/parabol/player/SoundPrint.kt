package app.parabol.player

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Turns sound into one number for every tenth of a second of an episode: how the loudness of 33
 * tones changes. The same music gives nearly the same numbers, also after another compression.
 * Nobody can turn them back into sound.
 */
class SoundPrinter(private val onPrint: (index: Int, print: Int) -> Unit) {
    private var rate = 0
    private var step = 1
    private var bands = IntArray(0)
    private val ring = FloatArray(SIZE)
    private var filled = 0L
    /** Where the next sample belongs in the episode, in microseconds. */
    private var nextUs = 0.0
    private var nextIndex = 0
    private var sum = 0f
    private var summed = 0
    private val earlier = HashMap<Int, FloatArray>()

    /** [samples] are mono, between -1 and 1, and start at [timeUs] in the episode. */
    fun add(samples: FloatArray, sampleRate: Int, timeUs: Long) {
        if (sampleRate <= 0) return
        if (sampleRate != rate) {
            rate = sampleRate
            step = (rate / 8000f).roundToInt().coerceAtLeast(1)
            val perBin = rate.toFloat() / step / SIZE
            bands = IntArray(BANDS + 1) { (LOW * (HIGH / LOW).pow(it / BANDS.toFloat()) / perBin).roundToInt().coerceAtMost(SIZE / 2) }
            startAt(timeUs)
        } else if (kotlin.math.abs(timeUs - nextUs) > 40_000) {
            startAt(timeUs) // somewhere else in the episode
        }
        val sampleUs = 1_000_000.0 / rate
        for (sample in samples) {
            sum += sample
            nextUs += sampleUs
            if (++summed < step) continue
            ring[(filled++ % SIZE).toInt()] = sum / step
            sum = 0f; summed = 0
            if (nextUs >= nextIndex * STEP_US) {
                if (filled >= SIZE) print(nextIndex)
                nextIndex++
            }
        }
    }

    private fun startAt(timeUs: Long) {
        nextUs = timeUs.toDouble()
        nextIndex = (timeUs.coerceAtLeast(0) / STEP_US).toInt() + 1
        filled = 0; sum = 0f; summed = 0
        earlier.clear()
    }

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)

    private fun print(index: Int) {
        val first = (filled % SIZE).toInt()
        for (i in 0 until SIZE) { re[i] = ring[(first + i) % SIZE] * window[i]; im[i] = 0f }
        fft(re, im)
        val now = FloatArray(BANDS) { b ->
            var energy = 0f
            for (i in bands[b] until maxOf(bands[b + 1], bands[b] + 1)) energy += re[i] * re[i] + im[i] * im[i]
            energy
        }
        earlier[index] = now
        val before = earlier.remove(index - 2) ?: return
        if (now.sum() < SILENCE || before.sum() < SILENCE) return onPrint(index, SILENT)
        var bits = 0
        for (b in 0 until 32) {
            if (now[b] - now[b + 1] - (before[b] - before[b + 1]) > 0) bits = bits or (1 shl b)
        }
        onPrint(index, if (bits == 0 || bits == SILENT) 2 else bits)
    }

    companion object {
        const val PER_SECOND = 10
        const val STEP_US = 1_000_000.0 / PER_SECOND
        const val SILENT = 1
        private const val SIZE = 2048
        private const val BANDS = 33
        private const val LOW = 300f
        private const val HIGH = 3000f
        private const val SILENCE = 0.05f
        private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (SIZE - 1))).toFloat() }
        private val cosines = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
        private val sines = FloatArray(SIZE / 2) { -sin(2 * PI * it / SIZE).toFloat() }

        private fun fft(re: FloatArray, im: FloatArray) {
            var j = 0
            for (i in 1 until SIZE) {
                var bit = SIZE shr 1
                while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
                j = j xor bit
                if (i < j) { val t = re[i]; re[i] = re[j]; re[j] = t }
            }
            var len = 2
            while (len <= SIZE) {
                val half = len / 2
                val jump = SIZE / len
                for (start in 0 until SIZE step len) for (k in 0 until half) {
                    val c = cosines[k * jump]; val s = sines[k * jump]
                    val a = start + k; val b = a + half
                    val x = re[b] * c - im[b] * s; val y = re[b] * s + im[b] * c
                    re[b] = re[a] - x; im[b] = im[a] - y
                    re[a] += x; im[a] += y
                }
                len *= 2
            }
        }
    }
}

/** Compares the numbers of [SoundPrinter]. In a list, 0 stands for a moment that was not heard. */
object IntroMatch {
    private const val SECOND = SoundPrinter.PER_SECOND
    /** Shorter is a jingle or the logo of the maker. */
    private const val SHORTEST = 12 * SECOND
    /** Longer is the same episode once more. */
    private const val LONGEST = 180 * SECOND
    private const val WINDOW = 3 * SECOND
    private const val AFTER = 3 * SECOND
    private const val HEARD = 4 * SECOND
    /** Part of the 32 bits that may differ; half of them do for sounds that have nothing in common. */
    private const val ALIKE = 0.35f

    /**
     * The longest part that both episodes have, as places in [b]; null when there is none (yet).
     * Both must have been heard for a while after it: someone who stops or jumps ahead halfway
     * through an intro doesn't show where it ends.
     */
    fun common(a: IntArray, b: IntArray): IntRange? {
        var best: IntRange? = null
        for (shift in -(a.size - SHORTEST)..(b.size - SHORTEST)) { // b[i] next to a[i - shift]
            val from = maxOf(0, shift); val to = minOf(b.size, a.size + shift)
            if (to - from < SHORTEST) continue
            var different = 0; var heard = 0; var runStart = -1
            for (i in from..to) {
                if (i < to) {
                    val d = differ(a[i - shift], b[i]); if (d >= 0) { different += d; heard++ }
                }
                if (i - WINDOW >= from) {
                    val d = differ(a[i - WINDOW - shift], b[i - WINDOW]); if (d >= 0) { different -= d; heard-- }
                }
                val alike = i < to && i - from >= WINDOW - 1 && heard >= WINDOW * 2 / 3 && different < heard * 32 * ALIKE
                if (alike && runStart < 0) runStart = i
                if (!alike && runStart >= 0) {
                    val found = trim(a, b, shift, runStart - WINDOW + 1, i - 1)
                    val after = found.last + 1..found.last + AFTER
                    if (found.count() in SHORTEST..LONGEST && found.count() > (best?.count() ?: 0) &&
                        after.last < to && after.all { a[it - shift] != 0 && b[it] != 0 }
                    ) best = found
                    runStart = -1
                }
            }
        }
        return best
    }

    /** The places around the edges are only partly alike; keep what is. */
    private fun trim(a: IntArray, b: IntArray, shift: Int, first: Int, last: Int): IntRange {
        fun alike(from: Int): Boolean {
            var different = 0; var heard = 0
            for (i in from until from + 5) {
                if (i !in first..last) continue
                val d = differ(a[i - shift], b[i]); if (d >= 0) { different += d; heard++ }
            }
            return heard >= 3 && different < heard * 32 * ALIKE
        }
        var start = first
        while (start < last && !alike(start)) start++
        var end = last
        while (end > start && !alike(end - 4)) end--
        return start..end
    }

    /** Where in [intro] the sound up to and including [now] in [sound] is, or null when it is something else. */
    fun locate(intro: IntArray, sound: IntArray, now: Int): Int? {
        if (now < HEARD - 1) return null
        var best: Int? = null; var least = 0.32f
        for (place in HEARD - 1 until intro.size) {
            var different = 0; var heard = 0
            for (back in 0 until HEARD) {
                val d = differ(intro[place - back], sound[now - back]); if (d >= 0) { different += d; heard++ }
            }
            if (heard < HEARD * 3 / 4) continue
            val part = different / (heard * 32f)
            if (part < least) { least = part; best = place }
        }
        return best
    }

    private fun differ(x: Int, y: Int) = if (x in 0..SoundPrinter.SILENT || y in 0..SoundPrinter.SILENT) -1 else Integer.bitCount(x xor y)
}
