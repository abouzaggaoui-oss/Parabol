package app.parabol.data

import app.parabol.R
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/** A row of posters on Home. */
data class HomeRow(val kind: Kind, val titles: List<Title>) {
    enum class Kind(val label: Int) {
        CINEMA(R.string.row_cinema), NEW_MOVIES(R.string.row_new_movies), TOP(R.string.row_top), NEW_SERIES(R.string.row_new_series),
        BLOCKBUSTERS(R.string.row_blockbusters), SAVED(R.string.row_saved)
    }
}

/**
 * Fills the rows on Home from the provider's own lists. A group the provider made for it ("NL | Bioscoop")
 * goes first; otherwise the dates, years and scores decide. A row with too little in it is left out.
 */
class HomeRows(
    /** Name per group id, only of groups that may be shown. */
    private val groups: Map<String, String>,
    private val nowMillis: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault()
) {
    private val language = languageOf(locale)
    private val ownGroups = groups.filterValues { language.containsMatchIn(it) }.keys
    private val thisYear = calendar().get(Calendar.YEAR)
    /** In January last year's titles are still new. */
    private val newYears = (if (calendar().get(Calendar.MONTH) < 6) thisYear - 1 else thisYear)..thisYear + 1

    fun rows(movies: List<Title>, series: List<Title>, saved: List<Title>): List<HomeRow> {
        val cinema = own(inGroup(movies, cinemaGroup).sortedByDescending { it.added }).pick(MAX)
        val shown = cinema.mapTo(HashSet()) { plain(it) }
        return listOf(
            HomeRow(HomeRow.Kind.CINEMA, cinema),
            HomeRow(HomeRow.Kind.NEW_MOVIES, newest(movies) { plain(it) !in shown }),
            HomeRow(HomeRow.Kind.TOP, top(movies)),
            HomeRow(HomeRow.Kind.NEW_SERIES, newest(series) { true }),
            HomeRow(HomeRow.Kind.BLOCKBUSTERS, blockbusters(movies)),
        ).filter { it.titles.size >= MIN } +
            // What someone chose always shows, even if it is only one.
            listOf(HomeRow(HomeRow.Kind.SAVED, saved.filter { !Suggestions.isAdult(it.name) }.sortedBy { plain(it) }.take(MAX_SAVED)))
                .filter { it.titles.isNotEmpty() }
    }

    /** Added last, and preferably also made lately: an old movie that was just added isn't news. */
    private fun newest(titles: List<Title>, also: (Title) -> Boolean): List<Title> {
        val recent = own(titles.filter { it.added in 1..nowMillis / 1000 + DAY }.sortedByDescending { it.added }).take(POOL)
        return recent.filter { it.year in newYears }.ifFewer(recent).asSequence().filter(also).asIterable().pick(MAX)
    }

    /** Changes on Mondays only, unless the provider keeps a top list itself. */
    private fun top(movies: List<Title>): List<Title> {
        val listed = own(inGroup(movies, topGroup)).pick(TOP)
        if (listed.size == TOP) return listed
        val monday = calendar().run {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            listOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND).forEach { set(it, 0) }
            timeInMillis / 1000
        }
        // A perfect score usually comes from a handful of votes.
        val scored = movies.filter { it.added in 1..monday && (it.score ?: 0.0) in 1.0..9.4 }.sortedByDescending { it.added }
        val pool = own(scored).take(POOL)
        val lately = pool.filter { it.year in newYears }.ifFewer(pool.filter { it.added > monday - 90 * DAY }, TOP).ifFewer(pool, TOP)
        return lately.sortedByDescending { it.score }.pick(TOP)
    }

    private fun blockbusters(movies: List<Title>): List<Title> {
        val listed = inGroup(movies, blockbusterGroup)
        val found = own(listed).ifFewer(own(movies.filter { Blockbusters.has(it) }))
        return found.pick(Int.MAX_VALUE).shuffled(Random(nowMillis / 1000 / DAY)).take(MAX) // others in front every day
    }

    private fun inGroup(titles: List<Title>, kind: Regex): List<Title> {
        val ids = groups.filterValues { kind.containsMatchIn(it) }.keys
        return if (ids.isEmpty()) emptyList() else titles.filter { it.group in ids }
    }

    /** Only titles from groups in the user's own language; everything when that leaves too little. */
    private fun own(titles: List<Title>) = titles.filter { it.group in ownGroups }.ifFewer(titles, OWN)

    private fun List<Title>.ifFewer(other: List<Title>, than: Int = MIN) = if (size >= than) this else other

    /** The same movie often comes in several languages and qualities at once. */
    private fun Iterable<Title>.pick(count: Int) =
        asSequence().filter { !Suggestions.isAdult(it.name) }.distinctBy { plain(it) }.take(count).toList()

    private fun calendar() = Calendar.getInstance().apply { timeInMillis = nowMillis }

    companion object {
        private const val MAX = 15
        private const val MAX_SAVED = 40
        private const val TOP = 10
        private const val MIN = 3
        private const val OWN = 10
        private const val POOL = 1500
        private const val DAY = 86_400L
        private val cinemaGroup = Regex("bioscoop|cinema|in theat(er|re)s|kino", RegexOption.IGNORE_CASE)
        private val topGroup = Regex("\\btop\\s?(10|20|40|50)\\b|trending|populair|popular", RegexOption.IGNORE_CASE)
        private val blockbusterGroup = Regex("block\\s?buster|box\\s?office|kaskraker", RegexOption.IGNORE_CASE)

        private fun plain(title: Title) = Blockbusters.plain(title.name)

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

/** Some of the movies with the highest worldwide box office, for providers without a group for them. */
internal object Blockbusters {
    // Before the names, which are cleaned with them.
    private val year = Regex("[(\\[]\\s*(19|20)\\d\\d[^)\\]]*[)\\]]")
    private val other = Regex("[^\\p{L}\\p{N}]+")

    private val names = """
        Avatar|Avatar The Way of Water|Avatar Fire and Ash|Avengers Endgame|Avengers Infinity War|The Avengers|Avengers Age of Ultron
        Titanic|Star Wars The Force Awakens|Star Wars The Last Jedi|Star Wars The Rise of Skywalker|Rogue One|Rogue One A Star Wars Story
        Spider-Man No Way Home|Spider-Man Far from Home|Spider-Man Homecoming|Spider-Man|Spider-Man 2|Spider-Man 3
        Inside Out|Inside Out 2|Binnenstebuiten|Binnenstebuiten 2|Jurassic World|Jurassic World Fallen Kingdom|Jurassic World Dominion|Jurassic World Rebirth|Jurassic Park
        The Lion King|De Leeuwenkoning|Furious 7|Fast & Furious 7|The Fate of the Furious|Fast & Furious 8|Fast Five|Fast & Furious 6
        Top Gun Maverick|Barbie|Oppenheimer|Frozen|Frozen II|Frozen 2|Moana 2|Vaiana 2|Zootopia|Zootropolis|Zootopia 2|Zootropolis 2
        The Super Mario Bros Movie|A Minecraft Movie|Lilo & Stitch|Deadpool & Wolverine|Deadpool|Deadpool 2|Black Panther|Black Panther Wakanda Forever
        Captain America Civil War|Captain Marvel|Iron Man 3|Doctor Strange in the Multiverse of Madness|Guardians of the Galaxy|Thor Ragnarok
        Beauty and the Beast|Belle en het Beest|Aladdin|Alice in Wonderland|The Jungle Book|Finding Dory|Finding Nemo|Toy Story 3|Toy Story 4|Incredibles 2|Coco|Up
        Harry Potter and the Deathly Hallows Part 2|Harry Potter and the Deathly Hallows Part 1|Harry Potter and the Philosopher's Stone|Harry Potter and the Sorcerer's Stone
        Harry Potter and the Chamber of Secrets|Harry Potter and the Prisoner of Azkaban|Harry Potter and the Goblet of Fire|Harry Potter and the Order of the Phoenix|Harry Potter and the Half-Blood Prince
        The Lord of the Rings The Return of the King|The Lord of the Rings The Two Towers|The Lord of the Rings The Fellowship of the Ring
        The Hobbit An Unexpected Journey|The Hobbit The Desolation of Smaug|The Hobbit The Battle of the Five Armies
        The Dark Knight|The Dark Knight Rises|Joker|The Batman|Aquaman|Wonder Woman|Inception|Interstellar|Dune|Dune Part Two|Wicked|Gladiator|Gladiator II
        Pirates of the Caribbean Dead Man's Chest|Pirates of the Caribbean On Stranger Tides|Pirates of the Caribbean At World's End|Pirates of the Caribbean The Curse of the Black Pearl
        Transformers|Transformers Dark of the Moon|Transformers Age of Extinction|Skyfall|Spectre|No Time to Die|Casino Royale
        Mission Impossible Fallout|Mission Impossible Rogue Nation|Mission Impossible Ghost Protocol|Mission Impossible Dead Reckoning
        Despicable Me|Despicable Me 2|Despicable Me 3|Despicable Me 4|Verschrikkelijke Ikke|Verschrikkelijke Ikke 2|Verschrikkelijke Ikke 3|Verschrikkelijke Ikke 4|Minions|Minions The Rise of Gru
        Shrek 2|Kung Fu Panda 4|Bohemian Rhapsody|Jumanji Welcome to the Jungle|Jumanji The Next Level|The Hunger Games Catching Fire|The Da Vinci Code|2012|Independence Day|Forrest Gump|The Matrix|The Matrix Reloaded
    """.trimIndent().split('|', '\n').mapTo(HashSet()) { plain(it) }

    fun has(title: Title) = plain(title.name) in names

    /** Without tags, year and punctuation: "NL | Avengers: Endgame (2019) 4K" is "avengers endgame". */
    fun plain(name: String): String {
        val bare = TitleText.clean(name).replace(year, " ").lowercase().replace("&", " and ").replace("'", "").replace("’", "")
        return bare.replace(other, " ").trim().ifEmpty { name.trim().lowercase() }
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
