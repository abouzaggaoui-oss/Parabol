package app.parabol

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bars around a movie that doesn't fill the screen show what is behind the video. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerBackgroundTest {
    @Test fun behindTheVideoIsBlack() {
        PlayerQueue.items = listOf(PlayerQueue.Item("http://tv.invalid/movie/a/b/1.mkv", "Film"))
        PlayerQueue.startIndex = 0
        val controller = Robolectric.buildActivity(PlayerActivity::class.java).create()
        val activity = controller.get()
        assertEquals(Color.BLACK, (activity.window.decorView.background as ColorDrawable).color)
        val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        assertEquals(Color.BLACK, (root.background as ColorDrawable).color)
        controller.destroy()
    }
}
