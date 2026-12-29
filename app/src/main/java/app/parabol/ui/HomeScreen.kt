package app.parabol.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.LiveStream
import app.parabol.data.TitleText
import app.parabol.data.Watching
import app.parabol.playQueue
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Start screen: go on with what you were watching, or be surprised. Nothing plays here by itself. */
@Composable
fun HomeScreen(vm: MainViewModel, onSurprise: (movies: Boolean) -> Unit = {}, onOpen: (String) -> Unit) {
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
    removing?.let { item ->
        RemoveWatchingDialog(item, onDismiss = { removing = null }) { vm.removeWatching(item.key); removing = null }
    }
    val hasMovies = vm.vodStreams.isNotEmpty()
    val hasSeries = vm.seriesList.isNotEmpty()
    val first = rememberFirstItemFocus(ready = vm.watching.isNotEmpty() || hasMovies || hasSeries)

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        DuskBackground()
        Column(Modifier.fillMaxSize()) {
            if (wide) TopNav(vm, MainTab.HOME, nowSeconds, onOpen) else PhoneHeader(onOpen)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                HomeStatus(vm, Modifier.padding(start = edge, end = edge, top = 14.dp))
                RowTitle(stringResource(R.string.watching_title), Modifier.padding(start = edge, top = 20.dp, bottom = 4.dp))
                if (vm.watching.isEmpty()) Text(
                    stringResource(R.string.watching_empty), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(start = edge, end = edge, top = 4.dp, bottom = 8.dp)
                ) else LazyRow(
                    contentPadding = PaddingValues(horizontal = edge, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    itemsIndexed(vm.watching, key = { _, it -> it.key }) { index, item ->
                        WatchingPoster(
                            item, continuing == item.key, if (wide) 176.dp else 150.dp, first.takeIf { index == 0 },
                            onLongClick = { removing = item }
                        ) { continueWith(item) }
                    }
                }
                if (hasMovies || hasSeries) {
                    RowTitle(stringResource(R.string.surprise_title), Modifier.padding(start = edge, top = 12.dp, bottom = 10.dp))
                    Row(
                        Modifier.padding(horizontal = edge).widthIn(max = 620.dp).height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val free = first.takeIf { vm.watching.isEmpty() }
                        if (hasMovies) SurpriseTile(stringResource(R.string.surprise_movie), free, Modifier.weight(1f)) { onSurprise(true) }
                        if (hasSeries) SurpriseTile(stringResource(R.string.surprise_series), free.takeIf { !hasMovies }, Modifier.weight(1f)) { onSurprise(false) }
                    }
                }
            }
            if (!wide) BottomNav(MainTab.HOME, onOpen)
        }
    }
}

@Composable
private fun SurpriseTile(text: String, focusRequester: FocusRequester?, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val ink = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .fillMaxHeight()
            .heightIn(min = 72.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(RoundedCornerShape(14.dp))
            .background(if (focused) FocusFill else PillFill)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Casino, null, tint = if (focused) FocusInk else MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(text, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
    }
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
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = modifier)

@Composable
private fun HomeLogo(channel: LiveStream, size: Dp) = Artwork(
    url = channel.streamIcon, contentScale = ContentScale.Fit,
    modifier = Modifier.size(size).clip(RoundedCornerShape(size / 4))
)

/** A movie or series to go on with: only its poster. A long press offers to remove it from the row. */
@Composable
private fun WatchingPoster(
    item: Watching, busy: Boolean, width: Dp, focusRequester: FocusRequester?, onLongClick: () -> Unit, onClick: () -> Unit
) {
    val title = TitleText.clean(item.title)
    val left = if (item.minutesLeft > 0) stringResource(R.string.watching_minutes_left, item.minutesLeft) else null
    // Without a duration this episode hasn't started yet: the one before it is finished.
    val episode = if (!item.isSeries) null else stringResource(
        if (item.durationMs == 0L && item.positionMs == 0L) R.string.watching_episode_next else R.string.watching_episode,
        item.season.orEmpty(), item.episode.orEmpty()
    )
    Column(Modifier.width(width)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .tvClickable(cornerRadius = 12, onLongClick = onLongClick, focusRequester = focusRequester, onClick = onClick)
                .background(MaterialTheme.colorScheme.surface)
                .semantics { contentDescription = title }
        ) {
            // The name only when there is no poster to recognize it by.
            Artwork(item.image, ContentScale.Crop, Modifier.fillMaxSize(), fallbackText = title)
            if (busy) Box(Modifier.fillMaxSize().background(NightBg.copy(alpha = 0.6f)), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            if (item.durationMs > 0) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.55f))
            ) {
                Box(Modifier.fillMaxWidth(item.progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
            }
        }
        Text(
            listOfNotNull(episode, left).joinToString(" · "), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), modifier = Modifier.padding(top = 9.dp)
        )
    }
}

@Composable
private fun RemoveWatchingDialog(item: Watching, onDismiss: () -> Unit, onRemove: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.account_remove_title, TitleText.clean(item.title))) },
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
