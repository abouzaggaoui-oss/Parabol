package app.parabol.data

import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import kotlin.random.Random

/** A movie or series from the provider's lists, with what is needed to compare it with others. */
data class Title(
    val key: String, val name: String, val image: String?, val group: String?, val score: Double?, val genre: String? = null,
    /** Seconds since 1970; 0 when unknown. */
    val added: Long = 0,
    /** What the provider says about the year, if anything. */
    val date: String? = null
) {
    val year: Int? get() = TitleYear.of(name, date)
}

/** The row "Because you watched [title]" on Home. */
data class Because(val title: String, val titles: List<Title>)

/**
 * Finds something like what was watched last: titles from the same group of the provider, and for
 * series with the same genres first (movie lists carry no genre).
 */
object Suggestions {
    private const val MAX = 15
    /** With fewer than this a row is not worth showing. */
    private const val MIN = 3
    private const val GOOD = 6.0
    private val adult = Regex("(^|[^a-z])(xxx|adults?|erotic\\w*|erotiek|porn\\w*|sex|18\\s?\\+|\\+\\s?18)([^a-z]|$)", RegexOption.IGNORE_CASE)

    /** Never brought up by itself: whole families look at this screen. */
    fun isAdult(name: String) = adult.containsMatchIn(name)

    /**
     * [watched] has the last one first; when that gives nothing, the one before it is tried.
     * [titles] holds only what may be shown. [seed] keeps the order the same until it changes.
     */
    fun because(watched: List<Watching>, titles: List<Title>, seed: Long): Because? {
        val keys = watched.mapTo(HashSet()) { it.key }
        val seen = titles.filter { it.key in keys }.associateBy { it.key }
        val seenNames = watched.mapTo(HashSet()) { plain(it.title) }
        for (item in watched) {
            val source = seen[item.key]?.takeIf { it.group != null && !isAdult(it.name) } ?: continue
            val kind = item.key.substringBefore(':')
            val genres = genres(source.genre)
            val found = titles.filter { it.group == source.group && it.key.startsWith("$kind:") && it.key !in keys }
                .shuffled(Random(seed + item.key.hashCode()))
                .sortedWith(
                    compareByDescending<Title> { t -> genres(t.genre).count { it in genres } }
                        .thenByDescending { (it.score ?: 0.0) in GOOD..10.0 }
                )
                .asSequence()
                .filter { !isAdult(it.name) && plain(it.name) !in seenNames }
                // The same movie often comes in several languages and qualities at once.
                .distinctBy { plain(it.name) }
                .take(MAX).toList()
            if (found.size >= MIN) return Because(TitleText.clean(source.name), found)
        }
        return null
    }

    private fun plain(name: String) = TitleText.clean(name).lowercase()

    private fun genres(text: String?): Set<String> =
        text.orEmpty().lowercase().split(',', '/', '|', '&').map { it.trim() }.filterTo(HashSet()) { it.isNotEmpty() }
}

/** Text that some providers send as a list. Anything else counts as unknown instead of failing the whole list. */
class TextOrListAdapter : TypeAdapter<String?>() {
    override fun write(out: JsonWriter, value: String?) { out.value(value) }
    override fun read(reader: JsonReader): String? = when (reader.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> reader.nextString()
        JsonToken.BEGIN_ARRAY -> {
            val parts = mutableListOf<String>()
            reader.beginArray()
            while (reader.hasNext()) read(reader)?.let { parts += it }
            reader.endArray()
            parts.joinToString(", ").ifEmpty { null }
        }
        else -> { reader.skipValue(); null }
    }
}
