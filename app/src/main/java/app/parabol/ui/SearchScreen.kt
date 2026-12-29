package app.parabol.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.ContentSearch
import app.parabol.data.LiveSession
import app.parabol.data.LiveStream
import app.parabol.data.SeriesStream
import app.parabol.data.VodStream
import app.parabol.isTelevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Results shown per kind; more doesn't help to find something. */
private const val MAX_RESULTS = 30

private class SearchIndex(
    val live: List<ContentSearch.Entry<LiveStream>>,
    val movies: List<ContentSearch.Entry<VodStream>>,
    val series: List<ContentSearch.Entry<SeriesStream>>
) {
    fun find(query: String) = SearchResults(
        query,
        ContentSearch.find(live, query).take(MAX_RESULTS),
        ContentSearch.find(movies, query).take(MAX_RESULTS),
        ContentSearch.find(series, query).take(MAX_RESULTS)
    )
}

private data class SearchResults(
    val query: String,
    val live: List<LiveStream>,
    val movies: List<VodStream>,
    val series: List<SeriesStream>
) {
    val isEmpty get() = live.isEmpty() && movies.isEmpty() && series.isEmpty()
}

/** The device's own speech recognition (it listens and shows its own window), so Parabol needs no microphone permission. */
private fun speechIntent(prompt: String) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
    .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)

private fun canListen(context: Context) = speechIntent("").resolveActivity(context.packageManager) != null

/** Searches channels, movies and series of all visible groups at once, by voice or by typing. */
@Composable
fun SearchScreen(vm: MainViewModel, onOpen: (String) -> Unit, onOpenMovie: (Int) -> Unit, onOpenSeries: (Int) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val nowSeconds = rememberNowSeconds()
    var query by rememberSaveable { mutableStateOf("") }
    /** Alternatives of what was just said; the first one that gives results becomes the query. */
    var spoken by remember { mutableStateOf<List<String>>(emptyList()) }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    /** The lists [results] came from: they may still be loading while the user searches. */
    var searched by remember { mutableStateOf<SearchIndex?>(null) }
    val startFocus = remember { FocusRequester() }
    val resultFocus = remember { FocusRequester() }
    var focusResultsTick by remember { mutableIntStateOf(0) }
    /** Coming back from a title: the remote continues in the results, not at the top. */
    var returning by remember { mutableStateOf(query.isNotEmpty()) }

    // Large lists (tens of thousands of titles) are prepared once, in the background.
    val index by produceState<SearchIndex?>(null, vm.liveStreams, vm.vodStreams, vm.seriesList, vm.hiddenGroups) {
        val live = vm.liveStreams; val movies = vm.vodStreams; val series = vm.seriesList; val hidden = vm.hiddenGroups
        value = withContext(Dispatchers.Default) {
            SearchIndex(
                ContentSearch.index(live.filter { "live:${it.categoryId}" !in hidden }.distinctBy { it.streamId }) { it.name },
                ContentSearch.index(movies.filter { "vod:${it.categoryId}" !in hidden }.distinctBy { it.streamId }) { it.name },
                ContentSearch.index(series.filter { "series:${it.categoryId}" !in hidden }.distinctBy { it.seriesId }) { it.name }
            )
        }
    }
    LaunchedEffect(index, query, spoken) {
        val ready = index ?: return@LaunchedEffect
        if (spoken.isNotEmpty()) {
            val found = withContext(Dispatchers.Default) {
                val tried = spoken.asSequence().map(ready::find)
                tried.firstOrNull { !it.isEmpty } ?: ready.find(spoken.last())
            }
            results = found
            searched = ready
            query = found.query
            spoken = emptyList()
            if (!found.isEmpty) focusResultsTick++
        } else if (query.isBlank()) {
            results = null
        } else if (results?.query != query || searched !== ready) {
            delay(150) // still typing
            results = withContext(Dispatchers.Default) { ready.find(query) }
            searched = ready
            if (returning && results?.isEmpty == false) focusResultsTick++
            returning = false
        }
    }
    LaunchedEffect(focusResultsTick) { if (focusResultsTick > 0) resultFocus.requestAfterLayout() }

    // On TV the remote's own microphone button dictates into the text field. A separate button
    // did nothing there: Google TV accepts the request but never sends back what was said.
    val tv = remember { isTelevision(context) }
    val listen = remember { !tv && canListen(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        spoken = ContentSearch.spokenCandidates(said)
    }
    val prompt = stringResource(R.string.search_voice_prompt)
    val startListening = {
        try {
            launcher.launch(speechIntent(prompt))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.search_voice_missing, Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(Unit) { if (results == null && query.isEmpty()) startFocus.requestAfterLayout() }

    val watch: (LiveStream) -> Unit = { channel ->
        // Channel up/down continues in the channel's own group.
        val group = vm.channelsInCategory(channel.categoryId.orEmpty()).distinctBy { it.streamId }.ifEmpty { listOf(channel) }
        vm.resumeLiveSession = LiveSession(channel.categoryId, group, group.indexOfFirst { it.streamId == channel.streamId }.coerceAtLeast(0))
        vm.resumeFullscreen = true
        onOpen("live")
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = edge, end = edge, top = if (wide) 20.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Pill(onClick = onBack, icon = Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                if (listen) Pill(
                    onClick = startListening, icon = Icons.Default.Mic, primary = true, focusRequester = startFocus,
                    text = if (wide) stringResource(R.string.search_speak) else null,
                    contentDescription = if (wide) null else stringResource(R.string.search_speak)
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.search_everything), maxLines = 1) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        if (results?.isEmpty == false) focusResultsTick++
                    }),
                    modifier = Modifier
                        .weight(1f)
                        .then(if (listen) Modifier else Modifier.focusRequester(startFocus))
                        .tvTextField()
                )
            }
            val found = results
            when {
                found == null -> EmptyBox(stringResource(if (listen) R.string.search_hint_voice else if (tv) R.string.search_hint_remote else R.string.search_hint_typing))
                found.isEmpty -> EmptyBox(stringResource(R.string.search_nothing, found.query))
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
                    if (found.live.isNotEmpty()) {
                        sectionTitle("live", R.string.tab_live, found.live.size, edge)
                        if (wide) item(key = "live") {
                            ResultRow(edge, resultFocus) {
                                items(found.live, key = { it.streamId }) { c -> NowCard(vm, c, nowSeconds) { watch(c) } }
                            }
                        } else items(found.live, key = { "live:${it.streamId}" }) { c -> NowRow(vm, c, nowSeconds, showName = true) { watch(c) } }
                    }
                    if (found.movies.isNotEmpty()) {
                        sectionTitle("movies", R.string.tab_movies, found.movies.size, edge)
                        item(key = "movies") {
                            ResultRow(edge, resultFocus.takeIf { found.live.isEmpty() }) {
                                items(found.movies, key = { it.streamId }) { m ->
                                    ResultPoster(vm, m.name, m.streamIcon, "vod:${m.streamId}", wide) { onOpenMovie(m.streamId) }
                                }
                            }
                        }
                    }
                    if (found.series.isNotEmpty()) {
                        sectionTitle("series", R.string.tab_series, found.series.size, edge)
                        item(key = "series") {
                            ResultRow(edge, resultFocus.takeIf { found.live.isEmpty() && found.movies.isEmpty() }) {
                                items(found.series, key = { it.seriesId }) { s ->
                                    ResultPoster(vm, s.name, s.cover, "series:${s.seriesId}", wide) { onOpenSeries(s.seriesId) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.sectionTitle(key: String, title: Int, count: Int, edge: Dp) = item(key = "title:$key") {
    Row(Modifier.padding(start = edge, end = edge, top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(stringResource(title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Text(
            if (count >= MAX_RESULTS) "$MAX_RESULTS+" else "$count", fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp)
        )
    }
}

@Composable
private fun ResultRow(edge: Dp, focus: FocusRequester?, content: LazyListScope.() -> Unit) = LazyRow(
    contentPadding = PaddingValues(horizontal = edge, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = (if (focus != null) Modifier.focusRequester(focus) else Modifier).focusGroup(),
    content = content
)

@Composable
private fun ResultPoster(vm: MainViewModel, title: String, image: String?, key: String, wide: Boolean, onClick: () -> Unit) =
    Box(Modifier.width(if (wide) 132.dp else 104.dp)) {
        PosterCard(title, image, vm.isFavorite(key), onToggleFavorite = { vm.toggleFavorite(key) }, onClick = onClick)
    }
