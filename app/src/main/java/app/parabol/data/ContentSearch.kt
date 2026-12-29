package app.parabol.data

import java.text.Normalizer

/**
 * Search in names of channels, movies and series, for typed and for spoken text. Speech
 * recognition writes "lumen een" or "kade vier" where the list says "NL | Lumen 1 HD" or "KADE4",
 * so both sides are brought to the same form first.
 */
object ContentSearch {

    class Entry<T>(val item: T, title: String) {
        internal val text = normalize(title)
        internal val words = text.split(' ')
        internal val joined = text.replace(" ", "")
    }

    fun <T> index(items: List<T>, title: (T) -> String): List<Entry<T>> = items.map { Entry(it, title(it)) }

    /** Best matches first: every word of [query] has to be in the name. */
    fun <T> find(entries: List<Entry<T>>, query: String): List<T> {
        val text = normalize(query)
        if (text.isEmpty()) return emptyList()
        val words = text.split(' ')
        val joined = text.replace(" ", "")
        return entries
            .mapNotNull { e -> score(e, text, words, joined)?.let { it to e } }
            .sortedWith(compareBy({ it.first }, { it.second.text.length }))
            .map { it.second.item }
    }

    private fun score(e: Entry<*>, text: String, words: List<String>, joined: String): Int? = when {
        e.text == text -> 0
        " ${e.text} ".contains(" $text ") -> 1
        // A number has to be the whole word: "lumen 1" is not "lumen 10".
        words.all { w -> if (w[0].isDigit()) w in e.words else e.words.any { it.startsWith(w) } } -> 2
        joined.length >= 4 && !joined.last().isDigit() && e.joined.contains(joined) -> 3
        else -> null
    }

    /**
     * What to try for a spoken text: the alternatives of the speech recognition as they are, then
     * without words around the title ("zoek naar ...", "ik wil ... kijken").
     */
    fun spokenCandidates(alternatives: List<String>): List<String> {
        val said = alternatives.map { it.trim() }.filter { it.isNotEmpty() }
        val stripped = said.map { s -> if (LEAD.containsMatchIn(s)) s.replace(LEAD, "").replace(TRAIL, "").trim() else s }
        return (said + stripped).filter { it.isNotEmpty() }.distinct()
    }

    private val LEAD = Regex(
        "^(zoek( naar| op)?|ik wil( graag)?( naar)?|kijk( naar)?|zet|speel|start|open|search( for)?|find|play|watch|i want to watch)\\s+",
        RegexOption.IGNORE_CASE
    )
    private val TRAIL = Regex("\\s+(kijken|zien|aan|op|af)$", RegexOption.IGNORE_CASE)

    private val NUMBERS = mapOf(
        "een" to "1", "twee" to "2", "drie" to "3", "vier" to "4", "vijf" to "5",
        "zes" to "6", "zeven" to "7", "acht" to "8", "negen" to "9", "tien" to "10",
        "one" to "1", "two" to "2", "three" to "3", "four" to "4", "five" to "5",
        "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9", "ten" to "10"
    )
    private val AND = setOf("en", "and")
    private val MARKS = Regex("\\p{Mn}+")

    /** Lower case, no accents or punctuation, digits apart from letters, number words as digits. */
    internal fun normalize(s: String): String {
        val plain = if (s.all { it.code < 128 }) s else Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "")
        val out = StringBuilder(plain.length + 8)
        var previous = ' '
        for (c in plain) {
            when {
                c == '+' -> out.append(" plus ")
                !c.isLetterOrDigit() -> out.append(' ')
                else -> {
                    if (previous.isLetterOrDigit() && previous.isDigit() != c.isDigit()) out.append(' ')
                    out.append(c.lowercaseChar())
                }
            }
            previous = c
        }
        val words = out.split(' ').filter { it.isNotEmpty() }
        return (words.filter { it !in AND }.ifEmpty { words }).joinToString(" ") { NUMBERS[it] ?: it }
    }
}
