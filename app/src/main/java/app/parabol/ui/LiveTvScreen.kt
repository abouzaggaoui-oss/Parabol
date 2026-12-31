package app.parabol.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.EpgListing
import app.parabol.data.LiveSession
import app.parabol.data.LiveStream
import app.parabol.data.MediaQuality
import app.parabol.player.PlayerFactory
import app.parabol.player.qualityOf
import app.parabol.player.streamQuality
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** Width of the channel column in the guide timeline. The time ruler uses the same value. */
private val ChannelColumnWidth = 220.dp

/** Accent-tinted glass: what is on now. */
internal val LiveBlock = Color(0xD95E3330)

/**
 * Live TV: the channel keeps playing behind the guide.
 *
 * TV/tablet:   the programme the remote points at, the groups as chips, and the channels with a
 *              timeline (or "now / next / later" when video in the background is switched off).
 * Phone:       the video on top, the groups as chips and the channels as a list.
 * Full screen: picking a channel always goes full screen. Back returns to the guide.
 *
 * The video is a single PlayerView that is only moved and resized, so switching between the
 * guide and full screen never restarts the stream.
 */
@Composable
fun LiveTvScreen(vm: MainViewModel, onOpen: (String) -> Unit, onOpenGuide: (Int) -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val nowSeconds = rememberNowSeconds()

    // ---- Browse state ----
    var channelQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroupId by rememberSaveable { mutableStateOf(vm.resumeLiveSession?.groupId ?: vm.lastLiveGroupId ?: vm.lastWatchedGroup()) }
    /** Channel the remote pointed at last: shown large above the guide. */
    var pointedId by remember { mutableStateOf<Int?>(null) }
    val backgroundVideo = remember { vm.store.homeVideo }

    /** The list is at this channel, also when its video has stopped. */
    var lastWatchedId by remember { mutableStateOf(vm.store.getLastChannel()?.second) }

    // ---- Playback state ----
    var session by remember { mutableStateOf<LiveSession?>(null) }
    var fullscreen by remember { mutableStateOf(false) }
    /** The channel started by itself behind the guide: no sound until the user picks it. */
    var muted by remember { mutableStateOf(false) }
    var bannerTick by remember { mutableIntStateOf(0) }
    var exo by remember { mutableStateOf<ExoPlayer?>(null) }
    val tsFallbackTried = remember { mutableSetOf<String>() }
    /** Which quality of the current channel is on, and the ones that didn't play. */
    var version by remember { mutableIntStateOf(0) }
    val versionsFailed = remember { mutableSetOf<Int>() }
    var switches by remember { mutableIntStateOf(0) }
    val videoPlaceholder = LocalLiveVideoPlaceholder.current
    val qualityPlaceholder = LocalLiveQualityPlaceholder.current

    // ---- Focus ----
    val firstChannelFocus = remember { FocusRequester() }
    val currentChannelFocus = remember { FocusRequester() }
    var focusChannelsTick by remember { mutableIntStateOf(0) }
    val channelListState = rememberLazyListState()

    // ---- Data ----
    val lineup = vm.lineup
    val groups = lineup.groups
    // distinctBy: some providers list a channel twice, and list keys must be unique.
    val channelsByGroup = remember(lineup) {
        lineup.channels.groupBy { it.categoryId }.mapValues { (_, v) -> v.distinctBy { it.streamId } }
    }
    val counts = remember(channelsByGroup) { channelsByGroup.mapValues { it.value.size } }
    val favorites = remember(vm.liveStreams, vm.favorites) { vm.favoriteChannels }
    val groupChannels = when (selectedGroupId) {
        null -> emptyList()
        FAVORITES_GROUP -> favorites
        else -> channelsByGroup[selectedGroupId].orEmpty()
    }
    val channels = remember(groupChannels, channelQuery) {
        if (channelQuery.isBlank()) groupChannels
        else groupChannels.filter { it.name.contains(channelQuery, ignoreCase = true) }
    }
    // ---- Playback control ----
    fun ensurePlayer(): ExoPlayer = exo ?: PlayerFactory.create(context).also { player ->
        player.addListener(object : Player.Listener {
            private fun start(player: ExoPlayer, streamId: Int) {
                version = streamId
                player.setMediaItem(MediaItem.fromUri(vm.liveUrl(streamId)))
                player.prepare()
                player.play()
            }

            /** A name can promise more than the picture has. Then go on to a sharper version; next time it starts with that one. */
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (session == null || videoSize.height == 0) return
                val height = maxOf(videoSize.height, qualityOf(player.currentTracks)?.height ?: 0)
                val sharper = vm.sharperVersion(version, height, versionsFailed) ?: return
                if (switches >= 4) return
                switches++
                start(player, sharper)
                bannerTick++
            }

            override fun onPlayerError(error: PlaybackException) {
                if (PlayerFactory.recoverAudio(player, error)) return
                // Fell too far behind a live HLS stream: jump back to live.
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                // Provider doesn't serve this channel as HLS: retry once as MPEG-TS.
                val uri = player.currentMediaItem?.localConfiguration?.uri?.toString()
                if (uri != null && uri.endsWith(".m3u8") && tsFallbackTried.add(uri)) {
                    player.setMediaItem(MediaItem.fromUri(uri.removeSuffix(".m3u8") + ".ts"))
                    player.prepare()
                    player.play()
                    return
                }
                // The same channel in another quality, but not all of them: a wrong password fails everywhere.
                versionsFailed += version
                val other = version.takeIf { !muted && versionsFailed.size <= 3 }?.let(vm::versions)?.firstOrNull { it !in versionsFailed }
                if (other != null) {
                    start(player, other)
                    return
                }
                // A preview that doesn't work isn't worth a message: the user didn't ask for it.
                if (muted) session = null
                else Toast.makeText(context, context.getString(R.string.player_error), Toast.LENGTH_LONG).show()
            }
        })
        exo = player
    }

    fun play(list: List<LiveStream>, index: Int, goFullscreen: Boolean = true, silent: Boolean = false) {
        if (list.isEmpty()) return
        val i = ((index % list.size) + list.size) % list.size // wrap around when zapping
        val channel = list[i]
        session = LiveSession(selectedGroupId, list, i)
        versionsFailed.clear()
        switches = 0
        version = vm.versions(channel.streamId).first()
        muted = silent
        if (!silent) {
            vm.store.setLastChannel(selectedGroupId, channel.streamId)
            lastWatchedId = channel.streamId
        }
        if (videoPlaceholder == null) {
            val player = ensurePlayer()
            player.volume = if (silent) 0f else 1f
            player.repeatMode = vm.liveRepeatMode
            player.setMediaItem(MediaItem.fromUri(vm.liveUrl(version)))
            player.prepare()
            player.playWhenReady = true
        }
        vm.loadShortEpg(channel.streamId)
        if (goFullscreen) fullscreen = true
        bannerTick++
    }

    fun zap(delta: Int) {
        val s = session ?: return
        if (s.channels.size < 2) return
        play(s.channels, s.index + delta, goFullscreen = fullscreen)
    }

    fun stop() {
        exo?.stop()
        exo?.clearMediaItems()
        session = null
        fullscreen = false
    }

    /** Opens the channel full screen; one that already plays (muted) continues with sound. */
    fun watch(list: List<LiveStream>, index: Int) {
        val current = session?.let { it.channels[it.index] }
        val target = list[index]
        if (current?.streamId != target.streamId) {
            play(list, index)
            return
        }
        session = LiveSession(selectedGroupId, list, index)
        muted = false
        exo?.volume = 1f
        vm.store.setLastChannel(selectedGroupId, target.streamId)
        lastWatchedId = target.streamId
        fullscreen = true
        bannerTick++
    }

    /** Leaves for another screen; the stream stops first, so two never run at the same time. */
    fun leave(route: String) {
        stop()
        onOpen(route)
    }

    /** Remote focus to the channel that is playing or was watched last, or else to the first one. */
    suspend fun focusChannels() {
        val id = session?.let { it.channels[it.index].streamId } ?: lastWatchedId
        val index = channels.indexOfFirst { it.streamId == id }
        channelListState.scrollToItem(index.coerceAtLeast(0))
        (if (index >= 0) currentChannelFocus else firstChannelFocus).requestAfterLayout()
    }

    fun openGuide(channel: LiveStream) {
        // Continue this channel behind the guide when the user comes back.
        vm.resumeLiveSession = session.takeUnless { muted }
        onOpenGuide(channel.streamId)
    }

    // ---- Effects ----
    // Open on a group straight away, so the channel list isn't empty.
    LaunchedEffect(groups, favorites.isNotEmpty()) {
        if (selectedGroupId == null) {
            selectedGroupId = if (favorites.isNotEmpty()) FAVORITES_GROUP else groups.firstOrNull()?.categoryId
        } else if (groups.isNotEmpty() && selectedGroupId != FAVORITES_GROUP && groups.none { it.categoryId == selectedGroupId }) {
            selectedGroupId = groups.first().categoryId // hidden since, or the other set of groups was chosen
        }
    }

    LaunchedEffect(selectedGroupId) {
        vm.lastLiveGroupId = selectedGroupId
        pointedId = null
        if (channelQuery.isNotEmpty()) channelQuery = ""
        channelListState.scrollToItem(0)
    }

    LaunchedEffect(Unit) {
        val resume = vm.resumeLiveSession
        val full = vm.resumeFullscreen
        vm.resumeLiveSession = null
        vm.resumeFullscreen = false
        if (resume != null) {
            play(resume.channels, resume.index, goFullscreen = full)
        } else if (videoPlaceholder != null || vm.previewAllowed()) {
            vm.startSession()?.let { play(it.channels, it.index, goFullscreen = false, silent = true) }
        }
    }

    // First focus, once there are channels to point at.
    LaunchedEffect(channels.isNotEmpty()) {
        if (channels.isNotEmpty() && !fullscreen && pointedId == null && channelQuery.isEmpty()) focusChannels()
    }

    LaunchedEffect(focusChannelsTick) { if (focusChannelsTick > 0) focusChannels() }

    // Back from full screen: put focus on the channel that is playing.
    var wasFullscreen by remember { mutableStateOf(false) }
    LaunchedEffect(fullscreen) {
        if (wasFullscreen && !fullscreen) focusChannels()
        wasFullscreen = fullscreen
    }

    // Full screen: hide the system bars, and turn a phone to landscape.
    val isPhone = LocalConfiguration.current.smallestScreenWidthDp < 600
    DisposableEffect(fullscreen) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (isPhone) {
            activity?.requestedOrientation = if (fullscreen)
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { }
    }

    // Pause in the background, resume when the app returns; release when leaving the screen.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> exo?.pause()
                Lifecycle.Event.ON_START -> if (session != null) exo?.play()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exo?.release()
            exo = null
            activity?.window?.let { w ->
                WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
            }
            if (isPhone) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // ---- Layout ----
    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var slotCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(NightBg)
            .onGloballyPositioned { rootCoords = it }
    ) {
        val wide = maxWidth >= 600.dp
        val tall = maxHeight >= 480.dp
        val playing = session?.let { it.channels[it.index] }

        // Back: full screen -> guide -> (phone: stop the video) -> Home
        BackHandler(enabled = !fullscreen) {
            if (!wide && session != null && !muted) stop() else leave("home")
        }
        BackHandler(enabled = fullscreen) {
            fullscreen = false
            if (wide && !backgroundVideo) stop()
        }

        val chips: @Composable () -> Unit = {
            GroupChips(
                groups = groups,
                counts = counts,
                favoritesCount = favorites.size,
                selectedId = selectedGroupId,
                onSelect = { selectedGroupId = it; focusChannelsTick++ },
                query = channelQuery,
                onQueryChange = { channelQuery = it },
                searchHint = stringResource(R.string.search_channels),
                edge = if (wide) WidePadding else 16.dp
            )
        }
        val channelList: @Composable (Modifier) -> Unit = { modifier ->
            ChannelsPanel(
                modifier = modifier,
                vm = vm,
                channels = channels,
                isFavoritesGroup = selectedGroupId == FAVORITES_GROUP,
                query = channelQuery,
                playingStreamId = playing?.streamId,
                currentStreamId = playing?.streamId ?: lastWatchedId,
                nowSeconds = nowSeconds,
                listState = channelListState,
                firstFocus = firstChannelFocus,
                currentFocus = currentChannelFocus,
                wide = wide,
                timeline = backgroundVideo,
                onPlay = { watch(channels, it) },
                onToggleFavorite = { vm.toggleFavorite("live:${it.streamId}") },
                onPoint = { pointedId = it.streamId }
            )
        }

        if (wide) {
            if (playing == null) DuskBackground()
            Box(Modifier.fillMaxSize().zIndex(1f)) {
                VideoScrim(strong = true)
                Column(Modifier.fillMaxSize()) {
                    TopNav(vm, MainTab.LIVE, nowSeconds, ::leave)
                    val pointed = channels.firstOrNull { it.streamId == pointedId } ?: playing ?: channels.firstOrNull()
                    if (tall && pointed != null) PointedProgramme(
                        vm = vm,
                        channel = pointed,
                        nowSeconds = nowSeconds,
                        onGuide = { openGuide(pointed) },
                        modifier = Modifier.padding(start = WidePadding, end = WidePadding, top = 18.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    chips()
                    Spacer(Modifier.height(10.dp))
                    channelList(Modifier.weight(1f).padding(horizontal = WidePadding - 8.dp))
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (playing != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(Color.Black)
                            .onGloballyPositioned { slotCoords = it }
                    )
                    CompactNowBar(
                        vm = vm,
                        channel = playing,
                        nowSeconds = nowSeconds,
                        onFullscreen = { session?.let { watch(it.channels, it.index) } },
                        onGuide = { openGuide(playing) }
                    )
                } else {
                    PhoneTitleBar(stringResource(R.string.tab_live))
                }
                Spacer(Modifier.height(10.dp))
                chips()
                channelList(Modifier.weight(1f).padding(top = 4.dp))
                BottomNav(MainTab.LIVE, ::leave)
            }
        }

        // ---- Video layer: behind the guide, over the slot (phone), or the whole screen ----
        val livePlayer = exo
        if (playing != null && (livePlayer != null || videoPlaceholder != null)) {
            val density = LocalDensity.current
            val bounds: Rect? = run {
                val root = rootCoords
                val slot = slotCoords
                if (!wide && !fullscreen && root != null && slot != null && root.isAttached && slot.isAttached) {
                    root.localBoundingBoxOf(slot, clipBounds = false)
                } else null
            }
            val videoModifier = when {
                fullscreen || wide -> Modifier.fillMaxSize()
                bounds != null -> with(density) {
                    Modifier
                        .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                        .size(bounds.width.toDp(), bounds.height.toDp())
                }
                else -> Modifier.size(0.dp)
            }
            Box(videoModifier.zIndex(if (fullscreen) 2f else 0.5f).background(Color.Black)) {
                if (videoPlaceholder != null) videoPlaceholder() else AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false // live TV: no seek bar, no LIVE badge
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            player = livePlayer
                        }
                    },
                    update = {
                        it.player = livePlayer
                        it.keepScreenOn = !muted // a preview must not keep the TV awake
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (fullscreen) {
                    FullscreenControls(
                        bannerTick = bannerTick,
                        onZap = { zap(it) },
                        onShowBanner = { bannerTick++ }
                    )
                    LiveBanner(
                        vm = vm,
                        session = session,
                        nowSeconds = nowSeconds,
                        bannerTick = bannerTick,
                        currentQuality = { qualityPlaceholder ?: exo?.streamQuality() },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                } else if (!wide) {
                    // Phone: tapping the video goes (back) to full screen.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { session?.let { watch(it.channels, it.index) } })
                            }
                    )
                }
            }
        }
    }
}

// ---------------- Full screen ----------------

/**
 * Invisible layer over the full-screen video that owns focus and input:
 * remote up/down and channel up/down zap, OK/left/right/info shows the banner;
 * on a touch screen a tap shows the banner and a vertical swipe zaps.
 */
@Composable
private fun FullscreenControls(bannerTick: Int, onZap: (Int) -> Unit, onShowBanner: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestAfterLayout() }
    var dragTotal by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val action: (() -> Unit)? = when (event.key) {
                    Key.DirectionUp, Key.ChannelUp -> ({ onZap(1) })
                    Key.DirectionDown, Key.ChannelDown -> ({ onZap(-1) })
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter,
                    Key.DirectionLeft, Key.DirectionRight, Key.Info -> onShowBanner
                    else -> null
                }
                if (action == null) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) action()
                true // consume key down and key up, so nothing behind the video reacts
            }
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onTap = { onShowBanner() }) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onVerticalDrag = { _, dy -> dragTotal += dy },
                    onDragEnd = {
                        if (abs(dragTotal) > 120f) onZap(if (dragTotal < 0) 1 else -1) // swipe up = next
                    }
                )
            }
    )
}

/** Channel, current programme, picture and sound at the bottom of the full-screen video, for 3 seconds. */
@Composable
private fun LiveBanner(
    vm: MainViewModel,
    session: LiveSession?,
    nowSeconds: Long,
    bannerTick: Int,
    currentQuality: () -> MediaQuality?,
    modifier: Modifier
) {
    var visible by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf<MediaQuality?>(null) }
    LaunchedEffect(bannerTick) {
        if (bannerTick > 0) {
            quality = currentQuality()
            visible = true
            // A channel that is still starting: wait for its picture, then show that for a while too.
            var waited = 0
            while (quality == null && waited < 8_000) {
                delay(250)
                waited += 250
                quality = currentQuality()
            }
            delay(3_000)
            visible = false
        }
    }
    val s = session ?: return
    val channel = s.channels[s.index]
    val epg = vm.nowAndNext(channel.streamId, nowSeconds)
    val offset = vm.epgOffsetHours

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, NightBg.copy(alpha = 0.92f))))
                .padding(horizontal = 32.dp, vertical = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (channel.num ?: (s.index + 1)).toString(),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 16.dp)
                )
                ChannelLogo(channel, 56.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        channel.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val current = epg.current
                    if (current != null) {
                        Text(
                            timeRange(current, offset) + "   " + current.title,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(6.dp))
                        ProgrammeProgress(current, offset, nowSeconds, Modifier.fillMaxWidth(0.6f))
                    } else {
                        Text(stringResource(R.string.no_epg), color = Color.White.copy(alpha = 0.7f))
                    }
                    epg.next.firstOrNull()?.let { next ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.up_next) + "  " +
                                    formatEpochTime(next.startSeconds(offset)) + "  " + next.title,
                            fontSize = 13.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                QualityLabels(quality, Modifier.padding(start = 16.dp))
            }
        }
    }
}

// ---------------- Channels panel ----------------

@Composable
private fun ChannelsPanel(
    modifier: Modifier,
    vm: MainViewModel,
    channels: List<LiveStream>,
    isFavoritesGroup: Boolean,
    query: String,
    playingStreamId: Int?,
    /** Playing, or watched last: where the remote continues. */
    currentStreamId: Int?,
    nowSeconds: Long,
    listState: LazyListState,
    firstFocus: FocusRequester,
    currentFocus: FocusRequester,
    wide: Boolean,
    timeline: Boolean,
    onPlay: (Int) -> Unit,
    onToggleFavorite: (LiveStream) -> Unit,
    onPoint: (LiveStream) -> Unit
) {
    Column(modifier) {
        if (channels.isEmpty()) {
            EmptyBox(
                stringResource(
                    if (isFavoritesGroup && query.isBlank()) R.string.favorites_empty else R.string.no_results
                )
            )
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val windowLength = if (maxWidth - ChannelColumnWidth > 900.dp) 3 * 3600L else 2 * 3600L
            val windowStart = nowSeconds - nowSeconds % 1800 // round down to the half hour

            Column(Modifier.fillMaxSize()) {
                if (wide) { if (timeline) TimeRuler(windowStart, windowLength, nowSeconds) else NowNextHeader() }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(channels, key = { _, ch -> ch.streamId }) { index, channel ->
                        LaunchedEffect(channel.streamId) { vm.loadShortEpg(channel.streamId) }
                        val isPlaying = channel.streamId == playingStreamId
                        val requester = when {
                            channel.streamId == currentStreamId -> currentFocus
                            index == 0 -> firstFocus
                            else -> null
                        }
                        val isFavorite = vm.isFavorite("live:${channel.streamId}")
                        if (wide) {
                            GuideRow(
                                vm = vm,
                                channel = channel,
                                number = channel.num ?: (index + 1),
                                isPlaying = isPlaying,
                                isFavorite = isFavorite,
                                nowSeconds = nowSeconds,
                                timeline = timeline,
                                windowStart = windowStart,
                                windowLength = windowLength,
                                focusRequester = requester,
                                onPoint = { onPoint(channel) },
                                onClick = { onPlay(index) },
                                onLongClick = { onToggleFavorite(channel) }
                            )
                        } else {
                            CompactChannelRow(
                                vm = vm,
                                channel = channel,
                                number = channel.num ?: (index + 1),
                                isPlaying = isPlaying,
                                isFavorite = isFavorite,
                                nowSeconds = nowSeconds,
                                focusRequester = requester,
                                onClick = { onPlay(index) },
                                onLongClick = { onToggleFavorite(channel) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeRuler(windowStart: Long, windowLength: Long, nowSeconds: Long) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .padding(horizontal = 8.dp)
    ) {
        Spacer(Modifier.width(ChannelColumnWidth))
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 4.dp)
        ) {
            val widthPx = constraints.maxWidth.toFloat()
            var t = windowStart
            while (t < windowStart + windowLength) {
                val x = ((t - windowStart).toFloat() / windowLength * widthPx).roundToInt()
                Text(
                    formatEpochTime(t),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.offset { IntOffset(x, 0) }
                )
                t += 1800
            }
            val nowX = (nowSeconds - windowStart).toFloat() / windowLength * widthPx
            Box(
                Modifier
                    .offset { IntOffset(nowX.roundToInt(), 0) }
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

/** Column titles of the calm view without a timeline. */
@Composable
private fun NowNextHeader() {
    Row(Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 8.dp)) {
        Spacer(Modifier.width(ChannelColumnWidth))
        listOf(R.string.epg_now, R.string.epg_next, R.string.epg_later).forEach {
            Text(
                stringResource(it), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 14.dp)
            )
        }
    }
}

/** One channel in the guide on TV/tablet; what is on now turns white under the remote. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideRow(
    vm: MainViewModel,
    channel: LiveStream,
    number: Int,
    isPlaying: Boolean,
    isFavorite: Boolean,
    nowSeconds: Long,
    timeline: Boolean,
    windowStart: Long,
    windowLength: Long,
    focusRequester: FocusRequester?,
    onPoint: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    LaunchedEffect(focused) { if (focused) onPoint() }
    val epg = vm.nowAndNext(channel.streamId, nowSeconds)
    // Without a programme there is no block to turn white, so the channel itself does.
    val identityFocused = focused && epg.current == null
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 8.dp, vertical = 3.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) PillFill.copy(alpha = 0.55f) else Color.Transparent)
            .holdOk(onLongClick, onClick)
            .combinedClickable(
                interactionSource = source, indication = LocalIndication.current,
                onLongClick = onLongClick, onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChannelIdentity(
            channel = channel,
            number = number,
            isPlaying = isPlaying,
            isFavorite = isFavorite,
            focused = identityFocused,
            modifier = Modifier
                .width(ChannelColumnWidth)
                .fillMaxHeight()
                .background(if (identityFocused) FocusFill else Color.Transparent, RoundedCornerShape(10.dp))
        )
        if (timeline) {
            TimelineStrip(
                vm = vm,
                streamId = channel.streamId,
                focused = focused,
                nowSeconds = nowSeconds,
                windowStart = windowStart,
                windowLength = windowLength,
                modifier = Modifier.weight(1f).fillMaxHeight().padding(horizontal = 4.dp)
            )
        } else {
            val offset = vm.epgOffsetHours
            (listOf(epg.current) + List(2) { epg.next.getOrNull(it) }).forEachIndexed { i, programme ->
                val isNow = i == 0
                val white = isNow && focused && programme != null
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(end = 4.dp)
                        .background(
                            if (white) FocusFill else if (isNow && programme != null) PillFill else Color.Transparent,
                            RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 14.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    val ink = if (white) FocusInk else MaterialTheme.colorScheme.onSurface
                    Text(
                        programme?.title ?: if (isNow) stringResource(R.string.no_epg) else "",
                        fontSize = 15.sp, color = ink, fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (programme != null) Text(
                        formatEpochTime(programme.startSeconds(offset)), fontSize = 12.sp, color = ink.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

/** The coming programmes of one channel as blocks on the shared time window. */
@Composable
private fun TimelineStrip(
    vm: MainViewModel,
    streamId: Int,
    focused: Boolean,
    nowSeconds: Long,
    windowStart: Long,
    windowLength: Long,
    modifier: Modifier
) {
    val offset = vm.epgOffsetHours
    val windowEnd = windowStart + windowLength
    val listings = vm.epgCache[streamId]?.listings
    val visible = listings.orEmpty().filter {
        it.stopSeconds(offset) > windowStart && it.startSeconds(offset) < windowEnd
    }
    BoxWithConstraints(modifier) {
        val widthPx = constraints.maxWidth.toFloat()
        val nowX = (nowSeconds - windowStart).toFloat() / windowLength * widthPx
        val density = LocalDensity.current
        if (visible.isEmpty()) {
            Text(
                if (listings == null) "" else stringResource(R.string.no_epg),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp)
            )
        }
        visible.forEach { programme ->
            val start = programme.startSeconds(offset).coerceAtLeast(windowStart)
            val end = programme.stopSeconds(offset).coerceAtMost(windowEnd)
            if (end > start) {
                val x = (start - windowStart).toFloat() / windowLength * widthPx
                val w = (end - start).toFloat() / windowLength * widthPx
                val isNow = programme.startSeconds(offset) <= nowSeconds && programme.stopSeconds(offset) > nowSeconds
                val wDp = with(density) { w.toDp() }
                // Start the title after the line that marks "now", unless that leaves no room for it.
                val beforeNow = with(density) { (nowX - x).toDp() }
                val titleStart = if (isNow && wDp - beforeNow > 60.dp) maxOf(beforeNow + 10.dp, 12.dp) else 12.dp
                Box(
                    Modifier
                        .offset { IntOffset(x.roundToInt(), 0) }
                        .width((wDp - 3.dp).coerceAtLeast(1.dp))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isNow && focused -> FocusFill
                                isNow -> LiveBlock
                                else -> PillFill
                            }
                        )
                        .padding(start = titleStart, end = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (wDp > 40.dp) {
                        Text(
                            programme.title,
                            fontSize = 15.sp,
                            color = if (isNow && focused) FocusInk else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(nowX.roundToInt(), 0) }
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f))
        )
    }
}

@Composable
private fun CompactChannelRow(
    vm: MainViewModel,
    channel: LiveStream,
    number: Int,
    isPlaying: Boolean,
    isFavorite: Boolean,
    nowSeconds: Long,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val epg = vm.nowAndNext(channel.streamId, nowSeconds)
    val offset = vm.epgOffsetHours
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .tvClickable(cornerRadius = 10, focusRequester = focusRequester, onLongClick = onLongClick, onClick = onClick)
            .background(
                if (isPlaying) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface,
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            number.toString(),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )
        ChannelLogo(channel, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                channel.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val current = epg.current
            if (current != null) {
                Text(
                    current.title,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                ProgrammeProgress(current, offset, nowSeconds, Modifier.fillMaxWidth())
            }
            epg.next.firstOrNull()?.let { next ->
                Text(
                    formatEpochTime(next.startSeconds(offset)) + "  " + next.title,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (isFavorite) {
            Icon(
                Icons.Default.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(16.dp)
            )
        }
    }
}

@Composable
private fun ChannelIdentity(
    channel: LiveStream,
    number: Int,
    isPlaying: Boolean,
    isFavorite: Boolean,
    focused: Boolean,
    modifier: Modifier
) {
    Row(modifier.padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            number.toString(),
            fontSize = 13.sp,
            color = if (focused) FocusInk else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )
        ChannelLogo(channel, 40.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            channel.name,
            style = MaterialTheme.typography.titleSmall,
            color = if (focused) FocusInk else if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (isFavorite) {
            Icon(
                Icons.Default.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

// ---------------- Above the guide ----------------

/** The programme on the channel the remote points at, with the actions for that channel. */
@Composable
private fun PointedProgramme(
    vm: MainViewModel,
    channel: LiveStream,
    nowSeconds: Long,
    onGuide: () -> Unit,
    modifier: Modifier
) {
    val current = vm.nowAndNext(channel.streamId, nowSeconds).current
    val isFavorite = vm.isFavorite("live:${channel.streamId}")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(
                if (current != null) channel.name + "  ·  " + timeRange(current, vm.epgOffsetHours)
                else stringResource(R.string.no_epg),
                fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
            // One line of a fixed height, so the guide below never jumps.
            Text(
                current?.title ?: channel.name, fontSize = 46.sp, lineHeight = 54.sp, letterSpacing = (-1.2).sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Pill(
            onClick = { vm.toggleFavorite("live:${channel.streamId}") },
            icon = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add),
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp)
        )
        Pill(
            onClick = onGuide, icon = Icons.Default.ViewList, contentDescription = stringResource(R.string.epg_title),
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp)
        )
    }
}

/** Phone: the line under the video with the programme and quick actions. */
@Composable
private fun CompactNowBar(
    vm: MainViewModel,
    channel: LiveStream,
    nowSeconds: Long,
    onFullscreen: () -> Unit,
    onGuide: () -> Unit
) {
    val epg = vm.nowAndNext(channel.streamId, nowSeconds)
    val offset = vm.epgOffsetHours
    val isFavorite = vm.isFavorite("live:${channel.streamId}")
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                channel.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val current = epg.current
            Text(
                if (current != null) timeRange(current, offset) + "  " + current.title
                else stringResource(R.string.no_epg),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TvIconButton(onClick = { vm.toggleFavorite("live:${channel.streamId}") }) {
            Icon(
                if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add),
                tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TvIconButton(onClick = onGuide) {
            Icon(Icons.Default.ViewList, contentDescription = stringResource(R.string.epg_title))
        }
        TvIconButton(onClick = onFullscreen) {
            Icon(Icons.Default.Fullscreen, contentDescription = stringResource(R.string.action_fullscreen))
        }
    }
}

// ---------------- Small shared pieces ----------------

@Composable
internal fun ChannelLogo(channel: LiveStream, size: androidx.compose.ui.unit.Dp) {
    Artwork(
        url = channel.streamIcon,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(6.dp))
    )
}

@Composable
fun ProgrammeProgress(programme: EpgListing, offsetHours: Int, nowSeconds: Long, modifier: Modifier, color: Color? = null) {
    val start = programme.startSeconds(offsetHours)
    val stop = programme.stopSeconds(offsetHours)
    val progress = if (stop > start) ((nowSeconds - start).toFloat() / (stop - start)).coerceIn(0f, 1f) else 0f
    LinearProgressIndicator(
        progress = { progress },
        modifier = modifier
            .height(3.dp)
            .clip(RoundedCornerShape(2.dp)),
        color = color ?: MaterialTheme.colorScheme.primary,
        trackColor = (color ?: MaterialTheme.colorScheme.onSurface).copy(alpha = 0.25f)
    )
}

internal fun timeRange(programme: EpgListing, offsetHours: Int): String =
    formatEpochTime(programme.startSeconds(offsetHours)) + " – " + formatEpochTime(programme.stopSeconds(offsetHours))

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}
