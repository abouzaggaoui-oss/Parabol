package app.parabol

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TimeBar
import app.parabol.data.ContinueWatching
import app.parabol.data.Store
import app.parabol.player.IntroSkipper
import app.parabol.player.IntroStore
import app.parabol.player.MoviePlayerView
import app.parabol.player.PictureSize
import app.parabol.player.PlaybackRetry
import app.parabol.player.PlayerFactory
import app.parabol.player.SoundTap
import app.parabol.player.SubtitleChoice
import app.parabol.player.streamQuality
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen player for movies, series episodes and catch-up programmes:
 * seek bar, title bar with picture and sound, resume-where-you-left-off, and episodes queued
 * as a playlist. Live TV is played inside the Live TV screen instead.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var titleView: TextView? = null
    private var introButton: TextView? = null
    /** Where "Skip intro" goes; null while the button is hidden. */
    private var afterIntro: Long? = null
    private val intros by lazy { IntroSkipper(IntroStore.of(this)) }
    private val retry = PlaybackRetry()

    private val store by lazy { Store(this) }
    private val positions by lazy { getSharedPreferences("parabol_positions", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val queue = PlayerQueue.items
        if (queue.isEmpty()) {
            finish()
            return
        }

        // Fullscreen, keep screen on
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        intros.expect(queue.mapNotNull { item ->
            val w = item.watching?.takeIf { it.isSeries }
            w?.episodeId?.let { item.url to IntroSkipper.Episode("${store.activeProfileId}-${w.id}", it) }
        }.toMap())
        val exo = PlayerFactory.create(this, SoundTap(intros::knows, intros::onPrint))
        player = exo
        val subtitles = SubtitleChoice.of(store.subtitles)
        subtitles.applyTo(exo)
        val startIndex = PlayerQueue.startIndex.coerceIn(queue.indices)

        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (PlayerFactory.recoverAudio(exo, error)) return
                val wait = retry.delayFor(
                    error.errorCode, exo.currentPosition,
                    (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                )
                if (wait != null) {
                    lifecycleScope.launch {
                        delay(wait)
                        // In the background nothing is loaded; onStart tries again.
                        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) prepareAgain()
                    }
                    return
                }
                Toast.makeText(
                    this@PlayerActivity,
                    PlayerFactory.describe(this@PlayerActivity, error),
                    Toast.LENGTH_LONG
                ).show()
            }

            /** Once per movie or episode, so a choice made while watching stays. */
            private var subtitlesChecked = false

            override fun onTracksChanged(tracks: Tracks) {
                if (subtitlesChecked || tracks.isEmpty) return
                subtitlesChecked = true
                subtitles.correct(exo, tracks)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                subtitlesChecked = false
                titleView?.text = mediaItem?.mediaMetadata?.title ?: ""
                intros.keep()
                updateIntro()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                // Moving to another episode: remember where the previous one stopped,
                // or forget it when it simply played to the end.
                if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) {
                    val finished = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
                    savePosition(oldPosition.mediaItemIndex, oldPosition.positionMs, finished)
                    PlayerQueue.items.getOrNull(newPosition.mediaItemIndex)?.watching?.let {
                        store.setWatching(ContinueWatching.movedTo(store.getWatching(), it))
                    }
                }
            }
        })

        // Bars around a wide movie are real black, not the dark blue of the menus.
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val view = MoviePlayerView(this)
        view.pictureSize = PictureSize.of(store.pictureSize)
        view.addPictureButton { store.pictureSize = it.name }
        view.player = exo
        view.setShowSubtitleButton(true) // built-in subtitle/audio track selection
        val hasQueue = queue.size > 1
        view.setShowNextButton(hasQueue)
        view.setShowPreviousButton(hasQueue)
        playerView = view
        root.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val mediaItems = queue.map { item ->
            MediaItem.Builder()
                .setUri(item.url)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
                .build()
        }
        // Resume where the user left off.
        val startPosition = if (PlayerQueue.fromStart) 0L
            else positions.getLong(resumeKey(queue[startIndex].url), C.TIME_UNSET)
        exo.setMediaItems(mediaItems, startIndex, startPosition)
        exo.prepare()
        exo.playWhenReady = true

        // Top bar: title, picture and sound, shown together with the player controls.
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#66000000"))
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        val title = TextView(this).apply {
            text = queue[startIndex].title
            setTextColor(Color.WHITE)
            textSize = 16f
            maxLines = 1
        }
        titleView = title
        topBar.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val quality = TextView(this).apply {
            setTextColor(Color.parseColor("#CCFFFFFF"))
            textSize = 14f
            val space = (16 * resources.displayMetrics.density).toInt()
            setPadding(space, 0, space, 0)
        }
        topBar.addView(quality)
        exo.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                quality.text = exo.streamQuality()?.labels.orEmpty().joinToString("  ·  ")
            }
        })
        root.addView(
            topBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        )
        view.setControllerVisibilityListener(
            PlayerView.ControllerVisibilityListener { visibility ->
                topBar.visibility = if (visibility == View.VISIBLE) View.VISIBLE else View.GONE
                // The controls take the focus when they open; while there is an intro, OK stays for skipping it.
                if (visibility == View.VISIBLE) introButton?.post { focusIntro() }
            }
        )

        introButton = TextView(this).apply {
            val dp = resources.displayMetrics.density
            setText(R.string.skip_intro)
            setTextColor(Color.parseColor("#14121C"))
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4F2EE")); cornerRadius = 28 * dp }
            setOnFocusChangeListener { _, focused ->
                (background as GradientDrawable).setColor(if (focused) ACCENT else Color.parseColor("#F4F2EE"))
            }
            setPadding((24 * dp).toInt(), (12 * dp).toInt(), (24 * dp).toInt(), (12 * dp).toInt())
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { skipIntro() }
            root.addView(
                this,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END
                ).apply { setMargins(0, 0, (48 * dp).toInt(), (120 * dp).toInt()) } // above the player's own buttons
            )
        }
        setContentView(root)
        lifecycleScope.launch {
            while (true) {
                updateIntro()
                delay(300)
            }
        }
    }

    private fun updateIntro() {
        val exo = player ?: return
        afterIntro = PlayerQueue.items.getOrNull(exo.currentMediaItemIndex)?.let { intros.position(it.url, exo.currentPosition) }
        val button = introButton ?: return
        val show = if (afterIntro != null) View.VISIBLE else View.GONE
        if (button.visibility == show) return
        val focused = button.isFocused
        button.visibility = show
        if (afterIntro != null) focusIntro() else if (focused) playerView?.requestFocus()
    }

    /** With a remote the button is selected right away; someone who is winding keeps the focus there. */
    private fun focusIntro() {
        val button = introButton ?: return
        if (button.visibility == View.VISIBLE && currentFocus !is TimeBar) button.requestFocus()
    }

    private fun skipIntro() {
        player?.seekTo(afterIntro ?: return)
        playerView?.hideController()
        updateIntro()
    }

    /**
     * OK on the remote skips the intro when the button is selected, or when nothing is as the controls
     * are hidden. The button isn't part of the player, so the arrows open the controls here.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val hidden = playerView?.isControllerFullyVisible == false
        val selected = introButton?.isFocused == true
        val down = event.action == KeyEvent.ACTION_DOWN
        if (event.keyCode in OK && (skipping || (afterIntro != null && (hidden || selected)))) {
            if (down && event.repeatCount == 0) {
                skipping = true
                skipIntro()
            }
            if (!down) skipping = false
            return true
        }
        if (selected && hidden && event.keyCode in ARROWS) {
            if (down) playerView?.showController()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
    /** OK is still held down. */
    private var skipping = false

    /** Stable key for resume positions that doesn't contain the account password. */
    private fun resumeKey(url: String): String {
        val parsed = Uri.parse(url)
        val segments = parsed.pathSegments
        return if (parsed.scheme?.startsWith("http") == true && segments.size >= 4) {
            // /movie/{user}/{pass}/{id}.{ext} -> "movie/{id}.{ext}"
            "${segments.first()}/${segments.last()}"
        } else {
            url
        }
    }

    private fun savePosition(index: Int, positionMs: Long, finished: Boolean = false) {
        val exo = player ?: return
        val url = PlayerQueue.items.getOrNull(index)?.url ?: return
        val key = resumeKey(url)
        val duration = if (index == exo.currentMediaItemIndex) exo.duration else C.TIME_UNSET
        val nearEnd = duration != C.TIME_UNSET && ContinueWatching.atEnd(positionMs, duration)
        if (finished || !ContinueWatching.started(positionMs) || nearEnd) {
            positions.edit().remove(key).apply() // barely started, or finished: start fresh next time
        } else {
            positions.edit().putLong(key, positionMs).apply()
        }
    }

    /** Playback stops here: keeps the "Continue watching" row on Home up to date. */
    private fun saveWatching() {
        val exo = player ?: return
        val index = exo.currentMediaItemIndex
        val item = PlayerQueue.items.getOrNull(index)?.watching ?: return
        val duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val next = PlayerQueue.items.getOrNull(index + 1)?.watching
        val stopped = item.copy(positionMs = exo.currentPosition, durationMs = duration)
        store.setWatching(ContinueWatching.stopped(store.getWatching(), stopped, next))
        if (ContinueWatching.started(stopped.positionMs)) store.setWatched(ContinueWatching.watched(store.getWatched(), item))
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_CHANNEL_UP -> {
                player?.seekToNextMediaItem(); return true
            }
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                player?.seekToPreviousMediaItem(); return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onStop() {
        super.onStop()
        player?.let { exo ->
            savePosition(exo.currentMediaItemIndex, exo.currentPosition)
            saveWatching()
            exo.pause()
        }
        intros.keep()
    }

    override fun onStart() {
        super.onStart()
        prepareAgain()
        player?.play()
    }

    /** Continues at the same position after an error; does nothing when there was none. */
    private fun prepareAgain() {
        player?.takeIf { it.playerError != null }?.prepare()
    }

    override fun onDestroy() {
        super.onDestroy()
        playerView?.player = null
        player?.release()
        player = null
    }

    private companion object {
        val ACCENT = Color.parseColor("#FF6E40")
        val ARROWS = KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT
        val OK = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    }
}
