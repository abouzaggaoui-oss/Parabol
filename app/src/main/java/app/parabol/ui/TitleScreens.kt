package app.parabol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import app.parabol.playQueue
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

/** What a movie is about, before it starts playing. */
@Composable
fun MovieDetailScreen(vm: MainViewModel, streamId: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val movie = remember(vm.vodStreams, streamId) { vm.vodStreams.firstOrNull { it.streamId == streamId } }
    LaunchedEffect(streamId, movie != null) { if (movie != null) vm.loadMovieInfo(streamId) }
    if (movie == null) { LoadingBox(); return }

    // Until this movie is loaded, don't show what belonged to the previous one.
    val info = vm.movieInfo.takeIf { vm.movieInfoId == streamId }
    val started = vm.watching.firstOrNull { it.key == "vod:$streamId" }?.takeIf { it.positionMs > 0 }
    val play = { fromStart: Boolean ->
        playQueue(context, listOf(vm.movieItem(movie.streamId, movie.name, movie.streamIcon, movie.containerExtension)), 0, fromStart)
    }
    TitlePage(
        title = movie.name,
        image = movie.streamIcon,
        info = info ?: TitleInfo(score = movie.rating?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10 }),
        quality = info?.quality,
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
        onBack = onBack
    )
}

@Composable
fun SeriesDetailScreen(vm: MainViewModel, seriesId: Int, onBack: () -> Unit) {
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
    val play = { id: String? ->
        val queue = vm.episodeItems(seriesId)
        playQueue(context, queue, queue.indexOfFirst { it.watching?.episodeId == id })
    }
    TitlePage(
        title = listed?.name ?: response.info?.name.orEmpty(),
        image = listed?.cover ?: response.info?.cover,
        info = (info ?: TitleInfo()).let { it.copy(plot = it.plot ?: listed?.plot) },
        quality = episodeInfo[nextId]?.quality,
        loading = false,
        playText = stringResource(if (going != null) R.string.home_continue else R.string.title_play) +
            nextNumber?.let { " · " + stringResource(R.string.watching_episode, it.first, it.second) }.orEmpty(),
        onPlay = if (nextId != null) ({ play(nextId) }) else null,
        onFromStart = null,
        favorite = vm.isFavorite("series:$seriesId"),
        onToggleFavorite = { vm.toggleFavorite("series:$seriesId") },
        onBack = onBack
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
            items(episodes, key = { "ep-${it.id}" }) { episode ->
                EpisodeRow(episode, episodeInfo[episode.id], pictures, Modifier.padding(horizontal = edge)) { play(episode.id) }
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: Episode, info: TitleInfo?, pictures: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
    val facts = listOfNotNull(info?.minutes?.takeIf { it > 0 }?.let { duration(it) }, info?.quality?.video)
    Card(modifier.fillMaxWidth().tvClickable(cornerRadius = 12, onClick = onClick)) {
        Row(
            Modifier.padding(horizontal = if (pictures) 10.dp else 16.dp, vertical = if (pictures) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // The size is fixed, so rows don't jump when a picture arrives.
            if (pictures) Artwork(
                info?.smallImage, ContentScale.Crop,
                Modifier.padding(end = 14.dp).width(if (wide) 168.dp else 112.dp).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp)).background(NightBg),
                fallbackText = episode.episodeNumber
            )
            Text(
                episode.episodeNumber,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(if (pictures && !wide) 24.dp else 36.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    episode.title.orEmpty(), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (pictures && !wide && facts.isNotEmpty()) Text(
                    facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                info?.plot?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (facts.isNotEmpty() && !(pictures && !wide)) Text(
                facts.joinToString(" · "), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp)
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
    loading: Boolean,
    playText: String,
    onPlay: (() -> Unit)?,
    onFromStart: (() -> Unit)?,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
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
                    stringResource(R.string.title_quality_unknown), fontSize = 14.sp,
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
                    maxLines = if (wide) 7 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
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
                        poster(Modifier.width(230.dp))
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
