package app.parabol

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.parabol.ui.*

// Parabol palette: dusk + the orange from the middle of the logo
val NightBg = Color(0xFF0B0C14)
val NightSurface = Color(0xFF191827)
val NightSurfaceHigh = Color(0xFF2C2A40)
val Accent = Color(0xFFFF6E40)
val TextPrimary = Color(0xFFF4F2EE)
val TextSecondary = Color(0xFFB9B5C4)

internal val ParabolColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF260B04),
    secondary = Accent,
    background = NightBg,
    onBackground = TextPrimary,
    surface = NightSurface,
    onSurface = TextPrimary,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = TextSecondary
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Android 15+ draws apps edge-to-edge; the content is padded by the system bars below.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        coil.Coil.setImageLoader { ParabolImages.create(this) }
        setContent {
            MaterialTheme(colorScheme = ParabolColors, typography = ParabolTypography) {
                Surface(modifier = Modifier.fillMaxSize(), color = NightBg) {
                    androidx.compose.foundation.layout.Box(
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        TvScale { ParabolApp() }
                    }
                }
            }
        }
    }
}

@Composable
fun ParabolApp(vm: MainViewModel = viewModel()) {
    val nav: NavHostController = rememberNavController()
    // The main screens sit next to each other, all on top of Home: back always leads to Home.
    val open: (String) -> Unit = { route ->
        when (route) {
            "accounts" -> nav.navigate("accounts") { popUpTo(nav.graph.id) { inclusive = true } }
            "home" -> nav.popBackStack("home", inclusive = false)
            "settings" -> nav.navigate("settings") { launchSingleTop = true }
            else -> nav.navigate(route) { popUpTo("home"); launchSingleTop = true }
        }
    }

    /** Opens the page of a random movie (or series). */
    val surprise: (Boolean) -> Unit = { movies ->
        vm.surprise(movies)?.let { nav.navigate((if (movies) "movieDetail/" else "seriesDetail/") + it + "?random=true") }
    }

    NavHost(
        navController = nav,
        enterTransition = { fadeIn(tween(200)) },
        exitTransition = { fadeOut(tween(200)) },
        startDestination = if (vm.store.hasCredentials) "accounts" else "login"
    ) {
        composable("login") {
            LoginScreen(vm = vm, onLoggedIn = {
                nav.navigate("accounts") { popUpTo("login") { inclusive = true } }
                nav.navigate("home")
            })
        }
        // Start screen: choose which account to open; Home's back button returns here.
        composable("accounts") {
            AccountsScreen(
                vm = vm,
                onOpen = { id ->
                    vm.switchProfile(id)
                    nav.navigate("home")
                },
                onAdd = { nav.navigate("addAccount") }
            )
        }
        composable("addAccount") {
            LoginScreen(
                vm = vm,
                onLoggedIn = {
                    // The new account is now active: account screen underneath, Home on top.
                    nav.navigate("accounts") { popUpTo(nav.graph.id) { inclusive = true } }
                    nav.navigate("home")
                },
                onBack = { nav.popBackStack() }
            )
        }
        composable("home") {
            HomeScreen(vm = vm, onOpen = open, onSurprise = surprise)
        }
        composable("search") {
            SearchScreen(
                vm = vm,
                onOpen = open,
                onOpenMovie = { id -> nav.navigate("movieDetail/$id") },
                onOpenSeries = { id -> nav.navigate("seriesDetail/$id") },
                onBack = { nav.popBackStack() }
            )
        }
        composable("live") {
            LiveTvScreen(
                vm = vm,
                onOpen = open,
                onOpenGuide = { streamId -> nav.navigate("epg/$streamId") }
            )
        }
        composable("movies") {
            BrowseScreen(vm = vm, type = BrowseType.MOVIES, onOpen = open, onOpenTitle = { id -> nav.navigate("movieDetail/$id") })
        }
        composable("series") {
            BrowseScreen(
                vm = vm,
                type = BrowseType.SERIES,
                onOpen = open,
                onOpenTitle = { id -> nav.navigate("seriesDetail/$id") }
            )
        }
        composable("movieDetail/{streamId}?random={random}") { backStack ->
            val id = backStack.arguments?.getString("streamId")?.toIntOrNull() ?: return@composable
            val random = backStack.arguments?.getString("random") == "true"
            MovieDetailScreen(
                vm = vm, streamId = id, onBack = { nav.popBackStack() },
                onAnother = if (random) ({ nav.popBackStack(); surprise(true) }) else null
            )
        }
        composable("seriesDetail/{seriesId}?random={random}") { backStack ->
            val id = backStack.arguments?.getString("seriesId")?.toIntOrNull() ?: return@composable
            val random = backStack.arguments?.getString("random") == "true"
            SeriesDetailScreen(
                vm = vm, seriesId = id, onBack = { nav.popBackStack() },
                onAnother = if (random) ({ nav.popBackStack(); surprise(false) }) else null
            )
        }
        composable("epg/{streamId}") { backStack ->
            val id = backStack.arguments?.getString("streamId")?.toIntOrNull() ?: return@composable
            EpgScreen(vm = vm, streamId = id)
        }
        composable("settings") {
            ScreenScaffold(
                title = stringResource(R.string.tab_settings),
                onBack = { nav.popBackStack() }
            ) {
                SettingsScreen(
                    vm = vm,
                    onLogout = { nav.navigate("login") { popUpTo(nav.graph.id) { inclusive = true } } },
                    onManageGroups = { nav.navigate("groups") },
                    onLicenses = { nav.navigate("licenses") }
                )
            }
        }
        composable("licenses") {
            ScreenScaffold(title = stringResource(R.string.settings_licenses), onBack = { nav.popBackStack() }) { LicensesScreen() }
        }
        composable("groups") {
            GroupsManagerScreen(vm = vm, onBack = { nav.popBackStack() })
        }
    }
}

/** Plays a single item (movie or catch-up programme) full screen. */
fun playSingle(context: android.content.Context, url: String, title: String) {
    playQueue(context, listOf(PlayerQueue.Item(url, title)), 0)
}

/** Plays a queue full screen (e.g. the episodes of a season). Live TV has its own player. */
fun playQueue(context: android.content.Context, items: List<PlayerQueue.Item>, startIndex: Int, fromStart: Boolean = false) {
    if (items.isEmpty()) return
    PlayerQueue.items = items
    PlayerQueue.startIndex = startIndex.coerceIn(0, items.size - 1)
    PlayerQueue.fromStart = fromStart
    context.startActivity(Intent(context, PlayerActivity::class.java))
}

/** True on Android TV / Google TV. */
fun isTelevision(context: android.content.Context): Boolean {
    val ui = context.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager
    val type = android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
    return ui?.currentModeType == type ||
        (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == type ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

/** Chosen menu size on TV ("small", "normal", "large"); null until read from the store. */
val TvUiSizeState = androidx.compose.runtime.mutableStateOf<String?>(null)

/** Width in dp of the canvas the TV menus are laid out on, per size choice. */
fun tvCanvasWidthDp(size: String): Float = when (size) {
    "small" -> 1280f
    "large" -> 960f
    else -> 1120f
}

/**
 * TVs report very different densities: most give a 960x540 dp screen, but some
 * (often 4K sets) report e.g. 640x360 dp, which makes every menu far too big.
 * On TV we therefore lay out on our own 16:9 canvas (width from the size setting
 * in Settings) and cap an enlarged system font, whatever the set reports.
 */
@Composable
fun TvScale(content: @Composable () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val tv = androidx.compose.runtime.remember { isTelevision(context) }
    if (!tv) { content(); return }
    if (TvUiSizeState.value == null) TvUiSizeState.value = app.parabol.data.Store(context).tvUiSize
    val canvasW = tvCanvasWidthDp(TvUiSizeState.value ?: "normal")
    // Scale from the whole screen, not the space left over: when the on-screen keyboard
    // opens, the content area shrinks, and scaling from that made every menu smaller.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val metrics = context.resources.displayMetrics
    val current = androidx.compose.ui.platform.LocalDensity.current
    val target = androidx.compose.runtime.remember(config, canvasW) {
        val w = maxOf(metrics.widthPixels, metrics.heightPixels).toFloat()
        val h = minOf(metrics.widthPixels, metrics.heightPixels).toFloat()
        if (w > 0 && h > 0) minOf(w / canvasW, h / (canvasW * 9f / 16f)) else current.density
    }
    val density = androidx.compose.ui.unit.Density(
        density = target,
        fontScale = current.fontScale.coerceAtMost(1.1f)
    )
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides density
    ) { content() }
}
