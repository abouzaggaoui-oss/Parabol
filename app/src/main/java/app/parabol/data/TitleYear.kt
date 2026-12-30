package app.parabol.data

import java.util.Calendar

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
