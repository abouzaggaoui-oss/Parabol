package app.parabol.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.data.Category

/** The four main screens; [route] is the navigation route. */
enum class MainTab(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    HOME("home", R.string.tab_home, Icons.Default.Home),
    LIVE("live", R.string.tab_live, Icons.Default.LiveTv),
    MOVIES("movies", R.string.tab_movies, Icons.Default.Movie),
    SERIES("series", R.string.tab_series, Icons.Default.VideoLibrary)
}

/** Distance from the screen edge on wide screens (TVs may cut off the outer few percent). */
val WidePadding = 48.dp

/** What the remote points at is always filled white; the accent colour only marks what is selected or on now. */
val FocusFill = Color(0xFFF4F2EE)
val FocusInk = Color(0xFF0B0C14)
val PillFill = Color(0xD134314A)

/** True while [this] has the focus of a remote or keyboard (never on a touch screen). */
@Composable
fun InteractionSource.isRemoteFocused(): Boolean {
    val focused by collectIsFocusedAsState()
    return focused && LocalInputModeManager.current.inputMode == InputMode.Keyboard
}

/** Rounded button used on top of the video: white when focused, accent colour when [selected] or [primary]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Pill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    selected: Boolean = false,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null
) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val container = when {
        focused -> FocusFill
        selected || primary -> MaterialTheme.colorScheme.primary
        else -> PillFill
    }
    val ink = if (focused || selected || primary) FocusInk else MaterialTheme.colorScheme.onSurface
    Row(
        modifier
            .heightIn(min = if (primary) 48.dp else 40.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(CircleShape)
            .background(container)
            .combinedClickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (text == null) 11.dp else 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, contentDescription, tint = ink, modifier = Modifier.size(18.dp))
        if (text != null) Text(
            text, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Top navigation on TV and tablet: logo, the main screens, account, settings and the clock. */
@Composable
fun TopNav(vm: MainViewModel, current: MainTab, nowSeconds: Long, onOpen: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = WidePadding, end = WidePadding, top = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painterResource(R.drawable.ic_logo),
            contentDescription = "Parabol",
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.width(16.dp))
        MainTab.entries.forEach { tab -> TopNavItem(tab, tab == current) { onOpen(tab.route) } }
        Spacer(Modifier.weight(1f))
        Pill(
            onClick = { onOpen("search") }, icon = Icons.Default.Search,
            contentDescription = stringResource(R.string.search_open)
        )
        Spacer(Modifier.width(8.dp))
        vm.activeProfile?.name?.let { name ->
            Pill(
                onClick = { onOpen("accounts") }, text = name, icon = Icons.Default.Person,
                modifier = Modifier.widthIn(max = 200.dp)
            )
            Spacer(Modifier.width(8.dp))
        }
        Pill(
            onClick = { onOpen("settings") }, icon = Icons.Default.Settings,
            contentDescription = stringResource(R.string.tab_settings)
        )
        ClockText(nowSeconds, Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun TopNavItem(tab: MainTab, current: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    Box(
        Modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(if (focused) FocusFill else Color.Transparent)
            .clickable(interactionSource = source, indication = LocalIndication.current, onClick = onClick)
            .semantics { selected = current }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(tab.label),
            fontSize = 17.sp,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
            color = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface.copy(alpha = if (current) 1f else 0.85f)
        )
        if (current && !focused) Box(
            Modifier
                .align(Alignment.BottomCenter)
                .size(22.dp, 3.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
        )
    }
}

/** Bottom navigation on a phone. */
@Composable
fun BottomNav(current: MainTab, onOpen: (String) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
        MainTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == current,
                onClick = { onOpen(tab.route) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent
                )
            )
        }
    }
}

/** Title row of a main screen on a phone. */
@Composable
fun PhoneTitleBar(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp).height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/**
 * The groups as a row of chips. Accounts can have hundreds of groups, so the first button opens
 * the whole list (with search); the second one searches inside the current group.
 */
@Composable
fun GroupChips(
    groups: List<Category>,
    counts: Map<String?, Int>,
    favoritesCount: Int,
    selectedId: String?,
    onSelect: (String) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    searchHint: String,
    edge: Dp
) {
    var listOpen by remember { mutableStateOf(false) }
    var searchOpen by remember(selectedId) { mutableStateOf(query.isNotEmpty()) }
    val state = rememberLazyListState()
    LaunchedEffect(selectedId, groups) {
        // Two buttons and Favorites come first; keep one chip in front of the selected one visible.
        val index = groups.indexOfFirst { it.categoryId == selectedId }
        state.scrollToItem(if (index < 3) 0 else index + 2)
    }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = edge),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "all") {
            Pill(onClick = { listOpen = true }, icon = Icons.Default.GridView, contentDescription = stringResource(R.string.search_groups))
        }
        item(key = "search") {
            Pill(
                onClick = { if (searchOpen) onQueryChange(""); searchOpen = !searchOpen },
                icon = Icons.Default.Search, contentDescription = searchHint, selected = searchOpen
            )
        }
        item(key = FAVORITES_GROUP) {
            Pill(
                onClick = { onSelect(FAVORITES_GROUP) }, icon = Icons.Default.Star,
                text = stringResource(R.string.tab_favorites), selected = selectedId == FAVORITES_GROUP
            )
        }
        items(groups, key = { it.categoryId }) { group ->
            Pill(
                onClick = { onSelect(group.categoryId) }, text = group.categoryName,
                selected = selectedId == group.categoryId, modifier = Modifier.widthIn(max = 260.dp)
            )
        }
    }
    if (searchOpen) {
        val field = remember { FocusRequester() }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text(searchHint) },
            singleLine = true,
            modifier = Modifier
                .padding(start = edge, end = edge, top = 8.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .focusRequester(field)
                .tvTextField()
        )
        LaunchedEffect(Unit) { field.requestAfterLayout() }
    }
    if (listOpen) GroupsDialog(groups, counts, favoritesCount, selectedId, onDismiss = { listOpen = false }) {
        listOpen = false
        onSelect(it)
    }
}

/** All groups with search, as a panel along the left edge. */
@Composable
private fun GroupsDialog(
    groups: List<Category>,
    counts: Map<String?, Int>,
    favoritesCount: Int,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    // A dialog is its own window and would go back to the density the TV reports (see TvScale).
    val density = LocalDensity.current
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides density) {
            var query by remember { mutableStateOf("") }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestAfterLayout() }
            Row(Modifier.fillMaxSize()) {
                Surface(
                    Modifier.widthIn(max = 340.dp).fillMaxWidth(0.85f).fillMaxHeight(),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    GroupsPanel(
                        modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                        groups = if (query.isBlank()) groups else groups.filter { it.categoryName.contains(query, ignoreCase = true) },
                        counts = counts,
                        favoritesCount = favoritesCount,
                        selectedId = selectedId,
                        onSelect = onSelect,
                        query = query,
                        onQueryChange = { query = it },
                        focusRequester = focus
                    )
                }
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(
                        interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss
                    )
                )
            }
        }
    }
}

/** Darkens the video behind the menus so text on it stays readable. [strong] for the guide. */
@Composable
fun VideoScrim(strong: Boolean) {
    val vertical = if (strong) arrayOf(0f to 0.60f, 0.15f to 0.30f, 0.42f to 0.86f, 0.60f to 0.96f)
        else arrayOf(0f to 0.60f, 0.20f to 0.08f, 0.36f to 0.12f, 0.80f to 0.90f, 1f to 1f)
    fun dark(a: Float) = NightBg.copy(alpha = a)
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(0f to dark(0.75f), 0.6f to dark(0f)))
            .background(
                Brush.verticalGradient(
                    *vertical.map { (stop, a) -> stop to dark(a) }.toTypedArray()
                )
            )
    )
}

/** Dusk colors behind Home and Live TV when there is no video playing. */
@Composable
fun DuskBackground() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color(0xFF1B2450), 0.4f to Color(0xFF4A2F58), 0.75f to NightBg
            )
        )
    )
}
