package app.parabol.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.ChannelName
import app.parabol.data.EpgListing
import app.parabol.playSingle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Everything on one channel, day by day. It opens at what is on now. */
@Composable
fun EpgScreen(vm: MainViewModel, streamId: Int, onBack: () -> Unit) {
    LaunchedEffect(streamId) { vm.loadFullEpg(streamId) }
    val channel = vm.liveStreams.firstOrNull { it.streamId == streamId }

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        DuskBackground()
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = edge, end = edge, top = if (wide) 20.dp else 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Pill(onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                Spacer(Modifier.width(14.dp))
                if (channel != null) {
                    ChannelLogo(channel, if (wide) 52.dp else 44.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.epg_title), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                    Text(
                        channel?.name?.let(ChannelName::clean).orEmpty(), fontSize = if (wide) 28.sp else 22.sp, letterSpacing = (-0.4).sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            val listings = vm.fullEpg
            when {
                vm.epgLoading || listings == null -> LoadingBox()
                listings.isEmpty() -> EmptyBox(stringResource(R.string.epg_empty))
                else -> Programmes(vm, streamId, listings, wide)
            }
        }
    }
}

@Composable
private fun Programmes(vm: MainViewModel, streamId: Int, listings: List<EpgListing>, wide: Boolean) {
    val context = LocalContext.current
    val nowSeconds = rememberNowSeconds()
    val offset = vm.epgOffsetHours
    val sorted = remember(listings) { listings.sortedBy { it.startSeconds(0) } }
    val days = remember(sorted, offset) {
        val format = SimpleDateFormat("EEEE d MMMM", Locale.getDefault())
        sorted.map { format.format(Date(it.startSeconds(offset) * 1000)).replaceFirstChar(Char::uppercase) }
    }
    val archive = remember(streamId, vm.lineup) { vm.catchupChannel(streamId) }
    // Open at the programme that is on now, instead of days in the past.
    val nowIndex = remember(sorted, offset) { sorted.indexOfFirst { it.stopSeconds(offset) > nowSeconds }.coerceAtLeast(0) }
    val listState = rememberLazyListState(nowIndex)
    val first = rememberFirstItemFocus(ready = true)
    var open by remember(sorted) { mutableStateOf<Int?>(nowIndex) }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = if (wide) WidePadding else 16.dp, end = if (wide) WidePadding else 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(sorted) { index, item ->
            val start = item.startSeconds(offset)
            val stop = item.stopSeconds(offset)
            val isNow = nowSeconds in start until stop
            val isPast = stop <= nowSeconds
            val back = archive?.takeIf { isPast && nowSeconds - start <= it.catchupDurationDays * 86_400L }
            Column {
                if (index == 0 || index == nowIndex || days[index] != days[index - 1]) Text(
                    days[index], fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 8.dp)
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        // A past programme starts at once; any other one shows all of its description.
                        .tvClickable(cornerRadius = 12, focusRequester = first.takeIf { index == nowIndex }) {
                            if (back != null) playSingle(
                                context, vm.catchupUrl(back.streamId, item.start, start, ((stop - start) / 60).toInt().coerceAtLeast(1)), item.title
                            ) else open = if (open == index) null else index
                        }
                        .background(if (isNow) LiveBlock else PillFill.copy(alpha = if (isPast) 0.35f else 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .animateContentSize()
                ) {
                    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isPast && back == null) 0.6f else 1f)
                    Text(
                        formatEpochTime(start), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        color = if (isNow) MaterialTheme.colorScheme.primary else ink, modifier = Modifier.width(56.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (isNow) {
                            Text(
                                stringResource(R.string.epg_now) + " · " + timeRange(item, offset), fontSize = 13.sp,
                                color = ink.copy(alpha = 0.8f), modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                            )
                            ProgrammeProgress(item, offset, nowSeconds, Modifier.fillMaxWidth())
                        }
                        if (item.description.isNotBlank()) Text(
                            item.description, fontSize = 13.sp, lineHeight = 18.sp, color = ink.copy(alpha = ink.alpha * 0.75f),
                            maxLines = if (open == index) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = if (isNow) 8.dp else 3.dp)
                        )
                        if (back != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Replay, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.catchup_watch), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
