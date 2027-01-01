package app.parabol

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.parabol.data.*
import android.content.SharedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val store = Store(app)
    private var api: XtreamApi? = null

    /** Loaded content per account, kept on the device so the next start shows it at once. */
    private val contentCache = ContentCache(java.io.File(app.filesDir, "content"))
    private var snapshot: ContentSnapshot? = null
    private var loadToken = 0

    /** Last time's Home is being read; takes a moment. */
    var readingHome by mutableStateOf(false); private set
    /** True while the stored lists are being read (Home shows that instead of "Loading content"). */
    var readingStored by mutableStateOf(false); private set
    /** What the last start did (read from the device, downloaded, saved), shown under "About Parabol". */
    var contentReport by mutableStateOf(""); private set
    private var reportStart = ""
    private val reportSaves = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val saveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val saveLock = kotlinx.coroutines.sync.Mutex()

    // ---- UI state ----
    var isLoggedIn by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var loginError by mutableStateOf(false)
    /** Goes up by one after every successful login / added account (the login screen watches it). */
    var loginSuccessTick by mutableStateOf(0); private set
    /** True when the active provider could not be reached; the UI shows a retry banner. */
    var contentError by mutableStateOf(false); private set
    var userInfo by mutableStateOf<UserInfo?>(null); private set

    var liveCategories by mutableStateOf<List<Category>>(emptyList()); private set
    var vodCategories by mutableStateOf<List<Category>>(emptyList()); private set
    var seriesCategories by mutableStateOf<List<Category>>(emptyList()); private set

    var liveStreams by mutableStateOf<List<LiveStream>>(emptyList()); private set
    var vodStreams by mutableStateOf<List<VodStream>>(emptyList()); private set
    var seriesList by mutableStateOf<List<SeriesStream>>(emptyList()); private set

    var favorites by mutableStateOf<Set<String>>(emptySet()); private set
    /** Movies and series the user is in the middle of, last watched first. */
    var watching by mutableStateOf<List<Watching>>(emptyList()); private set
    /** The last movies and series that were played, also finished ones. */
    var watched by mutableStateOf<List<Watching>>(emptyList()); private set
    // The player saves while Home is already coming back, so listen instead of reading once.
    private val watchingListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == store.watchingKey()) watching = store.getWatching()
        if (key == store.watchedKey()) watched = store.getWatched()
    }
    /** Guide time correction in hours for the active account (see Settings). */
    var epgOffsetHours by mutableStateOf(0); private set
    var hiddenGroups by mutableStateOf<Set<String>>(emptySet()); private set

    // Short EPG per channel (current + upcoming programmes), loaded lazily per visible row.
    val epgCache = mutableStateMapOf<Int, ShortEpg>()
    private val epgInFlight = mutableSetOf<Int>()
    // Many rows become visible at once; cap parallel guide requests so the provider isn't flooded.
    private val epgLimiter = Semaphore(6)

    /** Last group opened in Live TV, so re-entering the screen returns to it. */
    var lastLiveGroupId: String? = null
    /** Live session to resume in split view when coming back from the full TV guide. */
    var resumeLiveSession: LiveSession? = null
    /** With [resumeLiveSession]: open that channel full screen (picked on Home) instead of behind the guide. */
    var resumeFullscreen = false
    var fullEpg by mutableStateOf<List<EpgListing>?>(null); private set
    var epgLoading by mutableStateOf(false); private set

    var seriesInfo by mutableStateOf<SeriesInfoResponse?>(null); private set
    var seriesInfoLoading by mutableStateOf(false); private set

    /** Of the movie whose page is open; null while loading and when the provider has none. */
    var movieInfo by mutableStateOf<TitleInfo?>(null); private set
    /** The movie [movieInfo] belongs to. */
    var movieInfoId by mutableStateOf<Int?>(null); private set
    var movieInfoLoading by mutableStateOf(false); private set

    var profiles by mutableStateOf<List<Profile>>(emptyList()); private set
    var activeProfile by mutableStateOf<Profile?>(null); private set


    // Running jobs, so a newer request can cancel an older one instead of being
    // overwritten by its (late) result, e.g. when switching accounts or channels quickly.
    private var loadAllJob: Job? = null
    private var epgJob: Job? = null
    private var seriesInfoJob: Job? = null
    private var movieInfoJob: Job? = null

    init {
        refreshProfiles()
        store.registerListener(watchingListener)
    }

    /** With a single account there is nothing to choose, so it opens by itself. */
    fun openOnlyAccount() {
        if (!isLoggedIn) profiles.singleOrNull()?.let { switchProfile(it.id) }
    }

    private fun refreshProfiles() {
        profiles = store.getProfiles()
        activeProfile = store.activeProfile()
    }

    // ---- Connection & accounts ----

    /** Used both for the very first login and for adding a further account in Settings. */
    fun connect(baseUrl: String, username: String, password: String, profileName: String = "") {
        loading = true
        loginError = false
        viewModelScope.launch {
            try {
                val client = XtreamApi.create(baseUrl)
                val response = client.login(username, password)
                val ok = response.userInfo?.auth == 1 ||
                        response.userInfo?.status.equals("Active", ignoreCase = true)
                if (ok) {
                    // Re-entering an existing login updates that account instead of
                    // creating a duplicate (with its own empty favorites).
                    val profile = store.upsertProfile(
                        profileName.ifBlank { username }, baseUrl.trim(), username.trim(), password.trim()
                    )
                    store.activeProfileId = profile.id
                    clearContent()
                    api = client
                    userInfo = response.userInfo
                    favorites = store.getFavorites()
                    watching = store.getWatching()
                    watched = store.getWatched()
                    hiddenGroups = store.getHiddenGroups()
                    epgOffsetHours = 0 // the guide time correction setting was removed
                    contentError = false
                    isLoggedIn = true
                    refreshProfiles()
                    loadAll()
                    loginSuccessTick++
                } else {
                    loginError = true
                }
            } catch (e: Exception) {
                loginError = true
            } finally {
                loading = false
            }
        }
    }

    /** Adds or re-opens an M3U account: the playlist must be readable and contain something. */
    fun connectM3u(playlistUrl: String, guideUrl: String, profileName: String) {
        loading = true
        loginError = false
        viewModelScope.launch {
            try {
                M3uApi.reset(playlistUrl.trim())
                val client = M3uApi.get(playlistUrl.trim(), guideUrl.trim().ifBlank { null })
                val response = client.login("", "")
                if (response.userInfo?.auth == 1) {
                    val profile = store.upsertProfile(profileName, playlistUrl.trim(), "", "", "m3u", guideUrl.trim())
                    store.activeProfileId = profile.id
                    clearContent()
                    api = client
                    userInfo = response.userInfo
                    favorites = store.getFavorites()
                    watching = store.getWatching()
                    watched = store.getWatched()
                    hiddenGroups = store.getHiddenGroups()
                    epgOffsetHours = 0
                    contentError = false
                    isLoggedIn = true
                    refreshProfiles()
                    loadAll()
                    loginSuccessTick++
                } else {
                    loginError = true
                }
            } catch (e: Exception) {
                loginError = true
            } finally {
                loading = false
            }
        }
    }

    /** Switches the active account and reloads everything scoped to it. */
    fun switchProfile(id: String) {
        val profile = store.getProfiles().firstOrNull { it.id == id } ?: return
        val switchingAccount = activeProfile?.id != id || liveCategories.isEmpty()
        store.activeProfileId = id
        loading = true
        loginError = false
        if (switchingAccount) userInfo = null
        if (switchingAccount) clearContent() // never show account A's lists under account B
        // Favorites and groups are local, so show them even if the server is unreachable.
        favorites = store.getFavorites()
        watching = store.getWatching()
        watched = store.getWatched()
        hiddenGroups = store.getHiddenGroups()
        epgOffsetHours = 0 // the guide time correction setting was removed
        refreshProfiles()
        // Keep a client even if login fails, so "retry" and playback URLs still work.
        // create() throws on a malformed URL, so guard it rather than crash at startup.
        val client = runCatching { XtreamApi.forProfile(profile) }.getOrNull()
        api = client
        isLoggedIn = true
        if (client == null) {
            contentError = true
            loading = false
            return
        }
        // Stored lists appear (and missing ones load) right away; the login check runs
        // alongside, it only provides the subscription details.
        loadAll()
        viewModelScope.launch {
            attempt { client.login(profile.username, profile.password) }?.let { userInfo = it.userInfo }
        }
    }

    /**
     * Runs a network call and returns null on failure — but lets cancellation through,
     * so a cancelled (superseded) request never writes "failed"/"empty" state.
     */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** Called from the error banner. */
    fun retryConnection() {
        val profile = store.activeProfile() ?: return
        switchProfile(profile.id)
    }

    private fun clearContent() {
        loadAllJob?.cancel()
        snapshot = null
        liveCategories = emptyList(); vodCategories = emptyList(); seriesCategories = emptyList()
        liveStreams = emptyList(); vodStreams = emptyList(); seriesList = emptyList()
        epgCache.clear()
        epgInFlight.clear()
        lastLiveGroupId = null
        resumeLiveSession = null
        resumeFullscreen = false
        fullEpg = null
        seriesInfo = null
        watching = emptyList()
        watched = emptyList()
        homeRows = emptyList()
        readingHome = false
    }

    override fun onCleared() = store.unregisterListener(watchingListener)

    /** Removes an account. If it was the active one, switches to another if available. */
    fun removeProfile(id: String) {
        store.removeProfile(id)
        saveScope.launch { saveLock.withLock { contentCache.delete(id) } }
        app.parabol.player.SoundTap.worker.execute { app.parabol.player.IntroStore.of(getApplication()).deleteAccount(id) }
        refreshProfiles()
        val next = store.activeProfile()
        if (next != null) {
            switchProfile(next.id)
        } else {
            api = null
            isLoggedIn = false
            userInfo = null
            contentError = false
            clearContent()
            loading = false
            }
    }

    /** Removes the currently active account (used by the Settings "logout" button). */
    fun logout() {
        val id = store.activeProfileId
        if (id.isNotBlank()) removeProfile(id)
    }

    // ---- Content ----

    /**
     * Shows the content kept on the device right away, then fetches only what is missing:
     * visible groups that were never loaded (new groups, or a group switched on in
     * "Manage groups"). [force] ("Refresh content") fetches all visible groups again.
     * [titles]: fetch the movies and series again too, see [refreshOldTitles].
     */
    fun loadAll(force: Boolean = false, titles: Boolean = false) {
        val profile0 = store.activeProfile() ?: return
        if (force && profile0.isM3u) {
            // "Refresh content" for a playlist: read the playlist (and guide) again.
            M3uApi.reset(profile0.baseUrl)
            api = XtreamApi.forProfile(profile0)
            epgCache.clear()
        }
        val a = api ?: return
        val profile = profile0
        val u = profile.username
        val p = profile.password
        loadAllJob?.cancel()
        val token = ++loadToken
        loadAllJob = viewModelScope.launch {
            if (snapshot == null) {
                // Show what is stored on the device first, live TV before the (larger) movie list.
                readingStored = true
                val t0 = System.currentTimeMillis()
                val id = profile.id
                // Home as it was last time, before the much larger lists it was made from.
                if (homeRows.isEmpty()) {
                    readingHome = true
                    homeRows = withContext(Dispatchers.IO) { contentCache.loadHome(id) }
                    readingHome = false
                }
                val cats = withContext(Dispatchers.IO) { contentCache.loadGroups(id) }
                cats?.first?.takeIf { it.isNotEmpty() }?.let { liveCategories = it }
                cats?.second?.takeIf { it.isNotEmpty() }?.let { vodCategories = it }
                cats?.third?.takeIf { it.isNotEmpty() }?.let { seriesCategories = it }
                val (liveMap, liveList) = withContext(Dispatchers.IO) { contentCache.loadLive(id).let { it to it?.values?.flatten() } }
                liveList?.let { liveStreams = it }
                val (vodMap, seriesMap) = coroutineScope {
                    val v = async(Dispatchers.IO) { contentCache.loadVod(id).let { it to it?.values?.flatten() } }
                    val s = async(Dispatchers.IO) { contentCache.loadSeries(id).let { it to it?.values?.flatten() } }
                    v.await().second?.let { vodStreams = it }
                    s.await().second?.let { seriesList = it }
                    v.await().first to s.await().first
                }
                snapshot = if (cats == null && liveMap == null && vodMap == null && seriesMap == null) null
                    else ContentSnapshot(cats?.first, cats?.second, cats?.third, liveMap, vodMap, seriesMap)
                readingStored = false
                val sec = (System.currentTimeMillis() - t0) / 100 / 10.0
                reportStart = snapshot?.let {
                    "Van dit toestel gelezen in $sec s: ${liveStreams.size} zenders, ${vodStreams.size} films, ${seriesList.size} series."
                } ?: "Niets opgeslagen op dit toestel (${contentCache.lastError ?: "eerste keer"})."
                reportSaves.clear()
                updateReport("")
            }
            val old = snapshot ?: ContentSnapshot()
            // Only show "loading" when there is nothing to show yet.
            loading = old.isEmpty
            val hidden = hiddenGroups
            val daily = force || titles || store.getTitlesFetchedAt(profile.id) == 0L
            try {
                coroutineScope {
                    // Nothing stored yet for a type: everything will be fetched anyway, so start
                    // that right away, together with the (small) group lists.
                    val liveAll = if (old.live.isNullOrEmpty()) async { attempt { a.getLiveStreams(u, p) } } else null
                    val vodAll = if (old.vod.isNullOrEmpty()) async { attempt { a.getVodStreams(u, p) } } else null
                    val seriesAll = if (old.series.isNullOrEmpty()) async { attempt { a.getSeries(u, p) } } else null
                    val lc = async { attempt { a.getLiveCategories(u, p) } }
                    val vc = async { attempt { a.getVodCategories(u, p) } }
                    val sc = async { attempt { a.getSeriesCategories(u, p) } }
                    val liveCats = lc.await() ?: old.liveCategories.orEmpty()
                    val vodCats = vc.await() ?: old.vodCategories.orEmpty()
                    val seriesCats = sc.await() ?: old.seriesCategories.orEmpty()
                    liveCategories = liveCats; vodCategories = vodCats; seriesCategories = seriesCats
                    if (liveCats != old.liveCategories.orEmpty() || vodCats != old.vodCategories.orEmpty() ||
                        seriesCats != old.seriesCategories.orEmpty()
                    ) persist(profile.id, "groepen") { contentCache.saveGroups(it, liveCats, vodCats, seriesCats) }

                    // Each type is shown and saved as soon as it is done, without waiting for the others.
                    val live = async {
                        ContentLoader.refresh(liveCats, old.live.orEmpty(), { "live:$it" in hidden }, force,
                            { it.categoryId }, { liveAll?.await() ?: attempt { a.getLiveStreams(u, p) } },
                            { id -> attempt { a.getLiveStreams(u, p, categoryId = id) } }
                        ).also { o ->
                            if (o.changed) liveStreams = o.groups.values.flatten()
                            if (o.changed) persist(profile.id, "zenders") { contentCache.saveContent(it, "live", o.groups) }
                        }
                    }
                    val vod = async {
                        ContentLoader.refresh(vodCats, old.vod.orEmpty(), { "vod:$it" in hidden }, daily,
                            { it.categoryId }, { vodAll?.await() ?: attempt { a.getVodStreams(u, p) } },
                            { id -> attempt { a.getVodStreams(u, p, categoryId = id) } }
                        ).also { o ->
                            if (o.changed) vodStreams = o.groups.values.flatten()
                            if (o.changed) persist(profile.id, "films") { contentCache.saveContent(it, "vod", o.groups) }
                        }
                    }
                    val series = async {
                        ContentLoader.refresh(seriesCats, old.series.orEmpty(), { "series:$it" in hidden }, daily,
                            { it.categoryId }, { seriesAll?.await() ?: attempt { a.getSeries(u, p) } },
                            { id -> attempt { a.getSeries(u, p, categoryId = id) } }
                        ).also { o ->
                            if (o.changed) seriesList = o.groups.values.flatten()
                            if (o.changed) persist(profile.id, "series") { contentCache.saveContent(it, "series", o.groups) }
                        }
                    }
                    val l = live.await(); val v = vod.await(); val s = series.await()
                    if (daily && !v.failed && !s.failed) store.setTitlesFetchedAt(profile.id, System.currentTimeMillis())
                    fun what(o: ContentLoader.Outcome<*>) = when (o.fetched) {
                        "" -> "niets"; "all" -> "alles"; else -> "${o.fetched} groepen"
                    } + if (o.failed) " (mislukt)" else ""
                    updateReport("Opgehaald: zenders ${what(l)}, films ${what(v)}, series ${what(s)}.")
                    val next = ContentSnapshot(liveCats, vodCats, seriesCats, l.groups, v.groups, s.groups)
                    snapshot = next
                    val nothingLoaded = lc.await() == null && vc.await() == null && sc.await() == null
                    contentError = (nothingLoaded || (l.failed && v.failed && s.failed)) && next.isEmpty
                }
            } finally {
                if (token == loadToken) loading = false // a newer load manages the flag itself
            }
        }
    }

    /**
     * Saves in the background, outside the loading job: the screen never waits for it,
     * and a newer load (or leaving the screen) doesn't cut a save off halfway.
     * Saves run one at a time.
     */
    private fun persist(profileId: String, part: String, block: (String) -> Boolean) {
        saveScope.launch {
            saveLock.withLock {
                val t0 = System.currentTimeMillis()
                val ok = block(profileId)
                val sec = (System.currentTimeMillis() - t0) / 100 / 10.0
                reportSaves[part] = if (ok) "$part opgeslagen ($sec s)" else "$part NIET opgeslagen: ${contentCache.lastError}"
                kotlinx.coroutines.withContext(Dispatchers.Main) { updateReport(null) }
            }
        }
    }

    private var reportFetch = ""
    private fun updateReport(fetch: String?) {
        if (fetch != null) reportFetch = fetch
        contentReport = listOf(reportStart, reportFetch, reportSaves.values.joinToString(", "))
            .filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun applySnapshot(s: ContentSnapshot) {
        if (!s.liveCategories.isNullOrEmpty()) liveCategories = s.liveCategories
        if (!s.vodCategories.isNullOrEmpty()) vodCategories = s.vodCategories
        if (!s.seriesCategories.isNullOrEmpty()) seriesCategories = s.seriesCategories
        liveStreams = s.live.orEmpty().values.flatten()
        vodStreams = s.vod.orEmpty().values.flatten()
        seriesList = s.series.orEmpty().values.flatten()
    }

    fun channelsInCategory(categoryId: String): List<LiveStream> =
        liveStreams.filter { it.categoryId == categoryId }

    fun moviesInCategory(categoryId: String): List<VodStream> =
        vodStreams.filter { it.categoryId == categoryId }

    fun seriesInCategory(categoryId: String): List<SeriesStream> =
        seriesList.filter { it.categoryId == categoryId }

    // ---- Groups and channels of Live TV ----

    /** Parabol's own groups instead of the provider's; when nothing fits in them the provider's show anyway. */
    var ownGroups by mutableStateOf(store.ownGroups); private set

    fun chooseOwnGroups(on: Boolean) {
        ownGroups = on
        store.ownGroups = on
        lastLiveGroupId = null
    }

    var lineup by mutableStateOf(LiveLineup()); private set

    private data class LineupSource(val groups: List<Category>, val channels: List<LiveStream>, val own: Boolean)

    private fun lineupSource() = LineupSource(visibleCategories("live", liveCategories), liveStreams, ownGroups)

    private fun findLineup(source: LineupSource): LiveLineup =
        (if (source.own) ChannelGroups.build(source.groups, source.channels, ::ownGroupName) else null)
            ?: LiveLineup(source.groups, source.channels.map { it.copy(name = ChannelName.clean(it.name)) })

    private fun ownGroupName(group: ChannelGroups.Own) = getApplication<Application>().getString(
        when (group) {
            ChannelGroups.Own.DUTCH -> R.string.group_dutch
            ChannelGroups.Own.SPORT -> R.string.group_sport
            ChannelGroups.Own.PPV -> R.string.group_ppv
            ChannelGroups.Own.ARABIC -> R.string.group_arabic
        }
    )

    /** In the background: a provider can have tens of thousands of channels. */
    suspend fun updateLineup() {
        val source = lineupSource()
        lineup = withContext(Dispatchers.Default) { findLineup(source) }
    }

    /** A channel in all its qualities, the best first. What was measured while watching beats what the names say. */
    fun versions(streamId: Int): List<Int> {
        val main = if (streamId in lineup.alternatives) streamId else lineup.alternatives.entries.firstOrNull { streamId in it.value }?.key
        val ids = main?.let { listOf(it) + lineup.alternatives[it].orEmpty() } ?: return listOf(streamId)
        val scores = scores(ids)
        return ids.sortedByDescending { scores.getValue(it) }
    }

    private fun scores(ids: List<Int>): Map<Int, Int> {
        val heights = store.getHeights()
        val names = liveStreams.filter { it.streamId in ids }.associate { it.streamId to it.name }
        return ids.associateWith { id -> heights[id]?.let(ChannelName::measured) ?: ChannelName.quality(names[id].orEmpty()) }
    }

    /** Remembers the [height] of the picture, and gives a version that should be sharper than this one. */
    fun sharperVersion(streamId: Int, height: Int, failed: Set<Int>): Int? {
        val versions = versions(streamId)
        if (versions.size < 2 || height <= 0) return null
        val heights = store.getHeights()
        if (heights[streamId] != height) store.setHeights(heights + (streamId to height))
        val scores = scores(versions)
        return versions.filter { it !in failed && scores.getValue(it) > scores.getValue(streamId) }.maxByOrNull { scores.getValue(it) }
    }

    /** The version of a channel that can be watched back, if there is one. */
    fun catchupChannel(streamId: Int): LiveStream? {
        val ids = versions(streamId)
        return liveStreams.firstOrNull { it.streamId in ids && it.hasCatchup }
    }

    /** Everything search can find: what Live TV shows, then the channels that are in none of its groups. */
    fun searchableChannels(lineup: LiveLineup, all: List<LiveStream>, hidden: Set<String>): List<LiveStream> {
        val known = lineup.channels.mapTo(HashSet()) { it.streamId }
        lineup.alternatives.values.forEach { known += it }
        val others = all.filter { it.streamId !in known && "live:${it.categoryId}" !in hidden && !ChannelName.isDivider(it.name) }
            .map { it.copy(name = ChannelName.clean(it.name)) }
        return (lineup.channels + others).distinctBy { it.streamId }
    }

    /** A channel with the others of its group, to go through with channel up/down. */
    fun sessionFor(channel: LiveStream): LiveSession {
        val shown = lineup.channels.firstOrNull { it.streamId == channel.streamId || channel.streamId in lineup.alternatives[it.streamId].orEmpty() }
        val group = if (shown != null) lineup.channels.filter { it.categoryId == shown.categoryId }.distinctBy { it.streamId }
            else channelsInCategory(channel.categoryId.orEmpty()).distinctBy { it.streamId }.map { it.copy(name = ChannelName.clean(it.name)) }
        val id = (shown ?: channel).streamId
        return if (group.none { it.streamId == id }) LiveSession(channel.categoryId, listOf(channel), 0)
            else LiveSession((shown ?: channel).categoryId, group, group.indexOfFirst { it.streamId == id })
    }

    // ---- Start channel (background of Live TV) ----

    /** Live TV opens on the group of the channel watched last. */
    fun lastWatchedGroup(): String? =
        store.getLastChannel()?.first?.takeIf { it != app.parabol.ui.FAVORITES_GROUP || favoriteChannels.isNotEmpty() }

    /** The channel Live TV opens with, see [HomeStart.session]. */
    fun startSession(): LiveSession? {
        val last = store.getLastChannel()
        return HomeStart.session(
            last?.first, last?.second, lineup.channels, favoriteChannels,
            lineup.groups.map { it.categoryId }, app.parabol.ui.FAVORITES_GROUP
        )
    }

    /** Reading a file for its quality takes a connection, which someone else in the house may need. */
    fun connectionFree(): Boolean = userInfo?.let { HomeStart.connectionFree(it) } ?: true

    // ---- Rows on Home ----

    /** The rows of posters on Home. */
    var homeRows by mutableStateOf<List<HomeRow>>(emptyList()); private set

    /** Fills Home, away from the screen's own thread: a provider can list tens of thousands of titles. */
    suspend fun updateHome() {
        if (readingStored || (loading && vodStreams.isEmpty())) return // last time's rows stay until then
        val id = store.activeProfileId
        val rows = withContext(Dispatchers.Default) { findHome() }
        if (rows == homeRows) return
        homeRows = rows
        if (id.isNotEmpty() && vodStreams.isNotEmpty()) saveScope.launch { saveLock.withLock { contentCache.saveHome(id, rows) } }
    }

    private fun findHome(): List<HomeRow> {
        val groups = suitableGroups("vod", vodCategories)
        val movies = vodStreams.filter { it.categoryId in groups }.map {
            Title("vod:${it.streamId}", it.name, it.streamIcon, "vod:${it.categoryId}", it.rating?.toDoubleOrNull(), added = it.added, date = it.year)
        }
        val names = vodCategories.filter { it.categoryId in groups }.associate { "vod:${it.categoryId}" to it.categoryName }
        // Before this was remembered, only the unfinished ones are known.
        return HomeRows(names).rows(movies, (watched + watching).distinctBy { it.key })
    }

    /** Groups to suggest titles from: not hidden and not for adults. */
    private fun suitableGroups(type: String, all: List<Category>): Set<String> =
        visibleCategories(type, all).filterNot { Suggestions.isAdult(it.categoryName) }.mapTo(HashSet()) { it.categoryId }

    /** A playlist is only read again with "Refresh content". */
    private fun titlesAreOld(profile: Profile) =
        !profile.isM3u && System.currentTimeMillis() - store.getTitlesFetchedAt(profile.id) > 24 * 3_600_000L

    /**
     * Once a day, so new movies and series turn up by themselves. Not while the app starts: on a TV it
     * takes a while. [watching] a channel it waits too, but not for days.
     */
    fun refreshOldTitles(watching: Boolean) {
        val profile = store.activeProfile() ?: return
        if (api == null || loadAllJob?.isActive == true || !titlesAreOld(profile)) return
        if (watching && System.currentTimeMillis() - store.getTitlesFetchedAt(profile.id) < 72 * 3_600_000L) return
        // An hour between two tries when the provider doesn't answer.
        if (System.currentTimeMillis() - titlesTriedAt < 3_600_000L) return
        titlesTriedAt = System.currentTimeMillis()
        loadAll(titles = true)
    }
    private var titlesTriedAt = 0L

    /**
     * Whether a channel may start playing by itself behind the menus: switched on in Settings,
     * not over a metered (mobile) connection, and only when the provider has confirmed that
     * the subscription has a connection left.
     */
    fun previewAllowed(): Boolean {
        if (!store.homeVideo) return false
        val user = userInfo ?: return false
        val network = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java)
        if (runCatching { network.isActiveNetworkMetered }.getOrDefault(true)) return false
        return HomeStart.connectionFree(user)
    }

    // ---- Favorites ----

    fun isFavorite(key: String) = favorites.contains(key)

    fun toggleFavorite(key: String) {
        val next = favorites.toMutableSet()
        if (!next.add(key)) next.remove(key)
        favorites = next
        store.setFavorites(next)
    }


    // ---- Hidden groups ----

    fun isGroupHidden(type: String, categoryId: String) =
        hiddenGroups.contains("$type:$categoryId")

    fun toggleGroupHidden(type: String, categoryId: String) {
        val key = "$type:$categoryId"
        val next = hiddenGroups.toMutableSet()
        if (!next.add(key)) next.remove(key)
        hiddenGroups = next
        store.setHiddenGroups(next)
        if (key !in next) loadAll() // now visible: fetched if it was never loaded
    }

    fun visibleCategories(type: String, all: List<Category>): List<Category> =
        all.filter { !hiddenGroups.contains("$type:${it.categoryId}") }

    // ---- EPG ----

    /** Loads current + upcoming programmes for a channel; refreshed after 15 minutes. */
    fun loadShortEpg(streamId: Int) {
        val a = api ?: return
        val cached = epgCache[streamId]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < 15 * 60_000L) return
        if (!epgInFlight.add(streamId)) return
        viewModelScope.launch {
            val r = epgLimiter.withPermit {
                attempt { a.getShortEpg(profileUsername, profilePassword, lineup.guides[streamId] ?: streamId, 10) }
            }
            epgInFlight.remove(streamId)
            if (r != null) {
                epgCache[streamId] = ShortEpg(r.listings.orEmpty().withoutOverlaps(), System.currentTimeMillis())
            }
        }
    }

    /** The programme on now and the ones after it, using the account's guide time correction. */
    fun nowAndNext(streamId: Int, nowSeconds: Long = System.currentTimeMillis() / 1000): NowNext {
        val listings = epgCache[streamId]?.listings ?: return NowNext(null, emptyList())
        val offset = epgOffsetHours
        val upcoming = listings
            .filter { it.stopSeconds(offset) > nowSeconds }
            .sortedBy { it.startSeconds(offset) }
        val current = upcoming.firstOrNull { it.startSeconds(offset) <= nowSeconds }
        val next = if (current != null) upcoming.drop(1) else upcoming
        return NowNext(current, next)
    }

    /**
     * Fills the screens with fictional content without contacting a server.
     * Only used by the screenshot tests that render the README images.
     */
    @androidx.annotation.VisibleForTesting
    internal fun showDemoContent(
        profile: Profile,
        user: UserInfo,
        liveGroups: List<Category>,
        channels: List<LiveStream>,
        movieGroups: List<Category>,
        movies: List<VodStream>,
        seriesGroups: List<Category>,
        series: List<SeriesStream>,
        favoriteKeys: Set<String>,
        guide: Map<Int, List<EpgListing>>,
        hiddenKeys: Set<String> = emptySet(),
        allProfiles: List<Profile>? = null,
        continueWatching: List<Watching> = emptyList(),
        movie: Pair<Int, TitleInfo>? = null,
        openSeries: SeriesInfoResponse? = null
    ) {
        loadAllJob?.cancel()
        activeProfile = profile
        profiles = allProfiles ?: listOf(profile)
        userInfo = user
        liveCategories = liveGroups
        liveStreams = channels
        vodCategories = movieGroups
        vodStreams = movies
        seriesCategories = seriesGroups
        seriesList = series
        favorites = favoriteKeys
        watching = continueWatching
        movieInfo = movie?.second
        movieInfoId = movie?.first
        seriesInfo = openSeries
        hiddenGroups = hiddenKeys
        watched = emptyList()
        lineup = findLineup(lineupSource())
        homeRows = findHome()
        epgOffsetHours = 0
        epgCache.clear()
        val now = System.currentTimeMillis()
        guide.forEach { (id, listings) -> epgCache[id] = ShortEpg(listings, now) }
        contentError = false
        loading = false
        isLoggedIn = true
    }

    val favoriteChannels: List<LiveStream>
        get() = liveStreams.filter { favorites.contains("live:${it.streamId}") }.distinctBy { it.streamId }
            .mapIndexed { i, c -> c.copy(name = ChannelName.clean(c.name), num = if (ownGroups) i + 1 else c.num) }

    val favoriteMovies: List<VodStream>
        get() = vodStreams.filter { favorites.contains("vod:${it.streamId}") }

    val favoriteSeries: List<SeriesStream>
        get() = seriesList.filter { favorites.contains("series:${it.seriesId}") }

    @androidx.annotation.VisibleForTesting
    internal fun showDemoGuide(listings: List<EpgListing>) { fullEpg = listings }

    fun loadFullEpg(streamId: Int) {
        val a = api ?: return
        fullEpg = null
        epgLoading = true
        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            fullEpg = attempt { a.getFullEpg(profileUsername, profilePassword, lineup.guides[streamId] ?: streamId) }
                ?.listings.orEmpty().withoutOverlaps()
            epgLoading = false
        }
    }

    // ---- Continue watching ----

    fun removeWatching(key: String) {
        watching = ContinueWatching.remove(watching, key)
        store.setWatching(watching)
        watched = ContinueWatching.remove(watched, key) // no suggestions because of it either
        store.setWatched(watched)
    }

    fun movieItem(id: Int, title: String, image: String?, extension: String?) = PlayerQueue.Item(
        movieUrl(id, extension), title, Watching("vod:$id", title, image, extension)
    )

    /** All episodes of the opened series in order, over the seasons. */
    fun episodeItems(seriesId: Int): List<PlayerQueue.Item> {
        val info = seriesInfo ?: return emptyList()
        val listed = seriesList.firstOrNull { it.seriesId == seriesId }
        val name = listed?.name ?: info.info?.name.orEmpty()
        val image = listed?.cover ?: info.info?.cover
        return info.seasonsInOrder().flatMap { (season, episodes) ->
            episodes.map {
                PlayerQueue.Item(
                    if (isM3u) it.directSource.orEmpty() else episodeUrl(it.id, it.containerExtension),
                    it.title.orEmpty(),
                    Watching("series:$seriesId", name, image, episodeId = it.id, season = season, episode = it.episodeNumber)
                )
            }
        }
    }

    /** What to play to go on with [item] and where in that list; null when it can't be found (any more). */
    suspend fun continueQueue(item: Watching): Pair<List<PlayerQueue.Item>, Int>? {
        if (!item.isSeries) {
            val movie = movieItem(item.id, item.title, item.image, item.extension)
            return if (movie.url.isBlank()) null else listOf(movie) to 0
        }
        val a = api ?: return null
        seriesInfoJob?.cancel()
        seriesInfoLoading = false
        seriesInfo = attempt { a.getSeriesInfo(profileUsername, profilePassword, item.id) }
        val queue = episodeItems(item.id)
        val index = queue.indexOfFirst { it.watching?.episodeId == item.episodeId }
        return if (index < 0) null else queue to index
    }

    // ---- Movie and series detail ----

    fun loadMovieInfo(streamId: Int) {
        val a = api ?: return
        movieInfo = null
        movieInfoId = streamId
        movieInfoLoading = true
        movieInfoJob?.cancel()
        movieInfoJob = viewModelScope.launch {
            movieInfo = TitleInfo.ofMovie(attempt { a.getVodInfo(profileUsername, profilePassword, streamId) })
            movieInfoLoading = false
        }
    }

    fun loadSeriesInfo(seriesId: Int) {
        val a = api ?: return
        seriesInfo = null
        seriesInfoLoading = true
        seriesInfoJob?.cancel()
        seriesInfoJob = viewModelScope.launch {
            seriesInfo = attempt { a.getSeriesInfo(profileUsername, profilePassword, seriesId) }
            seriesInfoLoading = false
        }
    }

    // ---- Groups: search, visibility and countries (operate on GROUP names) ----

    private val codeRegex = Regex("^[^A-Za-z0-9]*([A-Za-z]{2,3})\\s*[|:\\-–—•]")

    // Only real two-letter country or language codes count ("NL", "UK", "EN"); other
    // prefixes in front of group names are not a country. "TV" and "SD" are also
    // country codes, but in group names they nearly always mean television / quality.
    private val countryCodes = java.util.Locale.getISOCountries().toSet() + "UK"
    private val languageCodes = java.util.Locale.getISOLanguages().map { it.uppercase() }.toSet()

    /** "NL | Sport" -> "NL"; null when the name doesn't start with a country/language code. */
    fun extractCode(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val code = codeRegex.find(name.trim())?.groupValues?.get(1)?.uppercase() ?: return null
        if (code.length != 2 || code == "TV" || code == "SD") return null
        return code.takeIf { it in countryCodes || it in languageCodes }
    }

    /**
     * Groups of one type bundled per country code, largest first, with "other" (code null) last.
     * A code needs at least two groups to count as a country; the rest goes to "other".
     */
    fun countryGroups(type: String, categories: List<Category>): List<CountryGroup> {
        val byCode = categories.groupBy { extractCode(it.categoryName) }
        val (countries, rest) = byCode.entries.partition { it.key != null && it.value.size >= 2 }
        val result = countries
            .sortedWith(compareByDescending<Map.Entry<String?, List<Category>>> { it.value.size }.thenBy { it.key })
            .map { CountryGroup(it.key, it.value, visibleCount(type, it.value)) }
            .toMutableList()
        val other = rest.flatMap { it.value }
        if (other.isNotEmpty()) result += CountryGroup(null, other, visibleCount(type, other))
        return result
    }

    private fun visibleCount(type: String, categories: List<Category>) =
        categories.count { !hiddenGroups.contains("$type:${it.categoryId}") }

    /** Whole country on or off: fully visible -> hide all, otherwise -> show all. */
    fun toggleCountry(type: String, country: CountryGroup) {
        setAllGroupsHidden(type, country.categories, hidden = country.allVisible)
    }

    /** Visible groups matching [query]. Content search still happens inside a group. */
    fun filterLiveCategories(query: String): List<Category> = visibleGroups("live", liveCategories, query)
    fun filterVodCategories(query: String): List<Category> = visibleGroups("vod", vodCategories, query)
    fun filterSeriesCategories(query: String): List<Category> = visibleGroups("series", seriesCategories, query)

    private fun visibleGroups(type: String, categories: List<Category>, query: String): List<Category> =
        categories.filter {
            !hiddenGroups.contains("$type:${it.categoryId}") &&
                (query.isBlank() || it.categoryName.contains(query, ignoreCase = true))
        }

    fun setAllGroupsHidden(type: String, categories: List<Category>, hidden: Boolean) {
        val next = hiddenGroups.toMutableSet()
        categories.forEach { cat ->
            val key = "$type:${cat.categoryId}"
            if (hidden) next.add(key) else next.remove(key)
        }
        hiddenGroups = next
        store.setHiddenGroups(next)
        if (!hidden) loadAll() // fetch groups that are now visible but were never loaded
    }


    // ---- Stream URL builders ----

    private val base get() = store.activeProfile()?.baseUrl?.trimEnd('/') ?: ""
    private val profileUsername get() = store.activeProfile()?.username ?: ""
    private val profilePassword get() = store.activeProfile()?.password ?: ""

    /** The demo channels are short films: they start over instead of stopping. */
    val liveRepeatMode get() = if (isDemo) androidx.media3.common.Player.REPEAT_MODE_ONE else androidx.media3.common.Player.REPEAT_MODE_OFF

    private val isDemo get() = app.parabol.data.DemoServer.isDemo(base)
    private val isM3u get() = store.activeProfile()?.isM3u == true

    fun liveUrl(streamId: Int): String {
        if (isDemo) return app.parabol.data.DemoServer.liveUrl(streamId)
        if (isM3u) return liveStreams.firstOrNull { it.streamId == streamId }?.directSource.orEmpty()
        val ext = if (store.useHls) "m3u8" else "ts"
        return "$base/live/$profileUsername/$profilePassword/$streamId.$ext"
    }

    fun movieUrl(streamId: Int, containerExtension: String?): String {
        if (isDemo) return app.parabol.data.DemoServer.movieUrl(streamId)
        if (isM3u) return vodStreams.firstOrNull { it.streamId == streamId }?.directSource.orEmpty()
        val ext = containerExtension?.takeIf { it.isNotBlank() } ?: "mp4"
        return "$base/movie/$profileUsername/$profilePassword/$streamId.$ext"
    }

    fun episodeUrl(episodeId: String, containerExtension: String?): String {
        if (isDemo) return app.parabol.data.DemoServer.episodeUrl(episodeId)
        if (isM3u) return seriesInfo?.episodes.orEmpty().values.flatten()
            .firstOrNull { it.id == episodeId }?.directSource.orEmpty()
        val ext = containerExtension?.takeIf { it.isNotBlank() } ?: "mp4"
        return "$base/series/$profileUsername/$profilePassword/$episodeId.$ext"
    }

    /**
     * Server-side catch-up ("watch back") URL for a past programme.
     *
     * The timeshift start time must be in the SERVER's local time. The guide's `start`
     * field ("yyyy-MM-dd HH:mm:ss") is already in server time, so it is used as-is;
     * the previous version converted the epoch timestamp to UTC, which starts playback
     * hours off on any server not running in UTC. The epoch is only a fallback.
     * Timeshift is requested as .ts: many panels don't serve timeshift over HLS.
     */
    fun catchupUrl(streamId: Int, serverStart: String?, startEpochSeconds: Long, durationMinutes: Int): String {
        if (isDemo || isM3u) return liveUrl(streamId)
        val match = serverStart?.let {
            Regex("(\\d{4}-\\d{2}-\\d{2})[ T](\\d{2}):(\\d{2})").find(it)
        }
        val startStr = if (match != null) {
            val (date, hour, minute) = match.destructured
            if (epgOffsetHours == 0) {
                "$date:$hour-$minute"
            } else {
                // Shift the server-local start by the same correction the guide shows.
                val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
                val shifted = (fmt.parse("$date $hour:$minute")?.time ?: 0L) + epgOffsetHours * 3_600_000L
                val out = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.US)
                out.timeZone = java.util.TimeZone.getTimeZone("UTC")
                out.format(java.util.Date(shifted))
            }
        } else {
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", java.util.Locale.US)
            sdf.timeZone = java.util.TimeZone.getTimeZone("UTC")
            sdf.format(java.util.Date(startEpochSeconds * 1000))
        }
        return "$base/timeshift/$profileUsername/$profilePassword/$durationMinutes/$startStr/$streamId.ts"
    }

}
