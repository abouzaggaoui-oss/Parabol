package app.parabol.data

/** Providers put language and quality in the name: "NL | 4K HDR10+ Stad van Glas". This is the name without them. */
object TitleText {
    private const val QUALITY = "8K|4K|UHD|FHD|QHD|HD|SD|2160p|1080p|720p|HEVC|[HX]\\.?26[45]|HDR10\\+?|HDR|DV|DOLBY VISION|DOLBY ATMOS|ATMOS|3D|60FPS|MULTI(?:[- ]?SUBS?)?|VIP"
    private const val LANGUAGE = "NL|BE|VL|EN|ENG|UK|US|USA|DE|FR|ES|IT|PT|BR|TR|AR|PL|RO|GR|SE|NO|DK|FI|SC|EX|EXYU|AL|RU|IN|IR|MA|CA|AU|LAT|LA"
    private val end = "(?=[\\s|\\]):,-]|$)"
    private val onlyTags = Regex("^[\\s\\[(]*(?:(?:$QUALITY|$LANGUAGE)$end[\\s\\])/+,-]*)+$", RegexOption.IGNORE_CASE)
    private val leading = Regex("^(?:[\\[(](?:$QUALITY|$LANGUAGE)[\\])]\\s*|(?:$QUALITY)$end[\\s:-]*|(?:$LANGUAGE)\\s*[:-]\\s+)", RegexOption.IGNORE_CASE)
    private val trailing = Regex("\\s*(?:[\\[(](?:(?:$QUALITY|$LANGUAGE)[\\s,/+-]*)+[\\])]|[\\s-]+(?:$QUALITY))$", RegexOption.IGNORE_CASE)

    fun clean(name: String): String {
        val parts = name.split('|', '┃', '│').map { it.trim() }.filter { it.isNotEmpty() }
        val title = parts.filterNot { onlyTags.matches(it) }.ifEmpty { parts.takeLast(1) }
        return title.joinToString(" ") { strip(it) }.ifBlank { name.trim() }
    }

    private fun strip(part: String): String {
        var text = part
        while (true) {
            val next = text.replace(leading, "").replace(trailing, "").trim()
            if (next == text || next.isEmpty()) return text
            text = next
        }
    }
}
