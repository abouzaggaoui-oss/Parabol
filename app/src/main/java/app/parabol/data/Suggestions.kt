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

/** Finds movies like the ones watched lately: from the same groups of the provider, the better rated ones first. */
object Suggestions {
    private const val MAX = 15
    /** How many of the movies watched last count. */
    private const val SOURCES = 5
    private const val GOOD = 6.0
    private val adult = Regex("(^|[^a-z])(xxx|adults?|erotic\\w*|erotiek|porn\\w*|sex|18\\s?\\+|\\+\\s?18)([^a-z]|$)", RegexOption.IGNORE_CASE)

    /** Never brought up by itself: whole families look at this screen. */
    fun isAdult(name: String) = adult.containsMatchIn(name)

    /**
     * [watched] has the last one first; the movies take turns, so the row isn't about one of them only.
     * [movies] holds only what may be shown. [seed] keeps the order the same until it changes. [more]
     * fills the row when too little was watched.
     */
    fun movies(watched: List<Watching>, movies: List<Title>, seed: Long, more: List<Title> = emptyList()): List<Title> {
        val keys = watched.mapTo(HashSet()) { it.key }
        val seen = movies.filter { it.key in keys }.associateBy { it.key }
        val seenNames = watched.mapTo(HashSet()) { plain(it.title) }
        val groups = watched.mapNotNull { seen[it.key] }.filter { it.group != null && !isAdult(it.name) }.take(SOURCES).map { it.group }
        val byGroup = movies.filter { it.group in groups }.groupBy { it.group }
        // Twice the same group: twice as many from it.
        val lists = byGroup.mapValues { (group, titles) ->
            titles.shuffled(Random(seed + group.hashCode())).sortedByDescending { (it.score ?: 0.0) in GOOD..10.0 }.iterator()
        }
        val names = HashSet(seenNames)
        fun fits(title: Title) = !isAdult(title.name) && title.key !in keys && names.add(plain(title.name))
        val found = ArrayList<Title>()
        while (found.size < MAX && lists.values.any { it.hasNext() }) {
            for (group in groups) {
                val list = lists.getValue(group)
                while (list.hasNext()) { val title = list.next(); if (fits(title)) { found += title; break } }
            }
        }
        return (found + more.shuffled(Random(seed)).asSequence().filter(::fits).take((MAX - found.size).coerceAtLeast(0))).take(MAX)
    }

    private fun plain(name: String) = TitleText.clean(name).lowercase()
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
