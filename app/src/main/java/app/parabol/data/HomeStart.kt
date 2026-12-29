package app.parabol.data

/** Chooses which channel Home (and the background of Live TV) opens with. */
object HomeStart {

    /**
     * The channel watched last, else the first favorite, else the first channel of the first
     * visible group. The session's list is what channel up/down goes through afterwards.
     * [visibleGroupIds] are the groups the user hasn't hidden, in menu order.
     */
    fun session(
        lastGroupId: String?,
        lastStreamId: Int?,
        channels: List<LiveStream>,
        favorites: Set<String>,
        visibleGroupIds: List<String>,
        favoritesGroupId: String
    ): LiveSession? {
        val visible = visibleGroupIds.toSet()
        val favoriteChannels = channels.filter { "live:${it.streamId}" in favorites }.distinctBy { it.streamId }
        fun group(id: String) = channels.filter { it.categoryId == id }.distinctBy { it.streamId }

        if (lastStreamId != null) {
            val fromFavorites = favoriteChannels.indexOfFirst { it.streamId == lastStreamId }
            if (lastGroupId == favoritesGroupId && fromFavorites >= 0) {
                return LiveSession(favoritesGroupId, favoriteChannels, fromFavorites)
            }
            // A provider can move a channel to another group, so look it up by its id.
            val groupId = channels.firstOrNull { it.streamId == lastStreamId && it.categoryId in visible }?.categoryId
            if (groupId != null) {
                val list = group(groupId)
                return LiveSession(groupId, list, list.indexOfFirst { it.streamId == lastStreamId })
            }
        }
        if (favoriteChannels.isNotEmpty()) return LiveSession(favoritesGroupId, favoriteChannels, 0)
        val filled = channels.mapTo(HashSet()) { it.categoryId }
        val first = visibleGroupIds.firstOrNull { it in filled } ?: return null
        return LiveSession(first, group(first), 0)
    }

    /**
     * False when all connections of the subscription are already in use, e.g. someone else in
     * the house is watching: starting a preview by itself could then cut off their stream.
     */
    fun connectionFree(user: UserInfo): Boolean {
        val max = user.maxConnections?.toIntOrNull() ?: return true
        val active = user.activeConnections?.toIntOrNull() ?: return true
        return max <= 0 || active < max
    }
}
