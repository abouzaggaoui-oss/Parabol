package app.parabol.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.LiveSession
import app.parabol.data.LiveStream
import app.parabol.data.Watching
import app.parabol.playQueue
import app.parabol.playSingle
import kotlinx.coroutines.launch
import app.parabol.player.PlayerFactory
import java.text.DateFormat
import java.util.Date

/**
 * Start screen: the TV is already on. The channel watched last plays (muted) behind the menu,
 * with what is on now on the favorite channels underneath.
 */
@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val nowSeconds = rememberNowSeconds()
    val session = remember(vm.liveStreams, vm.favorites, vm.liveCategories, vm.hiddenGroups) { vm.startSession() }
    val channel = session?.let { it.channels[it.index] }
    // The row underneath: favorites, or (without favorites) the group of the channel above.
    val row = remember(session, vm.favorites) {
        val favorites = vm.favoriteChannels.distinctBy { it.streamId }
        (if (favorites.isNotEmpty()) LiveSession(FAVORITES_GROUP, favorites, 0) else session)
            ?.let { it.copy(channels = it.channels.take(MAX_ROW)) }
    }
    val rowTitle = if (row?.groupId == FAVORITES_GROUP) stringResource(R.string.home_now_favorites)
        else stringResource(
            R.string.home_now_in_group,
            vm.liveCategories.firstOrNull { it.categoryId == row?.groupId }?.categoryName.orEmpty()
        )

    val preview = rememberMutedPreview(vm, channel)
    // Release the stream before something else starts one: many subscriptions allow only one.
    val open: (String) -> Unit = { preview.stop(); onOpen(it) }
    val watch: (LiveSession) -> Unit = {
        vm.resumeLiveSession = it
        vm.resumeFullscreen = true
        open("live")
    }
    val watchFromRow: (Int) -> Unit = { index ->
        val picked = row!!.channels[index]
        // Channel up/down goes through the whole list, not only through the ones shown here.
        val all = if (row.groupId == FAVORITES_GROUP) vm.favoriteChannels.distinctBy { it.streamId } else session!!.channels
        watch(LiveSession(row.groupId, all, all.indexOfFirst { it.streamId == picked.streamId }))
    }
    if (channel != null) LaunchedEffect(channel.streamId, nowSeconds / 900) { vm.loadShortEpg(channel.streamId) }

    val current = channel?.let { vm.nowAndNext(it.streamId, nowSeconds).current }
    val isDemo = app.parabol.data.DemoServer.isDemo(vm.activeProfile?.baseUrl)
    val fromStart: (() -> Unit)? =
        if (channel == null || current == null || !channel.hasCatchup || isDemo || vm.activeProfile?.isM3u == true) null
        else ({
            val start = current.startSeconds(vm.epgOffsetHours)
            val minutes = ((current.stopSeconds(vm.epgOffsetHours) - start) / 60).toInt().coerceAtLeast(1)
            preview.stop()
            playSingle(context, vm.catchupUrl(channel.streamId, current.start, start, minutes), current.title)
        })
    // A series first needs its episode list; [continuing] marks the card meanwhile.
    var continuing by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val continueWith: (Watching) -> Unit = { item ->
        if (continuing == null) scope.launch {
            continuing = item.key
            try {
                val found = vm.continueQueue(item)
                when {
                    found != null -> { preview.stop(); playQueue(context, found.first, found.second) }
                    // Its own screen explains what is wrong and can try again.
                    item.isSeries -> open("seriesDetail/${item.id}")
                    else -> android.widget.Toast.makeText(context, R.string.load_failed, android.widget.Toast.LENGTH_LONG).show()
                }
            } finally {
                continuing = null
            }
        }
    }
    var removing by remember { mutableStateOf<Watching?>(null) }
    removing?.let { item ->
        RemoveWatchingDialog(item, onDismiss = { removing = null }) { vm.removeWatching(item.key); removing = null }
    }
    val watchingRow: @Composable (Dp) -> Unit = { edge ->
        LazyRow(
            contentPadding = PaddingValues(horizontal = edge),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(vm.watching, key = { it.key }) { item ->
                WatchingCard(item, continuing == item.key, onLongClick = { removing = item }) { continueWith(item) }
            }
        }
    }
    val watchButton = rememberFirstItemFocus(ready = channel != null)

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val height = maxHeight
        if (wide) {
            preview.Video(Modifier.fillMaxSize())
            VideoScrim(strong = false)
            // Nav at the top, the rest at the bottom; scrolls when it doesn't fit (phone on its side).
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                TopNav(vm, MainTab.HOME, nowSeconds, open)
                Column(Modifier.padding(top = 24.dp, bottom = 28.dp)) {
                    if (channel != null) Hero(
                        vm, channel, nowSeconds, large = height >= 480.dp, watchButton,
                        onWatch = { watch(session) }, onFromStart = fromStart,
                        modifier = Modifier.padding(horizontal = WidePadding).widthIn(max = 680.dp)
                    )
                    HomeStatus(vm, Modifier.padding(start = WidePadding, end = WidePadding, top = 14.dp))
                    if (vm.watching.isNotEmpty()) {
                        RowTitle(stringResource(R.string.watching_title), Modifier.padding(start = WidePadding, top = 18.dp, bottom = 10.dp))
                        watchingRow(WidePadding)
                    }
                    if (row != null) {
                        RowTitle(rowTitle, Modifier.padding(start = WidePadding, top = 18.dp, bottom = 10.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = WidePadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(row.channels, key = { _, c -> c.streamId }) { index, c ->
                                NowCard(vm, c, nowSeconds) { watchFromRow(index) }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height((height * 0.52f).coerceIn(300.dp, 460.dp)).clipToBounds()) {
                    preview.Video(Modifier.fillMaxSize())
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to NightBg.copy(alpha = 0.55f), 0.25f to Color.Transparent,
                                0.5f to NightBg.copy(alpha = 0.5f), 1f to NightBg
                            )
                        )
                    )
                    PhoneHeader(open)
                    if (channel != null) Hero(
                        vm, channel, nowSeconds, large = false, watchButton,
                        onWatch = { watch(session) }, onFromStart = fromStart,
                        modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp)
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 12.dp)) {
                    item(key = "status") { HomeStatus(vm, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
                    if (vm.watching.isNotEmpty()) item(key = "watching") {
                        RowTitle(stringResource(R.string.watching_title), Modifier.padding(start = 16.dp, bottom = 10.dp))
                        watchingRow(16.dp)
                        Spacer(Modifier.height(18.dp))
                    }
                    if (row != null) {
                        item(key = "title") { RowTitle(rowTitle, Modifier.padding(start = 16.dp, bottom = 4.dp)) }
                        itemsIndexed(row.channels, key = { _, c -> c.streamId }) { index, c ->
                            NowRow(vm, c, nowSeconds) { watchFromRow(index) }
                        }
                    }
                }
                BottomNav(MainTab.HOME, open)
            }
        }
    }
}

private const val MAX_ROW = 20

@Composable
private fun PhoneHeader(onOpen: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            painterResource(R.drawable.ic_logo), contentDescription = "Parabol",
            modifier = Modifier.size(40.dp)
        )
        Spacer(Modifier.weight(1f))
        Pill(onClick = { onOpen("search") }, icon = Icons.Default.Search, contentDescription = stringResource(R.string.search_open))
        Spacer(Modifier.width(8.dp))
        Pill(onClick = { onOpen("accounts") }, icon = Icons.Default.Person, contentDescription = stringResource(R.string.accounts_switch))
        Spacer(Modifier.width(8.dp))
        Pill(onClick = { onOpen("settings") }, icon = Icons.Default.Settings, contentDescription = stringResource(R.string.tab_settings))
    }
}

/** Large text for a programme; long titles get a smaller size instead of being cut off. */
fun heroTitleSize(title: String, large: Boolean): TextUnit = when {
    !large -> if (title.length <= 16) 40.sp else if (title.length <= 28) 32.sp else 26.sp
    title.length <= 18 -> 68.sp
    title.length <= 32 -> 52.sp
    else -> 40.sp
}

@Composable
private fun Hero(
    vm: MainViewModel,
    channel: LiveStream,
    nowSeconds: Long,
    large: Boolean,
    watchButton: FocusRequester,
    onWatch: () -> Unit,
    onFromStart: (() -> Unit)?,
    modifier: Modifier
) {
    val epg = vm.nowAndNext(channel.streamId, nowSeconds)
    val offset = vm.epgOffsetHours
    val current = epg.current
    val title = current?.title?.takeIf { it.isNotBlank() } ?: channel.name
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HomeLogo(channel, 36.dp)
            Spacer(Modifier.width(10.dp))
            if (current != null) Text(channel.name, fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(if (large) 14.dp else 10.dp))
        val size = heroTitleSize(title, large)
        Text(
            title, fontSize = size, lineHeight = size * 1.02f, letterSpacing = size * -0.03f,
            fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (current != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatEpochTime(current.startSeconds(offset)), fontSize = 15.sp)
                ProgrammeProgress(
                    current, offset, nowSeconds,
                    Modifier.padding(horizontal = 12.dp).then(if (large) Modifier.width(220.dp) else Modifier.weight(1f))
                )
                Text(formatEpochTime(current.stopSeconds(offset)), fontSize = 15.sp)
                val next = epg.next.firstOrNull()
                if (large && next != null) Text(
                    stringResource(R.string.home_next, next.title), fontSize = 15.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    modifier = Modifier.padding(start = 20.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(
                onClick = onWatch, primary = true, icon = Icons.Default.PlayArrow, focusRequester = watchButton,
                text = stringResource(if (vm.hasWatchedChannel) R.string.home_continue else R.string.home_watch),
                modifier = if (large) Modifier else Modifier.weight(1f)
            )
            if (onFromStart != null) Pill(
                onClick = onFromStart, icon = Icons.Default.Replay,
                text = if (large) stringResource(R.string.home_from_start) else null,
                contentDescription = if (large) null else stringResource(R.string.home_from_start),
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }
}

@Composable
private fun RowTitle(text: String, modifier: Modifier) =
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)

@Composable
private fun HomeLogo(channel: LiveStream, size: Dp) = Artwork(
    url = channel.streamIcon, contentScale = ContentScale.Fit,
    modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4))
)

/** A movie or series to go on with; a long press offers to remove it from the row. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchingCard(item: Watching, busy: Boolean, onLongClick: () -> Unit, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val ink = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface
    val left = if (item.minutesLeft > 0) stringResource(R.string.watching_minutes_left, item.minutesLeft) else null
    // Without a duration this episode hasn't started yet: the one before it is finished.
    val episode = if (!item.isSeries) null else stringResource(
        if (item.durationMs == 0L && item.positionMs == 0L) R.string.watching_episode_next else R.string.watching_episode,
        item.season.orEmpty(), item.episode.orEmpty()
    )
    Row(
        Modifier
            .size(250.dp, 112.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) FocusFill else PillFill)
            .combinedClickable(
                interactionSource = source, indication = LocalIndication.current,
                onLongClickLabel = stringResource(R.string.watching_remove), onLongClick = onLongClick, onClick = onClick
            )
    ) {
        Artwork(
            url = item.image, contentScale = ContentScale.Crop, fallbackText = item.title,
            modifier = Modifier.fillMaxHeight().aspectRatio(2f / 3f)
        )
        Column(Modifier.weight(1f).fillMaxHeight().padding(14.dp)) {
            Text(item.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = ink, strokeWidth = 2.dp)
            else {
                Text(
                    listOfNotNull(episode, left).joinToString(" · "), color = ink.copy(alpha = 0.8f), fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (item.durationMs > 0) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth().height(3.dp).background(ink.copy(alpha = 0.25f), CircleShape)) {
                        Box(
                            Modifier.fillMaxWidth(item.progress).fillMaxHeight()
                                .background(if (focused) FocusInk else MaterialTheme.colorScheme.primary, CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoveWatchingDialog(item: Watching, onDismiss: () -> Unit, onRemove: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.account_remove_title, item.title)) },
    text = { Text(stringResource(R.string.watching_remove_message)) },
    confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.account_remove)) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
)

/** TV/tablet: a channel with the programme that is on now. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NowCard(vm: MainViewModel, channel: LiveStream, nowSeconds: Long, onClick: () -> Unit) {
    LaunchedEffect(channel.streamId, nowSeconds / 900) { vm.loadShortEpg(channel.streamId) }
    val current = vm.nowAndNext(channel.streamId, nowSeconds).current
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val ink = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier
            .size(194.dp, 112.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) FocusFill else PillFill)
            .combinedClickable(
                interactionSource = source, indication = LocalIndication.current,
                onLongClick = { vm.toggleFavorite("live:${channel.streamId}") }, onClick = onClick
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HomeLogo(channel, 36.dp)
            Spacer(Modifier.width(10.dp))
            Text(channel.name, color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.weight(1f))
        Text(
            current?.title ?: stringResource(R.string.no_epg), color = ink,
            fontSize = if (current != null) 17.sp else 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (current != null) {
            Spacer(Modifier.height(8.dp))
            ProgrammeProgress(current, vm.epgOffsetHours, nowSeconds, Modifier.fillMaxWidth(), color = if (focused) FocusInk else null)
        }
    }
}

/** Phone: the same as a list row. */
@Composable
internal fun NowRow(vm: MainViewModel, channel: LiveStream, nowSeconds: Long, showName: Boolean = false, onClick: () -> Unit) {
    LaunchedEffect(channel.streamId, nowSeconds / 900) { vm.loadShortEpg(channel.streamId) }
    val current = vm.nowAndNext(channel.streamId, nowSeconds).current
    Row(
        Modifier
            .fillMaxWidth()
            .tvClickable(onLongClick = { vm.toggleFavorite("live:${channel.streamId}") }, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeLogo(channel, 46.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (showName && current != null) Text(
                channel.name, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(current?.title ?: channel.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (current != null) {
                Spacer(Modifier.height(6.dp))
                ProgrammeProgress(current, vm.epgOffsetHours, nowSeconds, Modifier.fillMaxWidth())
            }
        }
        if (current != null) Text(
            stringResource(R.string.until_time, formatEpochTime(current.stopSeconds(vm.epgOffsetHours))),
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 14.dp)
        )
    }
}

@Composable
private fun HomeStatus(vm: MainViewModel, modifier: Modifier) {
    val subdued = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
    when {
        vm.contentError && !vm.loading -> Surface(
            modifier = modifier, color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(12.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.load_failed),
                    color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.retryConnection() }) { Text(stringResource(R.string.retry)) }
            }
        }
        vm.loading -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(if (vm.readingStored) R.string.home_reading_stored else R.string.home_loading), color = subdued)
        }
        app.parabol.data.DemoServer.isDemo(vm.activeProfile?.baseUrl) ->
            Text(stringResource(R.string.home_demo_notice), modifier, style = MaterialTheme.typography.bodySmall, color = subdued)
        else -> {
            // Only worth a line on Home when it is about to end; Settings always shows it.
            val exp = vm.userInfo?.expDate?.toLongOrNull()
            if (exp != null && exp > 0 && exp - System.currentTimeMillis() / 1000 < 14 * 86400) Text(
                stringResource(R.string.home_subscription_until, DateFormat.getDateInstance().format(Date(exp * 1000))),
                modifier, style = MaterialTheme.typography.bodySmall, color = subdued
            )
        }
    }
}

// ---------------- Muted preview ----------------

/** The muted stream behind Home. [stop] releases the connection straight away. */
@Stable
private class MutedPreview(private val placeholder: (@Composable () -> Unit)?) {
    var player by mutableStateOf<ExoPlayer?>(null)
    var started by mutableStateOf(false)

    fun stop() {
        player?.release()
        player = null
        started = false
    }

    @Composable
    fun Video(modifier: Modifier) {
        Box(modifier) {
            if (placeholder != null) { placeholder.invoke(); return@Box }
            val active = player
            if (active != null) AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                },
                update = { it.player = active },
                modifier = Modifier.fillMaxSize()
            )
            // Until the first picture is there (or when there is none), show the dusk colors.
            if (!started) DuskBackground()
        }
    }
}

@Composable
private fun rememberMutedPreview(vm: MainViewModel, channel: LiveStream?): MutedPreview {
    val context = LocalContext.current
    val placeholder = LocalLiveVideoPlaceholder.current
    val preview = remember { MutedPreview(placeholder) }
    var visible by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // RESUMED: the screen we came from is gone, and so is its stream.
                Lifecycle.Event.ON_RESUME -> visible = true
                // PAUSE and not STOP: that comes only after a movie has already started.
                Lifecycle.Event.ON_PAUSE -> { visible = false; preview.stop() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            preview.stop()
        }
    }

    val streamId = channel?.streamId
    LaunchedEffect(streamId, visible, vm.userInfo) {
        if (!visible || streamId == null || placeholder != null || !vm.previewAllowed()) {
            preview.stop()
            return@LaunchedEffect
        }
        preview.stop()
        val url = vm.liveUrl(streamId)
        if (url.isBlank()) return@LaunchedEffect
        preview.player = PlayerFactory.create(context).apply {
            // Never heard, so it leaves the audio output of the device alone.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build()
            repeatMode = vm.liveRepeatMode
            addListener(object : Player.Listener {
                private var triedTs = false
                override fun onRenderedFirstFrame() { preview.started = true }
                override fun onPlayerError(error: PlaybackException) {
                    // Same fallback as Live TV; otherwise stay quiet and keep the dusk background.
                    if (!triedTs && url.endsWith(".m3u8")) {
                        triedTs = true
                        setMediaItem(MediaItem.fromUri(url.removeSuffix(".m3u8") + ".ts"))
                        prepare()
                    } else preview.started = false
                }
            })
            setMediaItem(MediaItem.fromUri(url))
            prepare()
            playWhenReady = true
        }
    }
    return preview
}
