package app.parabol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.TitleOrder
import app.parabol.data.TitleYear

enum class BrowseType { MOVIES, SERIES }

/** One poster in the Movies/Series grid, independent of whether it is a movie or a series. */
private data class BrowseItem(
    val id: Int,
    val name: String,
    val image: String?,
    val categoryId: String?,
    val favoriteKey: String,
    /** What the provider says about the year, if anything. */
    val dates: List<String?>
) {
    val year by lazy(LazyThreadSafetyMode.NONE) { TitleYear.of(name, *dates.toTypedArray()) }

    /** The name, with the year when it is not in there yet. */
    val nameWithYear get() = year?.takeIf { "$it" !in name }?.let { "$name ($it)" } ?: name
}

/** Movies and Series: the groups as chips with a poster grid underneath. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BrowseScreen(
    vm: MainViewModel,
    type: BrowseType,
    onOpen: (String) -> Unit,
    onOpenTitle: (Int) -> Unit,
    initialGroupId: String? = null
) {
    val isMovies = type == BrowseType.MOVIES

    var titleQuery by rememberSaveable { mutableStateOf("") }
    var selectedGroupId by rememberSaveable { mutableStateOf(initialGroupId) }
    var shownGroupId by rememberSaveable { mutableStateOf(initialGroupId) }

    /** The title whose page was opened: coming back, the remote continues there. */
    var openedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val firstItemFocus = remember { FocusRequester() }
    var focusItemsTick by remember { mutableIntStateOf(0) }
    val orderFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()

    val categories = if (isMovies) vm.vodCategories else vm.seriesCategories
    val groups = remember(categories, vm.hiddenGroups) {
        if (isMovies) vm.filterVodCategories("") else vm.filterSeriesCategories("")
    }
    val allItems = remember(vm.vodStreams, vm.seriesList, type) {
        if (isMovies) vm.vodStreams.map {
            BrowseItem(it.streamId, it.name, it.streamIcon, it.categoryId, "vod:${it.streamId}", listOf(it.year))
        } else vm.seriesList.map {
            BrowseItem(it.seriesId, it.name, it.cover, it.categoryId, "series:${it.seriesId}", listOf(it.year, it.releaseDate, it.releaseDate2))
        }
    }
    // distinctBy: some providers list the same title twice, and grid keys must be unique.
    val itemsByGroup = remember(allItems) { allItems.groupBy { it.categoryId }.mapValues { (_, v) -> v.distinctBy { it.favoriteKey } } }
    val counts = remember(itemsByGroup) { itemsByGroup.mapValues { it.value.size } }
    val favorites = remember(allItems, vm.favorites) { allItems.filter { vm.isFavorite(it.favoriteKey) }.distinctBy { it.favoriteKey } }
    val groupItems = when (selectedGroupId) {
        null -> emptyList()
        FAVORITES_GROUP -> favorites
        else -> itemsByGroup[selectedGroupId].orEmpty()
    }
    var order by remember { mutableStateOf(TitleOrder.of(vm.store.titleOrder)) }
    val sorted = remember(groupItems, order) { order.sort(groupItems) { it.year } }
    val items = remember(sorted, titleQuery) {
        if (titleQuery.isBlank()) sorted
        else sorted.filter { it.name.contains(titleQuery, ignoreCase = true) }
    }
    val groupTitle = when (selectedGroupId) {
        null -> ""
        FAVORITES_GROUP -> stringResource(R.string.tab_favorites)
        else -> categories.firstOrNull { it.categoryId == selectedGroupId }?.categoryName ?: ""
    }

    LaunchedEffect(selectedGroupId) {
        // Coming back from a title: keep the search and the place in the grid.
        if (shownGroupId != selectedGroupId) {
            titleQuery = ""
            openedKey = null
            gridState.scrollToItem(0)
            shownGroupId = selectedGroupId
        }
    }
    var shownOrder by rememberSaveable { mutableStateOf(order) }
    LaunchedEffect(order) {
        if (shownOrder != order) {
            openedKey = null
            gridState.scrollToItem(0)
            shownOrder = order
        }
    }
    LaunchedEffect(groups, favorites.isNotEmpty()) {
        if (selectedGroupId == null) {
            selectedGroupId = if (favorites.isNotEmpty()) FAVORITES_GROUP else groups.firstOrNull()?.categoryId
        }
    }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(items.isNotEmpty()) {
        if (items.isNotEmpty() && !focused) {
            focused = true
            firstItemFocus.requestAfterLayout()
        }
    }
    LaunchedEffect(focusItemsTick) { if (focusItemsTick > 0) firstItemFocus.requestAfterLayout() }

    val open: (BrowseItem) -> Unit = { item ->
        openedKey = item.favoriteKey
        onOpenTitle(item.id)
    }

    val nowSeconds = rememberNowSeconds()
    val tab = if (isMovies) MainTab.MOVIES else MainTab.SERIES
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(NightBg)
    ) {
        val wide = maxWidth >= 600.dp
        val edge = if (wide) WidePadding else 16.dp
        Column(Modifier.fillMaxSize()) {
            if (wide) {
                TopNav(vm, tab, nowSeconds, onOpen)
                Spacer(Modifier.height(18.dp))
            } else {
                PhoneTitleBar(stringResource(tab.label))
            }
            GroupChips(
                groups = groups,
                counts = counts,
                favoritesCount = favorites.size,
                selectedId = selectedGroupId,
                onSelect = { id ->
                    selectedGroupId = id
                    openedKey = null
                    focusItemsTick++
                },
                query = titleQuery,
                onQueryChange = { titleQuery = it },
                searchHint = stringResource(R.string.search_titles),
                edge = edge
            )
            Row(Modifier.padding(start = edge, end = edge, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        groupTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        stringResource(R.string.count_titles, items.size), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 12.dp)
                    )
                }
                Pill(
                    onClick = { order = order.next; vm.store.titleOrder = order.name },
                    icon = Icons.AutoMirrored.Filled.Sort, text = stringResource(order.label),
                    contentDescription = stringResource(R.string.order_title), focusRequester = orderFocus
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (items.isEmpty()) {
                    EmptyBox(
                        stringResource(
                            if (selectedGroupId == FAVORITES_GROUP && titleQuery.isBlank()) R.string.favorites_empty
                            else R.string.no_results
                        )
                    )
                } else {
                    val focusIndex = items.indexOfFirst { it.favoriteKey == openedKey }.coerceAtLeast(0)
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = if (wide) 140.dp else 104.dp),
                        contentPadding = PaddingValues(start = edge, end = edge, top = 12.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (wide) 16.dp else 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            // Up from the first row always reaches the order button, also when it is far to the right.
                            .focusProperties { exit = { if (it == FocusDirection.Up) orderFocus else FocusRequester.Default } }
                            .focusGroup()
                    ) {
                        itemsIndexed(items, key = { _, item -> item.favoriteKey }) { index, item ->
                            PosterCard(
                                title = if (order == TitleOrder.PROVIDER) item.name else item.nameWithYear,
                                imageUrl = item.image,
                                isFavorite = vm.isFavorite(item.favoriteKey),
                                onToggleFavorite = { vm.toggleFavorite(item.favoriteKey) },
                                onClick = { open(item) },
                                focusRequester = if (index == focusIndex) firstItemFocus else null
                            )
                        }
                    }
                }
            }
            if (!wide) BottomNav(tab, onOpen)
        }
    }
}
