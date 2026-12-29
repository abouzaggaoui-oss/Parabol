package app.parabol

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import app.parabol.data.MediaQuality
import app.parabol.player.QualityProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** Reads a real film file, the way the page of a movie does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QualityProbeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun read(probe: QualityProbe, url: String, after: (Int) -> Unit = {}): MediaQuality? {
        var done = false
        var result: MediaQuality? = null
        MainScope().launch(Dispatchers.Main) { result = probe.read(app, url); done = true }
        for (i in 0 until 1000) {
            if (done) break
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10))
            after(i)
            Thread.sleep(5)
        }
        assertTrue("finished", done)
        return result
    }

    @Test fun readsPictureAndSoundOfAFilm() {
        val film = File("../docs/demo/sintel.mp4").canonicalFile
        assertEquals(listOf("SD", "AAC stereo"), read(QualityProbe(), "file://$film")!!.labels)
    }

    @Test fun aMissingFileGivesNothing() = assertNull(read(QualityProbe(), "file:///nothing.mp4"))

    @Test fun pressingPlayStopsReading() {
        val probe = QualityProbe()
        assertNull(read(probe, "file://" + File("../docs/demo/big-buck-bunny.mp4").canonicalFile) { if (it == 41) probe.stop() })
    }
}
