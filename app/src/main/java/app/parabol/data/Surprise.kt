package app.parabol.data

import kotlin.random.Random

/** Picks a movie or series at random, for when nobody can choose. */
object Surprise {
    private const val GOOD = 6.0
    /** With fewer well rated titles than this the same ones would keep coming back. */
    private const val ENOUGH = 20
    private val adult = Regex("(^|[^a-z])(xxx|adults?|erotic\\w*|erotiek|porn\\w*|sex|18\\s?\\+|\\+\\s?18)([^a-z]|$)", RegexOption.IGNORE_CASE)

    /** Never brought up by itself: whole families look at this screen. */
    fun isAdult(name: String) = adult.containsMatchIn(name)

    /** [recent] titles are left out as long as there are others; well rated ones come first. */
    fun <T> pick(items: List<T>, id: (T) -> Int, score: (T) -> Double?, recent: Collection<Int>, random: Random = Random): T? {
        val fresh = items.filter { id(it) !in recent }.ifEmpty { items }
        val good = fresh.filter { (score(it) ?: 0.0) in GOOD..10.0 }
        return (if (good.size >= ENOUGH) good else fresh).randomOrNull(random)
    }
}
