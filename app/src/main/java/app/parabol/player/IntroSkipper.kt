package app.parabol.player

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/** What is known about the intros of the series, on this device. */
class IntroStore(private val dir: File) {
    /** [intros] newest first; [heard] holds the start of the episodes watched last, by episode. */
    class Series(val intros: List<IntArray> = emptyList(), val heard: List<Pair<String, IntArray>> = emptyList())

    private fun file(series: String) = File(dir, series.replace(Regex("[^A-Za-z0-9_-]"), "-"))

    fun load(series: String): Series = try {
        DataInputStream(file(series).inputStream().buffered()).use { s ->
            require(s.readInt() == VERSION)
            fun ints() = IntArray(s.readInt().also { require(it in 0..100_000) }) { s.readInt() }
            Series(List(s.readInt()) { ints() }, List(s.readInt()) { s.readUTF() to ints() })
        }
    } catch (e: Exception) { Series() }

    fun save(series: String, known: Series) {
        try {
            dir.mkdirs()
            val temporary = File(dir, "new")
            DataOutputStream(temporary.outputStream().buffered()).use { s ->
                fun ints(x: IntArray) { s.writeInt(x.size); x.forEach(s::writeInt) }
                s.writeInt(VERSION)
                s.writeInt(known.intros.size); known.intros.forEach(::ints)
                s.writeInt(known.heard.size); known.heard.forEach { s.writeUTF(it.first); ints(it.second) }
            }
            temporary.renameTo(file(series))
            dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_SERIES).forEach { it.delete() }
        } catch (e: java.io.IOException) { /* full disk: then without */ }
    }

    fun deleteAccount(account: String) {
        dir.listFiles().orEmpty().filter { it.name.startsWith("$account-") }.forEach { it.delete() }
    }

    companion object {
        private const val VERSION = 1
        private const val MAX_SERIES = 60
        fun of(context: android.content.Context) = IntroStore(File(context.filesDir, "intros"))
    }
}

/**
 * Finds the intro of a series by itself: it is the sound that two episodes have in common. Sound
 * comes in before it is played, so that often works out while the second episode plays already.
 * Everything but [position] runs on the worker.
 */
class IntroSkipper(private val store: IntroStore, private val worker: Executor = SoundTap.worker) {
    class Episode(val series: String, val id: String)

    private class Heard(val episode: Episode, var known: IntroStore.Series) {
        val sound = IntArray(SoundTap.LISTEN_SECONDS * SoundPrinter.PER_SECOND)
        var end = 0
        var comparedTo = 0
        @Volatile var intro: LongRange? = null
    }

    @Volatile private var episodes: Map<String, Episode> = emptyMap()
    private val heard = ConcurrentHashMap<String, Heard>()

    /** What can be played, by link. */
    fun expect(episodes: Map<String, Episode>) { this.episodes = episodes }

    fun knows(url: String) = url in episodes

    /** The sound at a tenth of a second of an episode. */
    fun onPrint(url: String, index: Int, print: Int) {
        val episode = episodes[url] ?: return
        val h = heard.getOrPut(url) { Heard(episode, store.load(episode.series)) }
        if (index !in h.sound.indices) return
        h.sound[index] = print
        if (index + 1 < h.end) h.comparedTo = minOf(h.comparedTo, index) // gone back to a part that was skipped
        h.end = index + 1
        if (h.intro != null) return
        for (intro in h.known.intros) {
            val place = IntroMatch.locate(intro, h.sound, index) ?: continue
            h.intro = (index - place) * STEP_MS..(index + intro.size - 1 - place) * STEP_MS
            return
        }
        if (h.end - h.comparedTo >= COMPARE_EVERY) compare(h)
    }

    private fun compare(h: Heard) {
        // Far enough back for a whole intro that ends in the new part.
        val from = maxOf(0, h.comparedTo - IntroMatch.LONGEST - COMPARE_EVERY)
        h.comparedTo = h.end
        val part = h.sound.copyOfRange(from, h.end)
        val session = heard.values.filter { it !== h && it.episode.series == h.episode.series }
            .map { it.episode.id to it.sound.copyOf(it.end) }
        val others = (session + h.known.heard).filter { it.first != h.episode.id }.distinctBy { it.first }
        val found = others.firstNotNullOfOrNull { IntroMatch.common(it.second, part) } ?: return
        h.intro = (from + found.first) * STEP_MS..(from + found.last) * STEP_MS
        val stored = store.load(h.episode.series)
        h.known = IntroStore.Series((listOf(part.sliceArray(found)) + stored.intros).take(MAX_INTROS), stored.heard)
        store.save(h.episode.series, h.known)
        heard.values.forEach { if (it !== h && it.episode.series == h.episode.series) it.known = h.known }
    }

    /** Where to go on after the intro, while it is playing. */
    fun position(url: String, nowMs: Long): Long? {
        val intro = heard[url]?.intro ?: return null
        // With hardly anything left to skip, the button would only flash by.
        return if (nowMs >= intro.first && nowMs < intro.last - 2_000) intro.last else null
    }

    /** Keeps what was heard for the next episodes. */
    fun keep() = worker.execute {
        for (h in heard.values) {
            val known = store.load(h.episode.series)
            val before = known.heard.firstOrNull { it.first == h.episode.id }?.second?.count { it != 0 } ?: 0
            val now = h.sound.count { it != 0 }
            if (now < ENOUGH || now <= before) continue
            val end = h.sound.indexOfLast { it != 0 } + 1
            val others = known.heard.filter { it.first != h.episode.id }
            store.save(h.episode.series, IntroStore.Series(known.intros, (listOf(h.episode.id to h.sound.copyOf(end)) + others).take(MAX_HEARD)))
        }
    }

    companion object {
        private const val STEP_MS = 1000L / SoundPrinter.PER_SECOND
        private const val COMPARE_EVERY = 5 * SoundPrinter.PER_SECOND
        private const val ENOUGH = 40 * SoundPrinter.PER_SECOND
        private const val MAX_INTROS = 3
        private const val MAX_HEARD = 3
    }
}
