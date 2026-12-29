package app.parabol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R

enum class BrowseType { MOVIES, SERIES }

/** One poster in the Movies/Series grid, independent of whether it is a movie or a series. */
private data class BrowseItem(
    val id: Int,
    val name: String,
    val image: String?,
    val categoryId: String?,
    val favoriteKey: String
)

/** Movies and Series: the groups as chips with a poster grid underneath. */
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
    val gridState = rememberLazyGridState()

    val categories = if (isMovies) vm.vodCategories else vm.seriesCategories
    val groups = remember(categories, vm.hiddenGroups) {
        if (isMovies) vm.filterVodCategories("") else vm.filterSeriesCategories("")
    }
    val allItems = remember(vm.vodStreams, vm.seriesList, type) {
        if (isMovies) vm.vodStreams.map {
            BrowseItem(it.streamId, it.name, it.streamIcon, it.categoryId, "vod:${it.streamId}")
        } else vm.seriesList.map {
            BrowseItem(it.seriesId, it.name, it.cover, it.categoryId, "series:${it.seriesId}")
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
    val items = remember(groupItems, titleQuery) {
        if (titleQuery.isBlank()) groupItems
        else groupItems.filter { it.name.contains(titleQuery, ignoreCase = true) }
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
            Row(Modifier.padding(start = edge, end = edge, top = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.Bottom) {
                Text(
                    groupTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    stringResource(R.string.count_titles, items.size), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 2.dp)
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
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(items, key = { _, item -> item.favoriteKey }) { index, item ->
                            PosterCard(
                                title = item.name,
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
