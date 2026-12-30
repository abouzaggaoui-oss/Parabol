package app.parabol.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.Title
import app.parabol.data.HomeRow
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.lazy.itemsIndexed
import app.parabol.data.LiveStream
import app.parabol.data.TitleText
import app.parabol.data.Watching
import app.parabol.playQueue
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Start screen: go on with what you were watching, or pick something like it. Nothing plays here by itself. */
@Composable
fun HomeScreen(vm: MainViewModel, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val nowSeconds = rememberNowSeconds()
    // A series first needs its episode list; [continuing] marks the card meanwhile.
    var continuing by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val continueWith: (Watching) -> Unit = { item ->
        if (continuing == null) scope.launch {
            continuing = item.key
            try {
                val found = vm.continueQueue(item)
                when {
                    found != null -> playQueue(context, found.first, found.second)
                    // Its own screen explains what is wrong and can try again.
                    item.isSeries -> onOpen("seriesDetail/${item.id}")
                    else -> android.widget.Toast.makeText(context, R.string.load_failed, android.widget.Toast.LENGTH_LONG).show()
                }
            } finally {
                continuing = null
            }
        }
    }
    var removing by remember { mutableStateOf<Watching?>(null) }
    LaunchedEffect(vm.vodStreams, vm.seriesList, vm.hiddenGroups, vm.watched, vm.watching, vm.favorites) { vm.updateHome() }
    LaunchedEffect(nowSeconds / 3600) { vm.refreshOldTitles() }

    /** What was opened from here: coming back, the remote continues there. */
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val keys = vm.watching.map { "watching:${it.key}" } + vm.because?.titles.orEmpty().map { "because:${it.key}" } +
        vm.homeRows.flatMap { row -> row.titles.map { "${row.kind}:${it.key}" } }
    val start = opened?.takeIf { it in keys } ?: keys.firstOrNull()
    val first = rememberFirstItemFocus(ready = start != null)
    val focusOf: (String) -> FocusRequester? = { key -> first.takeIf { key == start } }

    /** Counts removals: the remote then goes on to the poster that took its place. */
    var removed by remember { mutableIntStateOf(0) }
    LaunchedEffect(removed) { if (removed > 0) first.requestAfterLayout() }
    removing?.let { item ->
        RemoveWatchingDialog(item, onDismiss = { removing = null }) {
            val index = vm.watching.indexOfFirst { it.key == item.key }
            opened = (vm.watching.getOrNull(index + 1) ?: vm.watching.getOrNull(index - 1))?.let { "watching:${it.key}" }
            vm.removeWatching(item.key)
            removing = null
            removed++
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        DuskBackground()
        Column(Modifier.fillMaxSize()) {
            if (wide) TopNav(vm, MainTab.HOME, nowSeconds, onOpen) else PhoneHeader(onOpen)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                HomeStatus(vm, Modifier.padding(start = edge, end = edge, top = 14.dp))
                var inRow by remember { mutableStateOf(false) }
                RowHeader(stringResource(R.string.watching_title), stringResource(R.string.watching_hold_hint).takeIf { inRow }, edge, top = 20.dp)
                if (vm.watching.isEmpty()) Text(
                    stringResource(R.string.watching_empty), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = edge, end = edge, top = 4.dp, bottom = 8.dp)
                ) else LazyRow(
                    Modifier.onFocusChanged { inRow = it.hasFocus },
                    contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(vm.watching, key = { it.key }) { item ->
                        val key = "watching:${item.key}"
                        WatchingPoster(
                            item, continuing == item.key, if (wide) 176.dp else 150.dp, edge, focusOf(key),
                            onLongClick = { removing = item }
                        ) { opened = key; continueWith(item) }
                    }
                }
                val posters = @Composable { id: String, title: String, titles: List<Title>, numbered: Boolean ->
                    PosterRow(
                        vm, id, title, titles, numbered, wide, edge, focusOf,
                        onOpen = { item ->
                            opened = "$id:${item.key}"
                            onOpen((if (item.key.startsWith("vod:")) "movieDetail/" else "seriesDetail/") + item.key.substringAfter(':'))
                        },
                        onSave = { item ->
                            // A title taken out of the saved ones leaves that row: go on with its neighbor.
                            if (id == HomeRow.Kind.SAVED.name) {
                                val index = titles.indexOf(item)
                                opened = (titles.getOrNull(index + 1) ?: titles.getOrNull(index - 1))?.let { "$id:${it.key}" }
                                removed++
                            }
                            vm.toggleFavorite(item.key)
                        }
                    )
                }
                vm.because?.let { posters("because", stringResource(R.string.because_title, it.title), it.titles, false) }
                vm.homeRows.forEach { row ->
                    key(row.kind) { posters(row.kind.name, stringResource(row.kind.label), row.titles, row.kind == HomeRow.Kind.TOP) }
                }
            }
            if (!wide) BottomNav(MainTab.HOME, onOpen)
        }
    }
}

/** Movies and series to choose from. Holding OK, or a long press, saves one. */
@Composable
private fun PosterRow(
    vm: MainViewModel, id: String, title: String, titles: List<Title>, numbered: Boolean, wide: Boolean, edge: Dp,
    focusOf: (String) -> FocusRequester?, onOpen: (Title) -> Unit, onSave: (Title) -> Unit
) {
    /** The title the remote is on. */
    var current by remember { mutableStateOf<String?>(null) }
    RowHeader(
        title, stringResource(if (current?.let { vm.isFavorite(it) } == true) R.string.saved_remove_hint else R.string.saved_add_hint)
            .takeIf { current != null },
        edge, top = 12.dp
    )
    LazyRow(
        Modifier.onFocusChanged { if (!it.hasFocus) current = null },
        contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        itemsIndexed(titles, key = { _, it -> it.key }) { index, item ->
            Box(Modifier.onFocusChanged { if (it.hasFocus) current = item.key }) {
                PosterTile(
                    TitleText.clean(item.name), item.image, null, if (wide) 150.dp else 128.dp, edge, focusOf("$id:${item.key}"),
                    rank = if (numbered) index + 1 else null, saved = vm.isFavorite(item.key), onLongClick = { onSave(item) }
                ) { onOpen(item) }
            }
        }
    }
}

/** The title of a row; [hint] is only for a remote, and only while it is on the row. */
@Composable
private fun RowHeader(title: String, hint: String?, edge: Dp, top: Dp) =
    Row(Modifier.padding(start = edge, end = edge, top = top, bottom = 4.dp)) {
        RowTitle(title, Modifier.alignByBaseline())
        if (hint != null && LocalInputModeManager.current.inputMode == InputMode.Keyboard) Text(
            hint, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
            modifier = Modifier.padding(start = 14.dp).alignByBaseline()
        )
    }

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

@Composable
private fun RowTitle(text: String, modifier: Modifier) =
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)

@Composable
private fun HomeLogo(channel: LiveStream, size: Dp) = Artwork(
    url = channel.streamIcon, contentScale = ContentScale.Fit,
    modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4))
)

/** A movie or series to go on with: only its poster. A long press offers to remove it from the row. */
@Composable
private fun WatchingPoster(
    item: Watching, busy: Boolean, width: Dp, edge: Dp, focusRequester: FocusRequester?, onLongClick: () -> Unit, onClick: () -> Unit
) {
    val left = if (item.minutesLeft > 0) stringResource(R.string.watching_minutes_left, item.minutesLeft) else null
    // Without a duration this episode hasn't started yet: the one before it is finished.
    val episode = if (!item.isSeries) null else stringResource(
        if (item.durationMs == 0L && item.positionMs == 0L) R.string.watching_episode_next else R.string.watching_episode,
        item.season.orEmpty(), item.episode.orEmpty()
    )
    PosterTile(
        TitleText.clean(item.title), item.image, listOfNotNull(episode, left).joinToString(" · "), width, edge, focusRequester,
        progress = item.progress.takeIf { item.durationMs > 0 }, busy = busy, onLongClick = onLongClick, onClick = onClick
    )
}

/** A poster, optionally with a short [caption]; the [title] only shows when there is no poster to recognize it by. */
@Composable
private fun PosterTile(
    title: String, image: String?, caption: String?, width: Dp, edge: Dp, focusRequester: FocusRequester?,
    progress: Float? = null, busy: Boolean = false, rank: Int? = null, saved: Boolean = false,
    onLongClick: (() -> Unit)? = null, onClick: () -> Unit
) {
    Column(Modifier.width(width)) {
        Box(
            Modifier
                .scrollMargin(edge, 56.dp) // keeps the caption and the title of the row in view
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvClickable(cornerRadius = 12, onLongClick = onLongClick, focusRequester = focusRequester, onClick = onClick)
                .background(MaterialTheme.colorScheme.surface)
                .semantics { contentDescription = title }
        ) {
            Artwork(image, ContentScale.Crop, Modifier.fillMaxSize(), fallbackText = title)
            if (rank != null) Text(
                "$rank", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .background(NightBg.copy(alpha = 0.82f), RoundedCornerShape(bottomEnd = 12.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
            if (saved) Icon(
                Icons.Default.Star, stringResource(R.string.row_saved), tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).background(NightBg.copy(alpha = 0.7f), RoundedCornerShape(50)).padding(4.dp).size(16.dp)
            )
            if (busy) Box(Modifier.fillMaxSize().background(NightBg.copy(alpha = 0.6f)), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            if (progress != null) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.55f))
            ) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
        if (caption != null) Text(
            caption, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), modifier = Modifier.padding(top = 9.dp)
        )
    }
}

@Composable
private fun RemoveWatchingDialog(item: Watching, onDismiss: () -> Unit, onRemove: () -> Unit) {
    val focus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.ignoreHeldKey(),
        title = { Text(stringResource(R.string.account_remove_title, TitleText.clean(item.title))) },
        text = { Text(stringResource(R.string.watching_remove_message)) },
        confirmButton = {
            TextButton(onClick = onRemove, modifier = Modifier.focusRequester(focus)) { Text(stringResource(R.string.account_remove)) }
            LaunchedEffect(Unit) { focus.requestAfterLayout() } // in here: the dialog is laid out later than Home
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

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
            .holdOk({ vm.toggleFavorite("live:${channel.streamId}") }, onClick)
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
