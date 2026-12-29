package app.parabol

import app.parabol.data.DemoServer
import app.parabol.data.MediaQuality
import app.parabol.data.SeriesInfoResponse
import app.parabol.data.TitleInfo
import com.google.gson.Gson
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleInfoTest {
    private fun movie(json: String) = TitleInfo.ofMovie(JsonParser.parseString(json))

    @Test fun readsEverythingAProviderCanGive() {
        val info = movie("""{"info":{"plot":"Story","genre":"Drama","releasedate":"2024-03-01","rating":"7,8","duration":"01:45:20",
            "cast":"A, B","director":"C","backdrop_path":["https://img.example/b.jpg"],"movie_image":"https://img.example/p.jpg",
            "video":{"codec_name":"hevc","width":3840,"height":1608,"color_transfer":"smpte2084"},
            "audio":{"codec_name":"eac3","channels":6}},"movie_data":{}}""")!!
        assertEquals("Story", info.plot)
        assertEquals("2024", info.year)
        assertEquals(105, info.minutes)
        assertEquals(7.8, info.score!!, 0.001)
        assertEquals("https://img.example/b.jpg", info.backdrop)
        assertEquals(listOf("4K", "HDR", "Dolby Digital Plus 5.1"), info.quality!!.labels)
    }

    @Test fun survivesEmptyAndOddAnswers() {
        assertNull(movie("""{"info":[],"movie_data":[]}"""))
        assertNull(movie("""[]"""))
        assertNull(TitleInfo.ofMovie(null))
        val info = movie("""{"info":{"plot":null,"genre":[],"rating":0,"duration":"","video":[],"audio":[],"backdrop_path":"","year":2019}}""")!!
        assertNull(info.plot); assertNull(info.genre); assertNull(info.score); assertNull(info.quality); assertNull(info.backdrop)
        assertEquals("2019", info.year)
    }

    @Test fun seriesWithMixedTypes() {
        val answer = Gson().fromJson("""{"info":{"name":"S","release_date":"2020-01-01","rating":8,"backdrop_path":[],"episode_run_time":"45"},
            "episodes":{"1":[{"id":"1","episode_num":1,"info":[]},{"id":"2","episode_num":2,"info":{"duration_secs":1500}}]}}""", SeriesInfoResponse::class.java)
        val info = TitleInfo.ofSeries(answer.info)!!
        assertEquals("2020", info.year); assertEquals(45, info.minutes); assertEquals(8.0, info.score!!, 0.0)
        val episodes = answer.episodes!!.getValue("1")
        assertNull(TitleInfo.of(episodes[0].info))
        assertEquals(25, TitleInfo.of(episodes[1].info)!!.minutes)
    }

    @Test fun episodePicturesAreAskedForSmall() {
        fun small(url: String) = TitleInfo(image = url).smallImage
        assertEquals("https://image.tmdb.org/t/p/w300/abc.jpg", small("https://image.tmdb.org/t/p/w600_and_h900_bestv2/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w300/abc.jpg", small("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("http://tv.example/images/abc.jpg", small("http://tv.example/images/abc.jpg"))
    }

    /** Even a very long series is read in an instant. */
    @Test fun longSeriesIsReadQuickly() {
        val episode = """{"movie_image":"https://image.tmdb.org/t/p/original/abc.jpg","plot":"${"Verhaal ".repeat(40)}","duration_secs":2700,"video":{"width":1920,"height":1080},"audio":{"codec_name":"ac3","channels":6}}"""
        val parsed = List(1000) { JsonParser.parseString(episode) }
        parsed.forEach { TitleInfo.of(it) } // warm up
        val start = System.nanoTime()
        parsed.forEach { TitleInfo.of(it) }
        val ms = (System.nanoTime() - start) / 1e6
        org.junit.Assert.assertTrue("$ms ms", ms < 500)
    }

    @Test fun qualityNames() {
        assertEquals("Full HD", MediaQuality(1920, 800).video)
        assertEquals("Full HD", MediaQuality(1440, 1080).video)
        assertEquals("HD", MediaQuality(1280, 720).video)
        assertEquals("SD", MediaQuality(720, 576).video)
        assertEquals("AAC stereo", MediaQuality(audioCodec = "audio/mp4a-latm", channels = 2).audio)
        assertEquals("MP2 stereo", MediaQuality(audioCodec = "audio/mpeg-L2", channels = 2).audio)
        assertEquals("DTS 5.1", MediaQuality(audioCodec = "audio/vnd.dts", channels = 6).audio)
        assertEquals("Dolby Atmos", MediaQuality(audioCodec = "audio/eac3-joc").audio)
        assertNull(MediaQuality().audio)
    }

    @Test fun demoMoviesHaveAPage() = DemoServer.vodStreams.forEach {
        assertEquals(listOf("SD", "AAC stereo"), TitleInfo.ofMovie(DemoServer.vodInfo(it.streamId))!!.quality!!.labels)
    }
}
