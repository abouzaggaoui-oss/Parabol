package app.parabol.data

import app.parabol.R
import java.util.Calendar

/** The order of movies and series within a group. */
enum class TitleOrder(val label: Int) {
    NEWEST(R.string.order_newest),
    OLDEST(R.string.order_oldest),
    /** As the provider lists them. */
    PROVIDER(R.string.order_provider);

    val next get() = values()[(ordinal + 1) % values().size]

    /** Titles of the same year stay in the provider's order; those without a known year come last. */
    fun <T> sort(items: List<T>, year: (T) -> Int?): List<T> {
        if (this == PROVIDER) return items
        val (known, unknown) = items.map { it to year(it) }.partition { it.second != null }
        val sorted = if (this == NEWEST) known.sortedByDescending { it.second } else known.sortedBy { it.second }
        return (sorted + unknown).map { it.first }
    }

    companion object {
        fun of(name: String?) = values().firstOrNull { it.name == name } ?: NEWEST
    }
}

/** The year of a movie or series, from the provider's lists. Many of those have it only in the name. */
object TitleYear {
    private const val YEAR = "((?:19|20)\\d\\d)"
    private val any = Regex(YEAR)
    /** "(2019)", "[2019]", "(2019-2023)", "(2019 - )". */
    private val inBrackets = Regex("[(\\[]\\s*$YEAR\\s*(?:[-–]\\s*(?:\\d{4})?\\s*)?[)\\]]")
    /** "Title 2019" or "Title - 2019", but not a movie that is called "1917". */
    private val atEnd = Regex("[^\\s:.,–-][\\s:.,–-]+$YEAR$")

    /** [given] are the provider's own fields, like "2019" or "2019-05-30". */
    fun of(name: String, vararg given: String?): Int? =
        inBrackets.findAll(name).lastOrNull().year()
            ?: given.firstNotNullOfOrNull { text -> text?.let { any.find(it) }.year() }
            // Most names stop here; cleaning is the slow part and a group can hold thousands.
            ?: if (any.containsMatchIn(name)) atEnd.find(TitleText.clean(name)).year() else null

    /** "Blade Runner 2049" is not from 2049. */
    private fun MatchResult?.year(): Int? =
        this?.groupValues?.get(1)?.toInt()?.takeIf { it <= Calendar.getInstance().get(Calendar.YEAR) + 1 }
}
