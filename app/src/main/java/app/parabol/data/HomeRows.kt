package app.parabol.data

import app.parabol.R
import com.google.gson.TypeAdapter
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/** A row of posters on Home; the kinds are in the order of the screen. */
data class HomeRow(val kind: Kind, val titles: List<Title>) {
    enum class Kind(val label: Int) {
        RECOMMENDED(R.string.row_recommended), TOP(R.string.row_top), NEW_MOVIES(R.string.row_new_movies), NEW_SERIES(R.string.row_new_series),
        CINEMA(R.string.row_cinema), SAVED(R.string.row_saved), BLOCKBUSTERS(R.string.row_blockbusters)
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

    fun rows(movies: List<Title>, series: List<Title>, saved: List<Title>, watched: List<Watching> = emptyList()): List<HomeRow> {
        val cinema = own(inGroup(movies, cinemaGroup).sortedByDescending { it.added }).pick(MAX)
        val shown = cinema.mapTo(HashSet()) { plain(it) }
        val good = own(movies.filter { (it.score ?: 0.0) in 7.0..9.4 })
        return listOf(
            HomeRow(HomeRow.Kind.RECOMMENDED, Suggestions.movies(watched, movies, nowMillis / 1000 / DAY, good)), // others every day
            HomeRow(HomeRow.Kind.TOP, top(movies)),
            HomeRow(HomeRow.Kind.NEW_MOVIES, newest(movies) { plain(it) !in shown }),
            HomeRow(HomeRow.Kind.NEW_SERIES, newest(series) { true }),
            HomeRow(HomeRow.Kind.CINEMA, cinema),
            HomeRow(HomeRow.Kind.SAVED, saved.filter { !Suggestions.isAdult(it.name) }.sortedBy { plain(it) }.take(MAX_SAVED)),
            HomeRow(HomeRow.Kind.BLOCKBUSTERS, blockbusters(movies)),
            // What someone chose always shows, even if it is only one.
        ).filter { it.titles.size >= if (it.kind == HomeRow.Kind.SAVED) 1 else MIN }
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
        // In years, not days: that is all the lists have.
        val years = thisYear - 10..thisYear + 1
        val listed = inGroup(movies, blockbusterGroup).filter { (it.year ?: Blockbusters.yearOf(it)) in years }
        val found = own(listed).ifFewer(own(movies.filter { Blockbusters.has(it) && (it.year ?: Blockbusters.yearOf(it)) in years }))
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

/** Movies of the last years with the highest worldwide box office and the year they came out, for providers without a group for them. */
internal object Blockbusters {
    // Before the names, which are cleaned with them.
    private val year = Regex("[(\\[]\\s*(19|20)\\d\\d[^)\\]]*[)\\]]")
    private val other = Regex("[^\\p{L}\\p{N}]+")

    /** 0: there is also an older movie with this name, so only the provider's own year tells which one it is. */
    private val names: Map<String, Int> = """
        0: The Lion King|De Leeuwenkoning|Aladdin|Beauty and the Beast|Belle en het Beest|The Jungle Book|Dune|It|A Star Is Born|The Little Mermaid|De Kleine Zeemeermin|Lilo & Stitch|How to Train Your Dragon|Hoe Tem Je Een Draak|Superman|Wicked
        2016: Captain America Civil War|Rogue One|Rogue One A Star Wars Story|Finding Dory|Zootopia|Zootropolis|The Secret Life of Pets|Huisdiergeheimen|Batman v Superman Dawn of Justice|Deadpool|Fantastic Beasts and Where to Find Them|Suicide Squad|Sing|Moana|Vaiana|Doctor Strange
        2017: Star Wars The Last Jedi|The Fate of the Furious|Fast & Furious 8|Despicable Me 3|Verschrikkelijke Ikke 3|Jumanji Welcome to the Jungle|Spider-Man Homecoming|Guardians of the Galaxy Vol 2|Thor Ragnarok|Wonder Woman|Coco|Justice League|Logan|Dunkirk|Pirates of the Caribbean Dead Men Tell No Tales|Pirates of the Caribbean Salazar's Revenge
        2018: Avengers Infinity War|Black Panther|Jurassic World Fallen Kingdom|Incredibles 2|Aquaman|Bohemian Rhapsody|Venom|Mission Impossible Fallout|Deadpool 2|Fantastic Beasts The Crimes of Grindelwald|Ant-Man and the Wasp|The Meg|Ralph Breaks the Internet
        2019: Avengers Endgame|Frozen II|Frozen 2|Spider-Man Far from Home|Captain Marvel|Joker|Star Wars The Rise of Skywalker|Toy Story 4|Jumanji The Next Level|Fast & Furious Hobbs & Shaw|Fast & Furious Presents Hobbs & Shaw|1917
        2020: Tenet|Bad Boys for Life|Sonic the Hedgehog
        2021: Spider-Man No Way Home|No Time to Die|F9|Fast & Furious 9|Venom Let There Be Carnage|Godzilla vs Kong|Shang-Chi and the Legend of the Ten Rings|Eternals|Black Widow
        2022: Avatar The Way of Water|Top Gun Maverick|Jurassic World Dominion|Doctor Strange in the Multiverse of Madness|Minions The Rise of Gru|Black Panther Wakanda Forever|The Batman|Thor Love and Thunder|Puss in Boots The Last Wish|Sonic the Hedgehog 2|Uncharted
        2023: Barbie|The Super Mario Bros Movie|Oppenheimer|Guardians of the Galaxy Vol 3|Fast X|Spider-Man Across the Spider-Verse|Wonka|Mission Impossible Dead Reckoning|Mission Impossible Dead Reckoning Part One|Elemental
        2024: Inside Out 2|Binnenstebuiten 2|Deadpool & Wolverine|Moana 2|Vaiana 2|Despicable Me 4|Verschrikkelijke Ikke 4|Mufasa The Lion King|Dune Part Two|Godzilla x Kong The New Empire|Kung Fu Panda 4|Venom The Last Dance|Beetlejuice Beetlejuice|Bad Boys Ride or Die|Twisters|Gladiator II|Sonic the Hedgehog 3|Kingdom of the Planet of the Apes
        2025: Zootopia 2|Zootropolis 2|A Minecraft Movie|Jurassic World Rebirth|F1|F1 The Movie|Mission Impossible The Final Reckoning|Avatar Fire and Ash|The Fantastic Four First Steps|Wicked For Good|Captain America Brave New World|Thunderbolts
    """.trimIndent().lines().flatMap { line ->
        line.substringAfter(": ").split('|').map { plain(it) to line.substringBefore(':').trim().toInt() }
    }.toMap()

    fun has(title: Title) = plain(title.name) in names

    /** Null when unknown. */
    fun yearOf(title: Title): Int? = names[plain(title.name)]?.takeIf { it > 0 }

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
