package app.parabol

import android.view.View
import android.view.ViewGroup
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.makeMeasureSpec
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.SubtitleView
import app.parabol.player.MoviePlayerView
import app.parabol.player.PictureSize
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "nl-w960dp-h540dp-land-television-xhdpi")
class PictureSizeTest {
    private fun MoviePlayerView.lay(w: Int = 1920, h: Int = 1080) {
        measure(makeMeasureSpec(w, EXACTLY), makeMeasureSpec(h, EXACTLY)); layout(0, 0, w, h)
    }

    @Test fun everySizeAndTheButton() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false) // a remote
        PlayerQueue.items = listOf(PlayerQueue.Item("http://tv.invalid/movie/a/b/1.mkv", "Stad van Glas"))
        PlayerQueue.startIndex = 0
        val controller = Robolectric.buildActivity(PlayerActivity::class.java).setup()
        val activity = controller.get()
        val view = (activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup).getChildAt(0) as MoviePlayerView
        val frame = view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
        val text = view.findViewById<SubtitleView>(androidx.media3.ui.R.id.exo_subtitles)
        val report = view.javaClass.getDeclaredMethod("onContentAspectRatioChanged", AspectRatioFrameLayout::class.java, Float::class.java).apply { isAccessible = true }
        fun size(s: PictureSize, ratio: Float): Pair<Int, Int> {
            view.pictureSize = s; report.invoke(view, frame, ratio); view.lay()
            return frame.width to frame.height
        }
        assertEquals(1920 to 768, size(PictureSize.ORIGINAL, 2.5f))
        assertEquals(frame, text.parent)
        assertEquals(2700 to 1080, size(PictureSize.FILL, 2.5f))
        assertEquals("subtitles stay on the screen", 1920, text.width)
        assertEquals(1440, size(PictureSize.FILL, 4f / 3f).second)
        assertEquals(1080, text.height)
        assertEquals(1920 to 1080, size(PictureSize.STRETCH, 2.5f))
        assertEquals(1440 to 1080, size(PictureSize.CLASSIC, 2.5f))
        assertEquals(1920 to 1080, size(PictureSize.ZOOM, 16f / 9f))
        assertEquals(1.33f, frame.scaleX)
        assertEquals(1920 to 768, size(PictureSize.ORIGINAL, 2.5f))
        assertEquals(1f, frame.scaleX)
        assertEquals(frame, text.parent)

        // The button stands between subtitles and settings and can be reached with the remote.
        view.showController()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val button = view.findViewById<View>(R.id.picture_button)
        val bar = button.parent as ViewGroup
        assertEquals(bar.indexOfChild(view.findViewById(androidx.media3.ui.R.id.exo_settings)) - 1, bar.indexOfChild(button))
        assertTrue(button.isShown)
        assertTrue(button.requestFocus())
        assertNotNull(button.focusSearch(View.FOCUS_RIGHT))
        assertEquals(androidx.media3.ui.R.id.exo_settings, button.focusSearch(View.FOCUS_RIGHT).id)
        activity.window.decorView.captureRoboImage("build/tvscale/player-tv.png")
        button.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        assertEquals(5, dialog.listView.adapter.count)
        val menu = dialog.window!!.decorView
        val picture = android.graphics.Bitmap.createBitmap(menu.width, menu.height, android.graphics.Bitmap.Config.ARGB_8888)
        menu.draw(android.graphics.Canvas(picture))
        java.io.File("build/tvscale/player-size.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        dialog.listView.performItemClick(dialog.listView.getChildAt(1), 1, 1)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertFalse(dialog.isShowing)
        assertEquals(PictureSize.FILL, view.pictureSize)
        assertEquals("remembered", "FILL", app.parabol.data.Store(activity).pictureSize)
        controller.pause().stop().destroy()
    }

    @Test fun choices() {
        assertFalse(PictureSize.WIDE in PictureSize.choices(16f / 9f))
        assertTrue(PictureSize.WIDE in PictureSize.choices(20f / 9f))
        assertEquals(PictureSize.ORIGINAL, PictureSize.of("something else"))
        assertEquals(PictureSize.ORIGINAL, PictureSize.of(null))
    }
}
