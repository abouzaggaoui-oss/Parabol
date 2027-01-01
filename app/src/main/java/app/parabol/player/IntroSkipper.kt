package app.parabol.player

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue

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
 * Finds the intro of a series by itself: it is the sound that two episodes have in common. So from
 * the third episode on, [position] tells where it ends. Used from the main thread; [background] runs the heavy work.
 */
class IntroSkipper(
    private val store: IntroStore,
    private val background: (() -> Unit) -> Unit = { SoundTap.worker.execute(it) },
    private val foreground: (() -> Unit) -> Unit
) {
    private class Episode(val series: String, val id: String) {
        val sound = IntArray(LISTEN_SECONDS * SoundPrinter.PER_SECOND)
        var last = -1
        var known: IntroStore.Series? = null
        var intro: LongRange? = null
        var comparedAt = 0
        var busy = false
    }

    private val heard = ConcurrentLinkedQueue<Long>()
    private var episode: Episode? = null

    /** From the worker: the sound at a tenth of a second. */
    fun onPrint(index: Int, print: Int) { heard.add(index.toLong() shl 32 or (print.toLong() and 0xffffffffL)) }

    /** Another film or episode starts; [series] is null when it isn't an episode. */
    fun start(series: String?, id: String?) {
        stop()
        heard.clear()
        val next = if (series == null || id == null) null else Episode(series, id)
        episode = next ?: return
        background {
            val known = store.load(next.series)
            foreground { next.known = known }
        }
    }

    fun listensAt(positionMs: Long) = episode != null && positionMs < LISTEN_SECONDS * 1000L

    /** Call a few times per second. Returns where to go on after the intro, while it is playing. */
    fun position(nowMs: Long): Long? {
        val e = episode ?: return null
        while (true) {
            val x = heard.poll() ?: break
            val index = (x ushr 32).toInt()
            // Just after a jump or at the next episode, old sound can still come in.
            if (index !in e.sound.indices || index * STEP_MS !in nowMs - 5_000..nowMs + 15_000) continue
            e.sound[index] = x.toInt()
            e.last = index
        }
        val known = e.known ?: return null
        if (e.intro == null && e.last >= 0) {
            for (intro in known.intros) {
                val place = IntroMatch.locate(intro, e.sound, e.last) ?: continue
                e.intro = (e.last - place) * STEP_MS..(e.last + intro.size - 1 - place) * STEP_MS
                break
            }
        }
        if (e.intro == null && e.last - e.comparedAt >= COMPARE_EVERY && !e.busy) {
            e.comparedAt = e.last
            learn(e, false)
        }
        // With hardly anything left to skip, the button would only flash by.
        return e.intro?.let { if (nowMs >= it.first && nowMs < it.last - 2_000) it.last else null }
    }

    /** Keeps what was heard for the next episodes. */
    fun keep() { episode?.let { learn(it, true) } }

    fun stop() {
        keep()
        episode = null
    }

    private fun learn(e: Episode, ended: Boolean) {
        val sound = e.sound.copyOf()
        val found = e.intro != null
        e.busy = true
        background {
            // Read again: the previous episode may have been saved after this one started.
            var known = store.load(e.series)
            val end = sound.indexOfLast { it != 0 }
            val fresh = if (found) null else known.heard.filter { it.first != e.id }.firstNotNullOfOrNull { (_, other) ->
                IntroMatch.common(other, sound.copyOf(end + 1))
            }
            if (fresh != null) known = IntroStore.Series((listOf(sound.sliceArray(fresh)) + known.intros).take(MAX_INTROS), known.heard)
            val before = known.heard.firstOrNull { it.first == e.id }?.second
            val enough = sound.count { it != 0 }
            val keep = ended && enough >= ENOUGH && enough > (before?.count { it != 0 } ?: 0)
            if (keep) known = IntroStore.Series(known.intros, (listOf(e.id to sound.copyOf(end + 1)) + known.heard.filter { it.first != e.id }).take(MAX_HEARD))
            if (keep || fresh != null) store.save(e.series, known)
            foreground {
                e.busy = false
                e.known = known
                if (fresh != null) e.intro = fresh.first * STEP_MS..fresh.last * STEP_MS
            }
        }
    }

    companion object {
        private const val STEP_MS = 1000L / SoundPrinter.PER_SECOND
        /** Intros come in the first ten minutes or so, sometimes after a long opening scene. */
        private const val LISTEN_SECONDS = 12 * 60
        private const val COMPARE_EVERY = 60 * SoundPrinter.PER_SECOND
        private const val ENOUGH = 60 * SoundPrinter.PER_SECOND
        private const val MAX_INTROS = 3
        private const val MAX_HEARD = 2
    }
}
