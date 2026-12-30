package app.parabol.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/**
 * Persistent storage: accounts (profiles), per-profile favorites/hidden groups,
 * and stream format.
 *
 * Favorite keys:   "live:<streamId>", "vod:<streamId>", "series:<seriesId>"
 * Hidden keys:     "live:<categoryId>", "vod:<categoryId>", "series:<categoryId>"
 * Both are stored PER PROFILE, since different accounts have different content.
 */
class Store(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("parabol", Context.MODE_PRIVATE)
    private val gson = Gson()

    // ---- Profiles (accounts) ----

    fun getProfiles(): List<Profile> {
        migrateLegacySingleAccountIfNeeded()
        val json = prefs.getString("profiles", null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<Profile>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun setProfiles(profiles: List<Profile>) {
        prefs.edit().putString("profiles", gson.toJson(profiles)).apply()
    }

    fun addProfile(
        name: String, baseUrl: String, username: String, password: String,
        kind: String? = null, epgUrl: String? = null
    ): Profile {
        val profile = Profile(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { username },
            baseUrl = if (kind == "m3u") baseUrl.trim() else baseUrl.trimEnd('/'),
            username = username,
            password = password,
            kind = kind,
            epgUrl = epgUrl?.ifBlank { null }
        )
        val updated = getProfiles() + profile
        setProfiles(updated)
        if (activeProfileId.isBlank()) activeProfileId = profile.id
        return profile
    }

    /**
     * Adds an account, or updates the existing one when the same server + username is
     * entered again (e.g. after a password change). Keeps its id, so its favorites,
     * and hidden groups stay attached to it.
     */
    fun upsertProfile(
        name: String, baseUrl: String, username: String, password: String,
        kind: String? = null, epgUrl: String? = null
    ): Profile {
        val normalizedUrl = if (kind == "m3u") baseUrl.trim() else baseUrl.trimEnd('/')
        val profiles = getProfiles()
        val existing = profiles.firstOrNull {
            it.baseUrl.equals(normalizedUrl, ignoreCase = true) && it.username == username && it.kind == kind
        } ?: return addProfile(name, baseUrl, username, password, kind, epgUrl)
        val updated = existing.copy(
            name = name.ifBlank { existing.name },
            baseUrl = normalizedUrl,
            password = password,
            epgUrl = epgUrl?.ifBlank { null }
        )
        setProfiles(profiles.map { if (it.id == existing.id) updated else it })
        return updated
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    fun removeProfile(id: String) {
        setProfiles(getProfiles().filter { it.id != id })
        prefs.edit()
            .remove("favorites_$id")
            .remove("hiddenGroups_$id")
            .remove("epgOffset_$id")
            .remove("heights_$id")
            .remove(watchingKey(id))
            .remove(watchedKey(id))
            .remove("titlesFetchedAt2_$id")
            .apply()
        if (activeProfileId == id) {
            activeProfileId = getProfiles().firstOrNull()?.id ?: ""
        }
    }

    var activeProfileId: String
        get() = prefs.getString("activeProfileId", "") ?: ""
        set(v) = prefs.edit().putString("activeProfileId", v).apply()

    fun activeProfile(): Profile? = getProfiles().firstOrNull { it.id == activeProfileId }

    val hasCredentials: Boolean
        get() = activeProfile() != null

    /** One-time migration from the old single-account storage format. */
    private fun migrateLegacySingleAccountIfNeeded() {
        if (prefs.contains("profiles")) return
        val legacyBaseUrl = prefs.getString("baseUrl", "") ?: ""
        val legacyUsername = prefs.getString("username", "") ?: ""
        val legacyPassword = prefs.getString("password", "") ?: ""
        if (legacyBaseUrl.isBlank() || legacyUsername.isBlank() || legacyPassword.isBlank()) {
            prefs.edit().putString("profiles", gson.toJson(emptyList<Profile>())).apply()
            return
        }
        val profile = Profile(
            id = UUID.randomUUID().toString(),
            name = legacyUsername,
            baseUrl = legacyBaseUrl.trimEnd('/'),
            username = legacyUsername,
            password = legacyPassword
        )
        prefs.edit()
            .putString("profiles", gson.toJson(listOf(profile)))
            .putString("activeProfileId", profile.id)
            // Migrate old global favorites/hidden groups into this profile's namespace
            .putStringSet("favorites_${profile.id}", prefs.getStringSet("favorites", emptySet()))
            .putStringSet("hiddenGroups_${profile.id}", prefs.getStringSet("hiddenGroups", emptySet()))
            .remove("baseUrl")
            .remove("username")
            .remove("password")
            .remove("favorites")
            .remove("hiddenGroups")
            .apply()
    }

    // ---- Size of the menus on a TV: "small", "normal" or "large" (device preference) ----
    var tvUiSize: String
        get() = prefs.getString("tvUiSize", "normal") ?: "normal"
        set(v) = prefs.edit().putString("tvUiSize", v).apply()

    // ---- How movies are fitted on the screen, see PictureSize (device preference) ----
    var pictureSize: String?
        get() = prefs.getString("pictureSize", null)
        set(v) = prefs.edit().putString("pictureSize", v).apply()

    // ---- Subtitles that movies and series start with, see SubtitleChoice (device preference) ----
    var subtitles: String?
        get() = prefs.getString("subtitles", null)
        set(v) = prefs.edit().putString("subtitles", v).apply()

    // ---- Stream format for live TV (shared across profiles; a device/app preference) ----
    var useHls: Boolean
        get() = prefs.getBoolean("useHls", true)
        set(v) = prefs.edit().putBoolean("useHls", v).apply()

    // ---- Play the last channel (muted) behind Home and Live TV (device preference) ----
    var homeVideo: Boolean
        get() = prefs.getBoolean("homeVideo", true)
        set(v) = prefs.edit().putBoolean("homeVideo", v).apply()

    // ---- Live TV in a few groups of Parabol's own, see ChannelGroups (device preference) ----
    var ownGroups: Boolean
        get() = prefs.getBoolean("ownGroups", true)
        set(v) = prefs.edit().putBoolean("ownGroups", v).apply()

    // ---- Last watched channel: group and channel (scoped to the active profile) ----
    fun getLastChannel(): Pair<String?, Int>? {
        val streamId = prefs.getInt("lastChannel_$activeProfileId", -1)
        return if (streamId < 0) null else prefs.getString("lastGroup_$activeProfileId", null) to streamId
    }

    fun setLastChannel(groupId: String?, streamId: Int) {
        val id = activeProfileId
        if (id.isBlank()) return
        prefs.edit().putString("lastGroup_$id", groupId).putInt("lastChannel_$id", streamId).apply()
    }

    // ---- Lines of picture that really came in per channel, to choose the sharpest version (scoped to the active profile) ----
    fun getHeights(): Map<Int, Int> = prefs.getString("heights_$activeProfileId", null).orEmpty().split(',').mapNotNull {
        val (id, height) = it.split(':').map(String::toIntOrNull).takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        if (id == null || height == null) null else id to height
    }.toMap()

    fun setHeights(heights: Map<Int, Int>) {
        if (activeProfileId.isBlank()) return
        prefs.edit().putString("heights_$activeProfileId", heights.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()
    }

    // ---- TV guide time correction in hours (scoped to the active profile) ----
    // Many providers deliver guide data shifted by the server's timezone; this lets the
    // user correct it per account, like other players do.
    fun getEpgOffsetHours(profileId: String = activeProfileId): Int {
        if (profileId.isBlank()) return 0
        return prefs.getInt("epgOffset_$profileId", 0)
    }

    fun setEpgOffsetHours(hours: Int) {
        val id = activeProfileId
        if (id.isBlank()) return
        prefs.edit().putInt("epgOffset_$id", hours.coerceIn(-12, 12)).apply()
    }

    // ---- Favorites (scoped to the active profile) ----
    fun getFavorites(): Set<String> {
        val id = activeProfileId
        if (id.isBlank()) return emptySet()
        return prefs.getStringSet("favorites_$id", emptySet()) ?: emptySet()
    }

    fun setFavorites(value: Set<String>) {
        val id = activeProfileId
        if (id.isBlank()) return
        prefs.edit().putStringSet("favorites_$id", value).apply()
    }

    // ---- Continue watching (scoped to the active profile), last watched first ----
    fun watchingKey(profileId: String = activeProfileId) = "watching_$profileId"

    fun getWatching(): List<Watching> = watchingList(watchingKey())

    fun setWatching(value: List<Watching>) = setWatchingList(watchingKey(), value)

    // ---- What was watched, also when finished (scoped to the active profile), last watched first ----
    fun watchedKey(profileId: String = activeProfileId) = "watched_$profileId"

    fun getWatched(): List<Watching> = watchingList(watchedKey())

    fun setWatched(value: List<Watching>) = setWatchingList(watchedKey(), value)

    private fun watchingList(key: String): List<Watching> {
        val json = prefs.getString(key, null) ?: return emptyList()
        return runCatching { gson.fromJson(json, Array<Watching>::class.java).toList() }.getOrDefault(emptyList())
    }

    private fun setWatchingList(key: String, value: List<Watching>) {
        if (activeProfileId.isBlank()) return
        prefs.edit().putString(key, gson.toJson(value)).apply()
    }

    // ---- When movies and series were last fetched completely, per profile ----
    // "2": lists stored by 2.14 and older lack dates, so they are fetched once more.
    fun getTitlesFetchedAt(profileId: String): Long = prefs.getLong("titlesFetchedAt2_$profileId", 0)

    fun setTitlesFetchedAt(profileId: String, millis: Long) =
        prefs.edit().putLong("titlesFetchedAt2_$profileId", millis).apply()

    // ---- Hidden groups (scoped to the active profile) ----
    fun getHiddenGroups(): Set<String> {
        val id = activeProfileId
        if (id.isBlank()) return emptySet()
        return prefs.getStringSet("hiddenGroups_$id", emptySet()) ?: emptySet()
    }

    fun setHiddenGroups(value: Set<String>) {
        val id = activeProfileId
        if (id.isBlank()) return
        prefs.edit().putStringSet("hiddenGroups_$id", value).apply()
    }

}
