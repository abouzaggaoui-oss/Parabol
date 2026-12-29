package app.parabol.player

import android.app.AlertDialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.parabol.R
import kotlin.math.abs

/** How a movie is fitted on the screen. */
@OptIn(UnstableApi::class)
enum class PictureSize(val label: Int, val resizeMode: Int, val ratio: Float? = null, val scale: Float = 1f) {
    ORIGINAL(R.string.picture_original, AspectRatioFrameLayout.RESIZE_MODE_FIT),
    /** Fills the screen; the edges of the picture fall off. */
    FILL(R.string.picture_fill, AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    /** For movies with bars in the picture itself, where [FILL] makes no difference: just enough for 2.35:1. */
    ZOOM(R.string.picture_zoom, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, scale = 1.33f),
    STRETCH(R.string.picture_stretch, AspectRatioFrameLayout.RESIZE_MODE_FILL),
    WIDE(R.string.picture_16_9, AspectRatioFrameLayout.RESIZE_MODE_FIT, 16f / 9f),
    CLASSIC(R.string.picture_4_3, AspectRatioFrameLayout.RESIZE_MODE_FIT, 4f / 3f);

    companion object {
        fun of(name: String?) = values().firstOrNull { it.name == name } ?: ORIGINAL

        /** On a 16:9 screen, 16:9 is the same as stretching. */
        fun choices(screenRatio: Float) = values().filter { it != WIDE || abs(screenRatio - 16f / 9f) > 0.02f }
    }
}

/** The player's view with a button to choose the [PictureSize], next to subtitles and settings. */
@OptIn(UnstableApi::class)
class MoviePlayerView(context: Context) : PlayerView(context) {
    private val frame: AspectRatioFrameLayout = findViewById(androidx.media3.ui.R.id.exo_content_frame)
    // The base class reports a ratio while it is still being built, when this is not set yet.
    private var size: PictureSize? = null
    private var videoRatio = 0f

    var pictureSize: PictureSize
        get() = size ?: PictureSize.ORIGINAL
        set(value) {
            size = value
            resizeMode = value.resizeMode
            frame.scaleX = value.scale
            frame.scaleY = value.scale
            onContentAspectRatioChanged(frame, videoRatio)
            // Subtitles belong to the picture, but must not fall off the screen with its edges.
            val home: ViewGroup = if (value == PictureSize.ORIGINAL) frame else overlayFrameLayout ?: frame
            subtitleView?.let { text ->
                if (text.parent != home) {
                    (text.parent as ViewGroup).removeView(text)
                    home.addView(text)
                }
            }
        }

    override fun onContentAspectRatioChanged(contentFrame: AspectRatioFrameLayout?, aspectRatio: Float) {
        videoRatio = aspectRatio
        super.onContentAspectRatioChanged(contentFrame, size?.ratio ?: aspectRatio)
    }

    /** Adds the button; [onChosen] is there to remember the choice. */
    fun addPictureButton(onChosen: (PictureSize) -> Unit) {
        val bar = findViewById<ViewGroup>(androidx.media3.ui.R.id.exo_basic_controls) ?: return
        val button = LayoutInflater.from(context).inflate(R.layout.player_picture_button, bar, false) as ImageButton
        button.id = R.id.picture_button
        button.setOnClickListener { choose(button, onChosen) }
        bar.addView(button, bar.indexOfChild(findViewById(androidx.media3.ui.R.id.exo_settings)).coerceAtLeast(0))
    }

    private fun choose(button: View, onChosen: (PictureSize) -> Unit) {
        val choices = PictureSize.choices(if (height > 0) width.toFloat() / height else 0f)
        AlertDialog.Builder(context)
            .setTitle(R.string.picture_title)
            .setSingleChoiceItems(choices.map { context.getString(it.label) }.toTypedArray(), choices.indexOf(pictureSize)) { dialog, index ->
                pictureSize = choices[index]
                onChosen(choices[index])
                dialog.dismiss()
            }
            .setOnDismissListener {
                showController()
                button.requestFocus()
            }
            .show()
    }
}
