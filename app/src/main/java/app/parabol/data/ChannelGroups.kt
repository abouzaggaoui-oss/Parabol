package app.parabol.data

/** What Live TV shows: the groups and, with [LiveStream.categoryId] as the group, their channels. */
data class LiveLineup(
    val groups: List<Category> = emptyList(),
    val channels: List<LiveStream> = emptyList(),
    /** Per channel the same channel in other qualities, best first, for when it doesn't play. */
    val alternatives: Map<Int, List<Int>> = emptyMap(),
    /** The version to get the guide from, for channels whose best picture comes without one. */
    val guides: Map<Int, Int> = emptyMap()
)

/**
 * A few calm groups instead of the provider's dozens: Dutch, sports (Dutch ones first), pay-per-view and
 * Arabic (only Morocco and Mecca). A channel that is there in several qualities is listed once.
 */
object ChannelGroups {
    enum class Own(val id: String) { DUTCH("own:nl"), SPORT("own:sport"), PPV("own:ppv"), ARABIC("own:ar") }

    private val dutch = Regex("(?<!\\p{L})(NL|NLD|NEDERLANDS?E?|DUTCH|HOLLAND|NETHERLANDS)(?!\\p{L})", RegexOption.IGNORE_CASE)
    private val ppv = Regex("(?<!\\p{L})PPV|pay[\\s-]?per[\\s-]?view", RegexOption.IGNORE_CASE)
    private val sport = Regex(
        "(?<!tran|pas)sport|voetbal|football|soccer|f[uú]tbol|(?<!\\p{L})(espn|dazn|bein|viaplay|f1|formula ?1|motogp|nba|nfl|nhl|ufc|wwe|tennis|golf|darts|racing)(?!\\p{L})",
        RegexOption.IGNORE_CASE
    )
    private val moroccoGroup = Regex("maro[ck]|morocco|marruecos", RegexOption.IGNORE_CASE)
    private val moroccoName = Regex(
        "^2M( (monde|maroc|tv))?$|al[ -]?aoula|ar+[iy]+a?dia|as+adis+a|tamazight|medi ?1|laayoune|athaqafia|t[eé]l[eé] ?maroc|chada tv|al ?maghribia|maroc|morocco|marokko",
        RegexOption.IGNORE_CASE
    )
    private val mecca = Regex("mak+ah|mec+a(?!\\p{L})|mek+a(?!\\p{L})|mecque|ka'?aba|sau?di qur'?an|qur'?an (al )?kare+m|مكة|القرآن الكريم", RegexOption.IGNORE_CASE)
    /** Still there, but after the real channels. */
    private val less = Regex("radio|24\\s?[/-]\\s?7", RegexOption.IGNORE_CASE)

    private class Entry(val channel: LiveStream, val name: String, val country: String?, val group: String)

    /** [groups] are the ones that may be shown. Null when there is nothing Dutch or Arabic: then the provider's own groups are better. */
    fun build(groups: List<Category>, channels: List<LiveStream>, label: (Own) -> String): LiveLineup? {
        val names = groups.filterNot { Suggestions.isAdult(it.categoryName) }.associate { it.categoryId to it.categoryName }
        val countries = names.mapValues { (_, name) ->
            when {
                moroccoGroup.containsMatchIn(name) -> "MA"
                else -> ChannelName.code(name) ?: if (dutch.containsMatchIn(name)) "NL" else null
            }
        }
        val found = channels.mapNotNull { c ->
            val group = names[c.categoryId] ?: return@mapNotNull null
            if (ChannelName.isDivider(c.name)) return@mapNotNull null
            Entry(c, ChannelName.clean(c.name), ChannelName.code(c.name) ?: countries[c.categoryId], group)
        }
        // "4K | NPO 1" in a group for 4K only: Dutch, because the Dutch groups have that channel too.
        val dutchKeys = found.filter { it.country == "NL" }.mapTo(HashSet()) { ChannelName.key(it.name) }
        val all = found.map {
            if (it.country == null && ChannelName.isQualityGroup(it.group) && ChannelName.key(it.name) in dutchKeys)
                Entry(it.channel, it.name, "NL", it.group) else it
        }
        val (events, rest) = all.partition { ppv.containsMatchIn(it.group) || ppv.containsMatchIn(it.name) }
        val sports = rest.filter { sport.containsMatchIn(it.group) || sport.containsMatchIn(it.name) }
        val sportSet = sports.toHashSet()
        val home = rest.filter { it.country == "NL" && it !in sportSet }.sortedBy { less.containsMatchIn(it.group) }
        val morocco = rest.filter { it.country == "MA" || moroccoName.containsMatchIn(it.name) }
        val meccan = rest.filter { mecca.containsMatchIn(it.name) }
        if (rest.none { it.country == "NL" } && morocco.isEmpty() && meccan.isEmpty()) return null

        val alternatives = HashMap<Int, List<Int>>()
        val guides = HashMap<Int, Int>()
        val order = listOf("NL", "BE", "UK")
        val lists = mapOf(
            Own.DUTCH to merge(home, alternatives, guides),
            Own.SPORT to merge(sports.sortedBy { e -> order.indexOf(e.country).takeIf { it >= 0 } ?: order.size }, alternatives, guides),
            // Every event is its own channel, also when two have the same name.
            Own.PPV to events.distinctBy { it.channel.streamId }.map { it.channel.copy(name = it.name) },
            Own.ARABIC to merge((morocco + meccan).distinct(), alternatives, guides)
        ).filterValues { it.isNotEmpty() }
        return LiveLineup(
            groups = lists.keys.map { Category(it.id, label(it)) },
            // Counted from 1: the provider's numbers run into the thousands.
            channels = lists.flatMap { (own, list) -> list.mapIndexed { i, c -> c.copy(categoryId = own.id, num = i + 1) } },
            alternatives = alternatives,
            guides = guides
        )
    }

    private fun merge(entries: List<Entry>, alternatives: MutableMap<Int, List<Int>>, guides: MutableMap<Int, Int>): List<LiveStream> {
        val used = HashSet<String>()
        return entries.groupBy { it.country to ChannelName.key(it.name) }.map { (key, versions) ->
            val best = versions.sortedWith(
                compareByDescending<Entry> { ChannelName.quality(it.channel.name) }.thenBy { it.channel.epgChannelId.isNullOrBlank() }
            )
            val chosen = best.first()
            if (chosen.channel.epgChannelId.isNullOrBlank()) best.firstOrNull { !it.channel.epgChannelId.isNullOrBlank() }
                ?.let { guides[chosen.channel.streamId] = it.channel.streamId }
            val others = best.map { it.channel.streamId }.distinct() - chosen.channel.streamId
            if (others.isNotEmpty()) alternatives[chosen.channel.streamId] = others
            // The same channel from two countries: tell them apart.
            val name = if (used.add(key.second) || key.first == null) chosen.name else "${chosen.name} (${key.first})"
            chosen.channel.copy(name = name)
        }
    }
}
