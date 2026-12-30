package app.parabol.data

import java.text.Normalizer
import java.util.Locale

/** Reads what providers put around the name of a channel: "NL | NPO 1 FHD (Backup)" is just "NPO 1". */
object ChannelName {
    private const val PICTURE = "8K|4K|UHD|FHD|QHD|HEVC|H\\.?26[45]|(?:FULL|ULTRA)[\\s-]?HD|(?:3840|2160|1440|1080|720)[pi]"
    private const val TAGS = "$PICTURE|8K|4K|UHD|FHD|QHD|HD|SD|LQ|HQ|HEVC|H\\.?26[45]|RAW|HDR(?:10\\+?)?|(?:2160|1440|1080|720|576|480)[pi]?|(?:25|30|50|60)\\s?FPS|VIP|BACKUP|BKP|LOW"
    private val codes: Set<String> =
        Locale.getISOCountries().toSet() + Locale.getISOLanguages().map { it.uppercase() } + "UK" - setOf("TV", "SD")
    /** Longer ways to write the same. */
    private val longCodes = mapOf("NLD" to "NL", "DUT" to "NL", "BEL" to "BE", "ENG" to "UK", "GB" to "UK", "EN" to "UK", "USA" to "US", "GER" to "DE", "FRA" to "FR", "MAR" to "MA", "ARA" to "AR", "ARB" to "AR", "KSA" to "SA")

    /** Small raised letters, like "ᴴᴰ", sometimes stuck to the name. */
    private val raised = Regex("[\\u1D2C-\\u1D6A\\u2070-\\u209F\\u00B2\\u00B3\\u00B9]+")
    private val prefix = Regex("^[^\\p{L}\\p{N}]*([A-Z]{2,3})\\s*[|:┃│\\])•–—-]+\\s*(?=\\S)")
    /** "NL NPO 1", without anything in between: only for codes that no channel starts with. */
    private val barePrefix = Regex("^(NL|AR|MA)\\s+(?=\\S)")
    /** "4K-NPO 1", "[FHD] NPO 1", "VIP | NPO 1". */
    private val leading = Regex("^[^\\p{L}\\p{N}]*(?:(?:$PICTURE|HD|SD|HDR(?:10)?|(?:25|30|50|60)\\s?FPS)(?![\\p{L}\\p{N}])|(?:$TAGS)\\s*[|:┃│\\])•–—-])[^\\p{L}\\p{N}]*(?=[\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    /** "NL4K NPO 1". */
    private val gluedCode = Regex("^([^\\p{L}\\p{N}]*(?:NL|BE|UK|DE|MA|AR))(?=(?:$PICTURE|HD)(?![\\p{L}\\p{N}]))")
    /** "Ziggo Sport 4K 1". */
    private val inside = Regex("(?<=[\\p{L}\\p{N}])[^\\p{L}\\p{N}]+(?:$PICTURE|HD)(?=[^\\p{L}\\p{N}]+[\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    private val dutchAtEnd = Regex("[^\\p{L}\\p{N}]NL(?:[^\\p{L}\\p{N}]+(?:$TAGS))*[^\\p{L}\\p{N}]*$")
    private val onlyTags = Regex("^\\W*(?:(?:$TAGS|[A-Z]{2})(?![\\p{L}\\p{N}])\\W*)+$", RegexOption.IGNORE_CASE)
    private val trailing = Regex("(?:\\s*[(\\[](?:(?:$TAGS|[A-Z]{2,3})[\\s,/+-]*)+[)\\]]|(?<=[\\p{L}\\p{N}+!)])[^\\p{L}\\p{N}+!()\\[\\]]+(?:$TAGS|NL))$", RegexOption.IGNORE_CASE)
    private val symbols = Regex("[\\p{So}\\p{Cs}\\u200B-\\u200F\\uFE0F]+")
    private val edges = Regex("^[^\\p{L}\\p{N}(]+|[^\\p{L}\\p{N}+!)?&.]+$")
    private val spaces = Regex("\\s+")
    private val divider = Regex("^[^\\p{L}\\p{N}\\s]{2,}.*[^\\p{L}\\p{N}\\s]{2,}$")

    private fun plain(name: String): String =
        if (name.all { it.code < 128 }) name.trim()
        else Normalizer.normalize(name.replace(raised, " $0"), Normalizer.Form.NFKC).trim()

    private fun withoutTags(text: String): String {
        var t = text
        while (true) t = t.replace(leading, "").also { if (it == t) return t }
    }

    fun clean(name: String): String {
        val bare = withoutTags(plain(name).replace(symbols, " ").trim().replace(gluedCode, "$1 | "))
        val withoutCode = withoutTags(
            prefix.find(bare)?.takeIf { country(it.groupValues[1]) != null }?.let { bare.substring(it.range.last + 1) }
                ?: bare.replace(barePrefix, "")
        )
        val parts = withoutCode.split('|', '┃', '│').map { it.trim() }.filter { it.isNotEmpty() }
        var text = parts.filterIndexed { i, part -> i == 0 || !onlyTags.matches(part) }.joinToString(" ")
        while (true) {
            val next = text.trim().replace(trailing, "").replace(edges, "").replace(inside, "").trim()
            if (next == text || next.isEmpty()) break
            text = next
        }
        return text.replace(spaces, " ").ifBlank { name.trim() }
    }

    /** "NL" for "NL | NPO 1" and "NLD: NPO 1"; null when there is no country or language in front. */
    fun code(name: String): String? {
        val plain = withoutTags(plain(name).replace(symbols, " ").trim().replace(gluedCode, "$1 | "))
        return (prefix.find(plain) ?: barePrefix.find(plain))?.groupValues?.get(1)?.let(::country)
            ?: "NL".takeIf { dutchAtEnd.containsMatchIn(plain) }
    }

    private fun country(code: String): String? = longCodes[code] ?: code.takeIf { it in codes }

    /** A line between channels, like "##### SPORT #####". */
    fun isDivider(name: String) = divider.matches(name.trim()) || name.none { it.isLetterOrDigit() }

    /** The same for "NPO1" and "NPO 1". */
    fun key(clean: String) = clean.lowercase().filter { it.isLetterOrDigit() || it == '+' }

    /** What the name promises. Full HD first: 4K often stutters, and SD is a last resort. */
    fun quality(name: String): Int {
        val text = plain(name).uppercase()
        val words = text.split(notWord)
        fun has(vararg tags: String) = tags.any { it in words }
        val base = when {
            has("LQ", "LOW", "SD", "480P", "576P") -> 5
            has("FHD", "1080P", "1080I", "1080") || fullHd.containsMatchIn(text) -> 80
            has("4K", "UHD", "8K", "2160P", "3840P") -> 70
            has("HD", "HQ", "720P", "720") -> HD
            else -> 50
        }
        return base - (if (has("BACKUP", "BKP")) 3 else 0) - (if (has("RAW", "HEVC", "H265")) 1 else 0)
    }
    private const val HD = 38
    private val fullHd = Regex("FULL[\\s-]?HD")

    /** On the same scale: what really came in. That counts for more than any name, but HD in a name is no more than 720 lines. */
    fun measured(height: Int): Int = when {
        height > 1500 -> 90
        height >= 1000 -> 100
        height >= 700 -> 40
        else -> 10
    }

    /** A group like "4K | UHD", which says nothing about a country. */
    fun isQualityGroup(name: String) = pictureWord.containsMatchIn(name)
    private val pictureWord = Regex("(?<![\\p{L}\\p{N}])(?:$PICTURE|HD)(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    private val notWord = Regex("[^\\p{L}\\p{N}]+")
}
