package app.parabol

import android.os.Looper
import android.view.KeyEvent
import android.view.View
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

    /** Loads an episode; returns the intro as far as it was found, and how much was loaded by then. */
    private fun load(store: IntroStore, id: String, sound: FloatArray, skip: IntRange = IntRange.EMPTY): Triple<Double, Double, Double>? {
        val skipper = IntroSkipper(store) { it.run() }
        skipper.expect(mapOf("x" to IntroSkipper.Episode("p1-7", id)))
        var found: Triple<Double, Double, Double>? = null
        prints(sound) { i, p ->
            if (i / 10 in skip) return@prints
            skipper.onPrint("x", i, p)
            if (found == null) {
                val inside = (0..i + 1000).firstOrNull { skipper.position("x", it * 100L) != null }
                if (inside != null) found = Triple(inside / 10.0, skipper.position("x", inside * 100L)!! / 1000.0, i / 10.0)
            }
        }
        skipper.keep()
        return found
    }

    @Test fun knowsTheIntroDuringTheSecondEpisode() {
        val store = IntroStore(folder.root)
        val intro = sound(40.0, 1)
        assertNull(load(store, "1", episode(5.0, intro, 10)))
        val second = load(store, "2", episode(60.0, intro, 20))!!
        assertEquals(60.0, second.first, 1.0)
        assertEquals(100.0, second.second, 0.7)
        assertTrue("before the last sound of the intro is played, as that is loaded ahead: $second", second.third < 110)
        val third = load(store, "3", episode(70.25, intro, 30))!!
        assertEquals(70.25, third.first, 1.0)
        assertEquals(110.25, third.second, 0.7)
        assertTrue("now right at the start: $third", third.third in 73.0..76.5)
        // A new intro in the next season is learned as well, and the old one stays.
        val other = sound(25.0, 2)
        assertNull(load(store, "4", episode(10.0, other, 40)))
        assertEquals(55.0, load(store, "5", episode(30.0, other, 50))!!.second, 0.7)
        assertNotNull(load(store, "6", episode(20.0, intro, 60)))
        store.deleteAccount("p1")
        assertEquals(0, folder.root.listFiles()!!.size)
    }

    /** As reported: four minutes of recap, and the intro only after five minutes. */
    @Test fun afterALongRecap() {
        val store = IntroStore(folder.root)
        val intro = sound(60.0, 1)
        assertNull(load(store, "1", episode(20.0, intro, 10)))
        val second = load(store, "2", episode(300.0, intro, 20), skip = 30..200)!! // jumped through the recap
        assertEquals(300.0, second.first, 1.0)
        assertEquals(360.0, second.second, 0.7)
        assertEquals(375.0, load(store, "3", episode(315.0, intro, 30))!!.second, 0.7)
    }

    @Test fun noButtonForOtherThings() {
        val skipper = IntroSkipper(IntroStore(folder.root)) { it.run() }
        skipper.onPrint("film", 1, 5)
        assertEquals(false, skipper.knows("film"))
        assertNull(skipper.position("film", 1000))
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
        skipper as IntroSkipper
        val url = PlayerQueue.items[0].url
        assertTrue(skipper.knows(url))
        skipper.onPrint(url, 0, 5)
        val heard = (skipper.javaClass.getDeclaredField("heard").apply { isAccessible = true }.get(skipper) as Map<*, *>)[url]!!
        heard.javaClass.getDeclaredField("intro").apply { isAccessible = true }.set(heard, 0L..40_000L)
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

        // Reported: after an arrow the controls were open and OK paused instead of skipping.
        val player = view.player!!
        fun key(code: Int) { listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { activity.dispatchKeyEvent(KeyEvent(it, code)) }; idle() }
        for (arrow in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)) {
            player.seekTo(5_000)
            view.hideController()
            idle()
            assertTrue(button.isFocused)
            key(arrow)
            assertTrue(view.isControllerFullyVisible)
            assertTrue("still selected with the controls open", button.isFocused)
            activity.window.decorView.captureRoboImage("build/tvscale/player-intro-controls.png")
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(40_000L, player.currentPosition)
            assertTrue("not paused", player.playWhenReady)
        }

        // The controls themselves can still be reached, and the button again from there.
        player.seekTo(5_000)
        idle()
        key(KeyEvent.KEYCODE_DPAD_UP)
        var focus: View = button.focusSearch(View.FOCUS_LEFT)
        assertTrue(focus !== button && focus.requestFocus())
        idle()
        assertFalse(button.isFocused)
        repeat(4) { if (focus !== button) focus = focus.focusSearch(View.FOCUS_RIGHT) ?: focus }
        assertTrue(focus === button)

        // And by touch, with the controls open or not.
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
        for (controls in listOf(false, true)) {
            player.seekTo(5_000)
            if (controls) view.showController() else view.hideController()
            idle()
            val at = IntArray(2).also { button.getLocationInWindow(it) }
            val now = android.os.SystemClock.uptimeMillis()
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
                activity.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 50, action, at[0] + button.width / 2f, at[1] + button.height / 2f, 0))
            }
            idle()
            assertEquals(40_000L, player.currentPosition)
        }
        controller.pause().stop().destroy()
    }
}
