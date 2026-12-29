package app.parabol.data

import android.util.Base64
import com.google.gson.JsonObject

/**
 * Built-in demo account, so anyone (including app reviewers) can try Parabol without
 * a subscription: server "demo", username "demo", password "demo".
 *
 * All content is fictional, except the videos: the open movies of the Blender
 * Foundation (CC BY), as excerpts in docs/demo of Parabol's own repository. The link names a
 * fixed version, so it keeps working when that folder changes later.
 */
object DemoServer {

    const val USERNAME = "demo"
    const val PASSWORD = "demo"

    /** True for the demo server, whether typed as "demo", "http://demo" or "http://demo/". */
    fun isDemo(baseUrl: String?): Boolean {
        val host = (baseUrl ?: return false).trim().lowercase()
            .removePrefix("http://").removePrefix("https://")
            .substringBefore('/').substringBefore(':')
        return host == "demo"
    }

    private const val SAMPLES = "https://raw.githubusercontent.com/abouzaggaoui-oss/Parabol/3d776287e3223febb079eec1bf576b384bffb69a/docs/demo/"

    /** A picture from each film, for the episodes; also a fixed version. */
    private const val PICTURES = "https://raw.githubusercontent.com/abouzaggaoui-oss/Parabol/9eb92f482ebc0f626cf141d54c33dc875799a516/docs/demo/"

    private data class Film(val id: Int, val title: String, val file: String, val year: Int, val height: Int, val plot: String)

    private val films = listOf(
        Film(1001, "Big Buck Bunny", "big-buck-bunny.mp4", 2008, 480,
            "Een groot, goedmoedig konijn geniet van een mooie dag, tot drie knaagdieren het bos onveilig maken. Dan bedenkt het konijn een plan."),
        Film(1002, "Elephants Dream", "elephants-dream.mp4", 2006, 480,
            "Proog leidt de jonge Emo rond in een eindeloze machine. Maar zien ze allebei wel dezelfde wereld?"),
        Film(1003, "Sintel", "sintel.mp4", 2010, 362,
            "De jonge Sintel verzorgt een gewond draakje. Als het wordt ontvoerd, begint een lange zoektocht."),
    )

    private data class Channel(val id: Int, val name: String, val film: Film, val shows: List<String>)

    private val channels = listOf(
        Channel(1, "Parabol Demo 1", films[0], listOf("Ochtendfilm", "Korte animaties", "Achter de schermen")),
        Channel(2, "Parabol Demo 2", films[1], listOf("Middagfilm", "Kunst en techniek", "Studiogesprek")),
        Channel(3, "Parabol Demo 3", films[2], listOf("Avondfilm", "Maak je eigen animatie", "Filmpraat")),
    )

    fun liveUrl(streamId: Int): String =
        SAMPLES + (channels.firstOrNull { it.id == streamId }?.film ?: films[0]).file

    fun movieUrl(streamId: Int): String =
        SAMPLES + (films.firstOrNull { it.id == streamId } ?: films[0]).file

    fun episodeUrl(episodeId: String): String =
        movieUrl((episodeId.toIntOrNull() ?: 0) - 2000)

    // ---- Fake server responses ----

    fun login(username: String, password: String): LoginResponse {
        val ok = username.trim() == USERNAME && password.trim() == PASSWORD
        return LoginResponse(
            userInfo = UserInfo(
                username = username,
                status = if (ok) "Active" else "Disabled",
                auth = if (ok) 1 else 0
            ),
            serverInfo = ServerInfo(url = "demo")
        )
    }

    val liveCategories = listOf(Category("1", "Demo"))
    val vodCategories = listOf(Category("11", "Open films (Blender Foundation, CC BY)"))
    val seriesCategories = listOf(Category("21", "Demo-series"))

    val liveStreams get() = channels.mapIndexed { i, c ->
        LiveStream(num = i + 1, name = c.name, streamId = c.id, categoryId = "1", tvArchive = 0)
    }

    val vodStreams get() = films.map {
        VodStream(name = it.title, streamId = it.id, categoryId = "11", containerExtension = "mp4", added = 1_790_000_000L + it.id)
    }

    val series get() = listOf(
        SeriesStream(
            name = "Open films", seriesId = 2001, categoryId = "21",
            plot = "De open films van de Blender Foundation als demo-serie (CC BY)."
        )
    )

    private fun info(film: Film) = JsonObject().apply {
        addProperty("plot", film.plot)
        addProperty("genre", "Animatie")
        addProperty("releasedate", "${film.year}")
        addProperty("duration_secs", 300)
        addProperty("movie_image", PICTURES + film.file.replace(".mp4", ".jpg"))
        add("video", JsonObject().apply { addProperty("width", 854); addProperty("height", film.height) })
        add("audio", JsonObject().apply { addProperty("codec_name", "aac"); addProperty("channels", 2) })
    }

    fun vodInfo(streamId: Int) = JsonObject().apply {
        films.firstOrNull { it.id == streamId }?.let { add("info", info(it)) }
    }

    fun seriesInfo(seriesId: Int): SeriesInfoResponse = SeriesInfoResponse(
        info = SeriesInfoDetail(name = "Open films", plot = "Demo-serie met de open films van de Blender Foundation (CC BY)."),
        episodes = mapOf("1" to films.mapIndexed { i, f ->
            Episode(id = "${f.id + 2000}", title = f.title, containerExtension = "mp4", episodeNum = i + 1, season = 1, info = info(f))
        })
    )

    /** A guide with 30-minute programmes from 3 hours ago to 9 hours ahead. */
    fun epg(streamId: Int, limit: Int? = null): EpgResponse {
        val channel = channels.firstOrNull { it.id == streamId } ?: return EpgResponse(emptyList())
        val slot = 30 * 60L
        val now = System.currentTimeMillis() / 1000
        val first = (now / slot) * slot - 6 * slot
        val all = (0 until 24).map { i ->
            val start = first + i * slot
            val title = if (i % 3 == 0) channel.film.title else channel.shows[i % channel.shows.size]
            val description = if (i % 3 == 0)
                "Open film van de Blender Foundation (CC BY). Voorbeeldprogramma in de demo van Parabol."
            else "Verzonnen programma in de demo van Parabol."
            EpgListing(
                id = "$streamId-$i",
                titleB64 = b64(title),
                descriptionB64 = b64(description),
                start = null,
                end = null,
                startTimestamp = start.toString(),
                stopTimestamp = (start + slot).toString()
            )
        }
        val listings = if (limit != null) all.filter { it.stopTimestamp!!.toLong() > now }.take(limit) else all
        return EpgResponse(listings)
    }

    private fun b64(s: String) = Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
}

/** [XtreamApi] answered entirely from [DemoServer], without any network calls. */
class DemoXtreamApi : XtreamApi {
    companion object {
        /** Number of channel/movie/series list requests (tests check that stored content is reused). */
        @Volatile var listRequests = 0
    }

    override suspend fun login(username: String, password: String) = DemoServer.login(username, password)
    override suspend fun getLiveCategories(username: String, password: String, action: String) = DemoServer.liveCategories
    override suspend fun getVodCategories(username: String, password: String, action: String) = DemoServer.vodCategories
    override suspend fun getSeriesCategories(username: String, password: String, action: String) = DemoServer.seriesCategories
    override suspend fun getLiveStreams(username: String, password: String, action: String, categoryId: String?): List<LiveStream> {
        listRequests++
        return DemoServer.liveStreams.filter { categoryId == null || it.categoryId == categoryId }
    }
    override suspend fun getVodStreams(username: String, password: String, action: String, categoryId: String?): List<VodStream> {
        listRequests++
        return DemoServer.vodStreams.filter { categoryId == null || it.categoryId == categoryId }
    }
    override suspend fun getSeries(username: String, password: String, action: String, categoryId: String?): List<SeriesStream> {
        listRequests++
        return DemoServer.series.filter { categoryId == null || it.categoryId == categoryId }
    }
    override suspend fun getVodInfo(username: String, password: String, streamId: Int, action: String) =
        DemoServer.vodInfo(streamId)
    override suspend fun getSeriesInfo(username: String, password: String, seriesId: Int, action: String) =
        DemoServer.seriesInfo(seriesId)
    override suspend fun getShortEpg(username: String, password: String, streamId: Int, limit: Int, action: String) =
        DemoServer.epg(streamId, limit)
    override suspend fun getFullEpg(username: String, password: String, streamId: Int, action: String) =
        DemoServer.epg(streamId)
}
