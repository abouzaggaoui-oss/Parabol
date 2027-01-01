package app.parabol

import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import app.parabol.data.Watching
import app.parabol.player.IntroMatch
import app.parabol.player.IntroSkipper
import app.parabol.player.IntroStore
import app.parabol.player.MoviePlayerView
import app.parabol.player.SoundPrinter
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class IntroTest {
    @get:Rule val folder = TemporaryFolder()
    private val rate = 16_000

    /** Chords that change a few times per second, with noise. */
    private fun sound(seconds: Double, seed: Long): FloatArray {
        val r = Random(seed)
        val out = FloatArray((seconds * rate).toInt())
        var i = 0
        while (i < out.size) {
            val tones = List(4) { 200 + r.nextDouble() * 2800 to r.nextDouble() * 0.2 }
            val length = (rate * (0.1 + r.nextDouble() * 0.4)).toInt()
            for (k in i until minOf(out.size, i + length)) {
                out[k] = (tones.sumOf { (f, a) -> a * sin(2 * PI * f * k / rate) } + r.nextGaussian() * 0.01).toFloat()
            }
            i += length
        }
        return out
    }

    private fun episode(before: Double, intro: FloatArray, seed: Long): FloatArray {
        val noise = Random(seed + 99)
        return sound(before, seed) + FloatArray(intro.size) { (intro[it] * 0.8f + noise.nextGaussian() * 0.01).toFloat() } + sound(100.0, seed + 1)
    }

    private fun prints(sound: FloatArray, onPrint: (Int, Int) -> Unit) {
        val printer = SoundPrinter(onPrint)
        for (i in sound.indices step 1024) {
            printer.add(sound.copyOfRange(i, minOf(sound.size, i + 1024)), rate, i * 1_000_000L / rate)
        }
    }
    private fun prints(sound: FloatArray) = IntArray(sound.size * 10 / rate + 2).also { a -> prints(sound) { i, p -> a[i] = p } }

    @Test fun findsWhatTwoEpisodesShare() {
        val intro = sound(30.0, 1)
        val a = prints(episode(20.0, intro, 10))
        val b = prints(episode(65.37, intro, 20))
        val found = IntroMatch.common(a, b)!!
        assertEquals(65.4, found.first / 10.0, 1.0)
        assertEquals(95.4, found.last / 10.0, 0.6)
        assertNull("nothing in common", IntroMatch.common(a, prints(sound(150.0, 30))))
        assertNull("a short jingle", IntroMatch.common(prints(episode(20.0, sound(6.0, 1), 10)), prints(episode(40.0, sound(6.0, 1), 20))))
        assertNull("the same episode", IntroMatch.common(prints(sound(200.0, 40)), prints(sound(200.0, 40))))
    }

    @Test fun learnsNothingFromHalfAnIntro() {
        val intro = sound(40.0, 1)
        val whole = prints(episode(20.0, intro, 10))
        val other = prints(episode(30.0, intro, 20))
        assertNotNull(IntroMatch.common(whole, other))
        assertNull("stopped halfway", IntroMatch.common(whole.copyOf(450), other))
        val jumped = whole.copyOf().also { it.fill(0, 400, 550) }
        assertNull("jumped ahead", IntroMatch.common(jumped, other))
        assertNull(IntroMatch.common(other, jumped))
    }

    /** Watches an episode; returns when the button showed and where it went. */
    private fun watch(skipper: IntroSkipper, id: String, sound: FloatArray): Triple<Double, Double, Long>? {
        skipper.start("p1-7", id)
        var first = -1.0; var last = 0.0; var to = 0L
        prints(sound) { i, p ->
            skipper.onPrint(i, p)
            if (i % 3 == 0) skipper.position(i * 100L)?.let { to = it; last = i / 10.0; if (first < 0) first = last }
        }
        skipper.stop()
        return if (first < 0) null else Triple(first, last, to)
    }

    @Test fun offersToSkipFromTheThirdEpisode() {
        val store = IntroStore(folder.root)
        fun skipper() = IntroSkipper(store, { it() }) { it() }
        val intro = sound(40.0, 1)
        assertNull(watch(skipper(), "1", episode(5.0, intro, 10)))
        val second = watch(skipper(), "2", episode(0.0, intro, 20))
        assertTrue("only known afterwards: $second", second == null)
        val third = watch(skipper(), "3", episode(70.25, intro, 30))
        assertNotNull(third)
        assertTrue("soon after it starts: $third", third!!.first in 73.0..76.5)
        assertTrue("until just before it ends: $third", third.second in 106.0..109.0)
        assertTrue("just after the intro: $third", abs(third.third - 110_250) < 700)
        assertNull("another series", IntroSkipper(store, { it() }) { it() }.let { it.start("p1-8", "3"); it.position(80_000) })
        // A new intro in the next season is learned as well.
        val other = sound(25.0, 2)
        assertNull(watch(skipper(), "4", episode(10.0, other, 40)))
        watch(skipper(), "5", episode(30.0, other, 50))
        assertNotNull(watch(skipper(), "6", episode(20.0, other, 60)))
        assertNotNull("the old one is still known", watch(skipper(), "7", episode(20.0, intro, 70)))
        store.deleteAccount("p1")
        assertEquals(0, folder.root.listFiles()!!.size)
    }

    @Test fun noButtonForMovies() {
        val skipper = IntroSkipper(IntroStore(folder.root), { it() }) { it() }
        skipper.start(null, null)
        assertEquals(false, skipper.listensAt(0))
        assertNull(skipper.position(1000))
    }
}

/** The button in the player, with the remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "nl-w960dp-h540dp-land-television-xhdpi")
class IntroButtonTest {
    private fun idle(ms: Long = 400) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun okSkipsWhileTheControlsAreHidden() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false) // a remote
        PlayerQueue.items = listOf(
            PlayerQueue.Item("http://tv.invalid/series/a/b/1.mkv", "Aflevering 3", Watching("series:7", "Dossier Delta", episodeId = "3"))
        )
        PlayerQueue.startIndex = 0
        val controller = Robolectric.buildActivity(PlayerActivity::class.java).setup()
        val activity = controller.get()
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        val view = root.getChildAt(0) as MoviePlayerView
        val button = root.getChildAt(root.childCount - 1)
        idle()
        assertFalse(button.isShown)

        // As if the intro of this episode was recognised from 0:00 to 0:40.
        val skipper = PlayerActivity::class.java.getDeclaredMethod("getIntros").apply { isAccessible = true }.invoke(activity)
        val episode = skipper.javaClass.getDeclaredField("episode").apply { isAccessible = true }.get(skipper)
        episode.javaClass.getDeclaredField("intro").apply { isAccessible = true }.set(episode, 0L..40_000L)
        episode.javaClass.getDeclaredField("known").apply { isAccessible = true }.set(episode, IntroStore.Series())
        view.hideController()
        idle()
        assertTrue(button.isShown)
        activity.window.decorView.captureRoboImage("build/tvscale/player-intro.png")

        fun ok(action: Int) = activity.dispatchKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_DPAD_CENTER))
        ok(KeyEvent.ACTION_DOWN); ok(KeyEvent.ACTION_UP)
        idle()
        assertEquals(40_000L, view.player!!.currentPosition)
        assertFalse(button.isShown)
        assertFalse("OK must not open the controls as well", view.isControllerFullyVisible)
        ok(KeyEvent.ACTION_DOWN); ok(KeyEvent.ACTION_UP)
        idle()
        assertTrue("afterwards OK is for the controls again", view.isControllerFullyVisible)
        controller.pause().stop().destroy()
    }
}
