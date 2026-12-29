package app.parabol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.Episode
import app.parabol.data.MediaQuality
import app.parabol.data.TitleInfo
import app.parabol.data.TitleText
import app.parabol.data.Watching
import app.parabol.playQueue
import app.parabol.player.QualityProbe
import java.util.Locale

/** Small labels such as "Full HD" and "Dolby Digital 5.1". */
@Composable
fun QualityLabels(quality: MediaQuality?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        quality?.labels.orEmpty().forEach { QualityLabel(it) }
    }
}

@Composable
private fun QualityLabel(text: String) = Text(
    text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, color = Color.White.copy(alpha = 0.9f),
    modifier = Modifier
        .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(5.dp))
        .padding(horizontal = 7.dp, vertical = 2.dp)
)

/** Picture and sound of a file: [listed] by the provider, or else read from the file itself. */
private class FileQuality(val quality: MediaQuality?, val reading: Boolean, val stop: () -> Unit)

@Composable
private fun rememberFileQuality(vm: MainViewModel, url: String?, listed: MediaQuality?, loading: Boolean): FileQuality {
    val context = LocalContext.current
    val inScreenshot = LocalLiveVideoPlaceholder.current != null
    val probe = remember { QualityProbe() }
    var read by remember(url) { mutableStateOf<MediaQuality?>(null) }
    // Both have to be known; some providers list only the picture.
    val complete = listed?.video != null && listed.audio != null
    val wanted = !loading && !complete && !url.isNullOrBlank() && !inScreenshot && vm.connectionFree()
    var reading by remember(url, wanted) { mutableStateOf(wanted) }
    LaunchedEffect(url, wanted) {
        if (wanted) { read = probe.read(context, url!!); reading = false }
    }
    DisposableEffect(Unit) { onDispose { probe.stop() } }
    return FileQuality(read ?: listed, reading, probe::stop)
}

/** What a movie is about, before it starts playing. [onAnother] is there for a movie picked at random. */
@Composable
fun MovieDetailScreen(vm: MainViewModel, streamId: Int, onAnother: (() -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    val movie = remember(vm.vodStreams, streamId) { vm.vodStreams.firstOrNull { it.streamId == streamId } }
    LaunchedEffect(streamId, movie != null) { if (movie != null) vm.loadMovieInfo(streamId) }
    if (movie == null) { LoadingBox(); return }

    // Until this movie is loaded, don't show what belonged to the previous one.
    val info = vm.movieInfo.takeIf { vm.movieInfoId == streamId }
    val started = vm.watching.firstOrNull { it.key == "vod:$streamId" }?.takeIf { it.positionMs > 0 }
    val item = remember(movie) { vm.movieItem(movie.streamId, movie.name, movie.streamIcon, movie.containerExtension) }
    val file = rememberFileQuality(vm, item.url, info?.quality, vm.movieInfoLoading || vm.movieInfoId != streamId)
    val play = { fromStart: Boolean ->
        file.stop()
        playQueue(context, listOf(item), 0, fromStart)
    }
    TitlePage(
        title = TitleText.clean(movie.name),
        image = movie.streamIcon,
        info = info ?: TitleInfo(score = movie.rating?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10 }),
        quality = file.quality,
        readingQuality = file.reading,
        loading = vm.movieInfoLoading,
        playText = when {
            started == null -> stringResource(R.string.title_play)
            started.minutesLeft > 0 -> stringResource(R.string.home_continue) + " · " +
                stringResource(R.string.watching_minutes_left, started.minutesLeft)
            else -> stringResource(R.string.home_continue)
        },
        onPlay = { play(false) },
        onFromStart = if (started != null) ({ play(true) }) else null,
        favorite = vm.isFavorite("vod:$streamId"),
        onToggleFavorite = { vm.toggleFavorite("vod:$streamId") },
        onAnother = onAnother,
        onBack = onBack
    )
}

@Composable
fun SeriesDetailScreen(vm: MainViewModel, seriesId: Int, onAnother: (() -> Unit)? = null, onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(seriesId) { vm.loadSeriesInfo(seriesId) }

    val response = vm.seriesInfo
    if (vm.seriesInfoLoading) {
        LoadingBox()
        return
    }
    if (response == null) {
        ErrorBox(text = stringResource(R.string.load_failed), onRetry = { vm.loadSeriesInfo(seriesId) })
        return
    }
    val listed = remember(vm.seriesList, seriesId) { vm.seriesList.firstOrNull { it.seriesId == seriesId } }
    val seasons = remember(response) { response.seasonsInOrder() }
    val info = remember(response) { TitleInfo.ofSeries(response.info) }
    /** The provider lists picture and sound per episode. */
    val episodeInfo = remember(response) {
        seasons.flatMap { it.second }.associate { it.id to TitleInfo.of(it.info) }
    }
    val pictures = remember(episodeInfo) { episodeInfo.values.any { it?.image != null } }
    val going = vm.watching.firstOrNull { it.key == "series:$seriesId" && episodeInfo.containsKey(it.episodeId) }
    val nextId = going?.episodeId ?: seasons.firstNotNullOfOrNull { it.second.firstOrNull() }?.id
    val nextNumber = seasons.firstNotNullOfOrNull { (season, list) ->
        list.firstOrNull { it.id == nextId }?.let { season to it.episodeNumber }
    }
    val queue = remember(response, listed) { vm.episodeItems(seriesId) }
    val file = rememberFileQuality(
        vm, queue.firstOrNull { it.watching?.episodeId == nextId }?.url, episodeInfo[nextId]?.quality, loading = false
    )
    val play = { id: String? ->
        file.stop()
        playQueue(context, queue, queue.indexOfFirst { it.watching?.episodeId == id })
    }
    TitlePage(
        title = TitleText.clean(listed?.name ?: response.info?.name.orEmpty()),
        image = listed?.cover ?: response.info?.cover,
        info = (info ?: TitleInfo()).let { it.copy(plot = it.plot ?: listed?.plot) },
        quality = file.quality,
        readingQuality = file.reading,
        loading = false,
        playText = stringResource(if (going != null) R.string.home_continue else R.string.title_play) +
            nextNumber?.let { " · " + stringResource(R.string.watching_episode, it.first, it.second) }.orEmpty(),
        onPlay = if (nextId != null) ({ play(nextId) }) else null,
        onFromStart = null,
        favorite = vm.isFavorite("series:$seriesId"),
        onToggleFavorite = { vm.toggleFavorite("series:$seriesId") },
        onAnother = onAnother,
        onBack = onBack,
        compact = true
    ) { edge ->
        seasons.forEach { (season, episodes) ->
            item(key = "season-$season") {
                Text(
                    stringResource(R.string.season, season) + "  ·  ${episodes.size} " + stringResource(R.string.episodes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = edge, end = edge, top = 20.dp, bottom = 4.dp)
                )
            }
            item(key = "episodes-$season") {
                EpisodeTiles(episodes, episodeInfo, pictures, going, edge) { play(it.id) }
            }
        }
    }
}

/** Scrolls a bit further than the focused item itself, so its enlarged edge isn't cut off by the screen. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.scrollMargin(horizontal: Dp, vertical: Dp): Modifier {
    val x = with(LocalDensity.current) { horizontal.toPx() }
    val y = with(LocalDensity.current) { vertical.toPx() }
    return bringIntoViewResponder(remember(x, y) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect) =
                Rect(localRect.left - x, localRect.top - y, localRect.right + x, localRect.bottom + y)
            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
        }
    })
}

/** One season: a tile per episode, from left to right. Starts at the episode the user is at. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun EpisodeTiles(
    episodes: List<Episode>,
    info: Map<String, TitleInfo?>,
    pictures: Boolean,
    going: Watching?,
    edge: Dp,
    onPlay: (Episode) -> Unit
) {
    val current = episodes.indexOfFirst { it.id == going?.episodeId }
    val list = rememberLazyListState(current.coerceAtLeast(0))
    /** Where the remote was in this row; it returns there when coming from above or below. */
    var target by rememberSaveable { mutableIntStateOf(current.coerceAtLeast(0)) }
    val targetFocus = remember { FocusRequester() }
    val plots = remember(episodes, info) { episodes.any { info[it.id]?.plot != null } }
    LazyRow(
        state = list,
        contentPadding = PaddingValues(horizontal = edge, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .focusProperties {
                enter = {
                    if (list.layoutInfo.visibleItemsInfo.any { it.index == target }) targetFocus else FocusRequester.Default
                }
            }
            .focusGroup()
    ) {
        itemsIndexed(episodes, key = { _, it -> it.id }) { index, episode ->
            EpisodeTile(
                episode, info[episode.id], pictures, plots, going.takeIf { index == current },
                Modifier.scrollMargin(edge, 24.dp).onFocusChanged { if (it.hasFocus) target = index },
                targetFocus.takeIf { index == target }
            ) { onPlay(episode) }
        }
    }
}

@Composable
private fun EpisodeTile(
    episode: Episode, info: TitleInfo?, picture: Boolean, plot: Boolean, going: Watching?,
    modifier: Modifier, focus: FocusRequester?, onClick: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .width(264.dp)
            .tvClickable(cornerRadius = 12, focusRequester = focus, onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        // Fixed sizes, so tiles are equally high and nothing jumps when a picture arrives.
        if (picture) Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surface)) {
            Artwork(info?.smallImage, ContentScale.Crop, Modifier.fillMaxSize(), fallbackText = episode.episodeNumber)
            if (going != null && going.progress > 0f) Box(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Black.copy(alpha = 0.5f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(going.progress).background(MaterialTheme.colorScheme.primary))
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                listOf(episode.episodeNumber, episode.title.orEmpty()).filter { it.isNotBlank() }.joinToString(". "),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val facts = listOfNotNull(info?.minutes?.takeIf { it > 0 }?.let { duration(it) }) + info?.quality?.labels.orEmpty()
            Text(
                facts.joinToString(" · "), fontSize = 13.sp, color = muted, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp)
            )
            if (plot) Text(
                info?.plot.orEmpty(), fontSize = 14.sp, lineHeight = 19.sp, color = muted, minLines = 3, maxLines = 3,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

@Composable
private fun duration(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.duration_minutes, minutes)
    else stringResource(R.string.duration_hours, minutes / 60, minutes % 60)

/** Shared page of a movie and a series: picture, facts, buttons, story and (for a series) [more] below it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TitlePage(
    title: String,
    image: String?,
    info: TitleInfo,
    quality: MediaQuality?,
    readingQuality: Boolean,
    loading: Boolean,
    playText: String,
    onPlay: (() -> Unit)?,
    onFromStart: (() -> Unit)?,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onAnother: (() -> Unit)?,
    onBack: () -> Unit,
    /** Smaller at the top, so there is room for [more]. */
    compact: Boolean = false,
    more: androidx.compose.foundation.lazy.LazyListScope.(edge: androidx.compose.ui.unit.Dp) -> Unit = {}
) {
    val playFocus = rememberFirstItemFocus(ready = true)
    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        if (info.backdrop != null) {
            Artwork(info.backdrop, ContentScale.Crop, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to NightBg.copy(alpha = 0.92f), 1f to NightBg.copy(alpha = 0.6f))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 1f to NightBg)))
        } else DuskBackground()

        val poster: @Composable (Modifier) -> Unit = { modifier ->
            Artwork(
                image ?: info.image, ContentScale.Crop,
                modifier.aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface),
                fallbackText = title
            )
        }
        val facts: @Composable () -> Unit = {
            Text(
                title, fontSize = if (wide) 40.sp else 26.sp, lineHeight = if (wide) 46.sp else 31.sp,
                letterSpacing = (-0.8).sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
            val line = listOfNotNull(info.year, info.minutes.takeIf { it > 0 }?.let { duration(it) }, info.genre)
            if (line.isNotEmpty()) Text(
                line.joinToString("  ·  "), style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)
            )
        }
        val details: @Composable () -> Unit = {
            FlowRow(
                Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                info.score?.let {
                    Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Star, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(R.string.title_score, String.format(Locale.getDefault(), "%.1f", it)),
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 5.dp)
                        )
                    }
                }
                quality?.labels.orEmpty().forEach { QualityLabel(it) }
                if (quality == null && !loading) Text(
                    stringResource(if (readingQuality) R.string.title_quality_reading else R.string.title_quality_unknown), fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                Modifier.padding(top = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onPlay != null) Pill(onClick = onPlay, text = playText, icon = Icons.Default.PlayArrow, primary = true, focusRequester = playFocus)
                if (onFromStart != null) Pill(
                    onClick = onFromStart, text = stringResource(R.string.home_from_start), icon = Icons.Default.Replay,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                if (onAnother != null) Pill(
                    onClick = onAnother, text = stringResource(R.string.surprise_another), icon = Icons.Default.Casino,
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                Pill(
                    onClick = onToggleFavorite, icon = if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
            val story = info.plot
            when {
                story != null -> Text(
                    story, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp,
                    maxLines = if (wide && compact) 3 else if (wide) 7 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 720.dp).padding(top = 20.dp)
                )
                loading -> CircularProgressIndicator(Modifier.padding(top = 20.dp).size(24.dp), strokeWidth = 2.dp)
                else -> Text(
                    stringResource(R.string.title_no_story), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp)
                )
            }
            listOf(R.string.title_director to info.director, R.string.title_cast to info.cast).forEach { (label, names) ->
                if (names != null) Text(
                    stringResource(label, names), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 720.dp).padding(top = 10.dp)
                )
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = if (wide) 24.dp else 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "title") {
                Column(Modifier.padding(horizontal = edge)) {
                    Pill(onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    Spacer(Modifier.height(if (wide) 20.dp else 14.dp))
                    if (wide) Row {
                        poster(Modifier.width(if (compact) 170.dp else 230.dp))
                        Column(Modifier.weight(1f).padding(start = 32.dp)) { facts(); details() }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            poster(Modifier.width(120.dp))
                            Column(Modifier.weight(1f).padding(start = 16.dp)) { facts() }
                        }
                        details()
                    }
                }
            }
            more(edge)
        }
    }
}
