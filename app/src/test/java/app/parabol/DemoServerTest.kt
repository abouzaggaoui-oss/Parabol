package app.parabol

import app.parabol.data.DemoServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DemoServerTest {
    /** The app plays the demo from docs/demo, so everything it links to has to be there. */
    @Test fun everyDemoVideoIsInTheRepository() {
        val urls = DemoServer.liveStreams.map { DemoServer.liveUrl(it.streamId) } +
            DemoServer.vodStreams.map { DemoServer.movieUrl(it.streamId) } +
            DemoServer.seriesInfo(2001).episodes!!.values.flatten().map { DemoServer.episodeUrl(it.id) }
        assertEquals(9, urls.size)
        urls.forEach { assertTrue(it, File("../docs/demo", it.substringAfterLast('/')).length() > 1_000_000) }
    }
}
