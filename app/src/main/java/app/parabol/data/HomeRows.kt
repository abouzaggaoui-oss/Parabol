package app.parabol.data

import app.parabol.R
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.util.Calendar
import java.util.Locale

/** A row of posters on Home; the kinds are in the order of the screen. */
data class HomeRow(val kind: Kind, val titles: List<Title>) {
    enum class Kind(val label: Int) {
        RECOMMENDED(R.string.row_recommended), NEW_MOVIES(R.string.row_new_movies)
    }
}

/**
 * Fills the rows on Home from the provider's own lists: the dates, years and scores decide. A row with too little in it is left out.
 */
class HomeRows(
    /** Name per group id, only of groups that may be shown. */
    groups: Map<String, String>,
    private val nowMillis: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault()
) {
    private val language = languageOf(locale)
    private val ownGroups = groups.filterValues { language.containsMatchIn(it) }.keys
    private val thisYear = calendar().get(Calendar.YEAR)
    /** In January last year's titles are still new. */
    private val newYears = (if (calendar().get(Calendar.MONTH) < 6) thisYear - 1 else thisYear)..thisYear + 1

    fun rows(movies: List<Title>, watched: List<Watching> = emptyList()): List<HomeRow> {
        val good = own(movies.filter { (it.score ?: 0.0) in 7.0..9.4 })
        return listOf(
            HomeRow(HomeRow.Kind.RECOMMENDED, Suggestions.movies(watched, movies, nowMillis / 1000 / DAY, good)), // others every day
            HomeRow(HomeRow.Kind.NEW_MOVIES, newest(movies)),
        ).filter { it.titles.size >= MIN }
    }

    /** Added last, and preferably also made lately: an old movie that was just added isn't news. */
    private fun newest(titles: List<Title>): List<Title> {
        val recent = own(titles.filter { it.added in 1..nowMillis / 1000 + DAY }.sortedByDescending { it.added }).take(POOL)
        return recent.filter { it.year in newYears }.ifFewer(recent).pick(MAX)
    }

    /** Only titles from groups in the user's own language; everything when that leaves too little. */
    private fun own(titles: List<Title>) = titles.filter { it.group in ownGroups }.ifFewer(titles, OWN)

    private fun List<Title>.ifFewer(other: List<Title>, than: Int = MIN) = if (size >= than) this else other

    /** The same movie often comes in several languages and qualities at once. */
    private fun Iterable<Title>.pick(count: Int) =
        asSequence().filter { !Suggestions.isAdult(it.name) }.distinctBy { plain(it.name) }.take(count).toList()

    private fun calendar() = Calendar.getInstance().apply { timeInMillis = nowMillis }

    companion object {
        private const val MAX = 15
        private const val MIN = 3
        private const val OWN = 10
        private const val POOL = 1500
        private const val DAY = 86_400L
        private val year = Regex("[(\\[]\\s*(19|20)\\d\\d[^)\\]]*[)\\]]")
        private val other = Regex("[^\\p{L}\\p{N}]+")

        /** Without tags, year and punctuation: "NL | Avengers: Endgame (2019) 4K" is "avengers endgame". */
        internal fun plain(name: String): String {
            val bare = TitleText.clean(name).replace(year, " ").lowercase().replace("&", " and ").replace("'", "").replace("’", "")
            return bare.replace(other, " ").trim().ifEmpty { name.trim().lowercase() }
        }

        internal fun languageOf(locale: Locale): Regex {
            val words = when (locale.language) {
                "nl" -> "NL|NLD|BE|VL|DUTCH|NEDERLANDSE?|NEDERLAND|VLAAMSE?"
                "en" -> "EN|ENG|UK|US|USA|ENGLISH"
                else -> locale.language.uppercase()
            }
            return Regex("(^|[^\\p{L}])($words)([^\\p{L}]|$)", RegexOption.IGNORE_CASE)
        }
    }
}

/** Seconds since 1970, sent as text or number. Anything else counts as unknown instead of failing the whole list. */
class EpochAdapter : TypeAdapter<Long>() {
    override fun write(out: JsonWriter, value: Long?) { out.value(value) }
    override fun read(reader: JsonReader): Long = when (reader.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> reader.nextString().toDoubleOrNull()?.toLong() ?: 0
        else -> { reader.skipValue(); 0 }
    }
}
