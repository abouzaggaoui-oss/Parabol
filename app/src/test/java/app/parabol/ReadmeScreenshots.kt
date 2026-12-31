package app.parabol

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.parabol.data.Category
import app.parabol.data.EpgListing
import app.parabol.data.LiveSession
import app.parabol.data.LiveStream
import app.parabol.data.Profile
import app.parabol.data.SeriesStream
import app.parabol.data.UserInfo
import app.parabol.data.VodStream
import app.parabol.data.Watching
import app.parabol.ui.BrowseScreen
import app.parabol.ui.AccountsScreen
import app.parabol.ui.BrowseType
import app.parabol.ui.GroupsManagerScreen
import app.parabol.ui.HomeScreen
import app.parabol.ui.LiveTvScreen
import app.parabol.ui.LoginScreen
import app.parabol.ui.SearchScreen
import app.parabol.ui.SettingsScreen
import app.parabol.data.Episode
import app.parabol.data.MediaQuality
import app.parabol.data.SeriesInfoDetail
import app.parabol.data.SeriesInfoResponse
import app.parabol.data.TitleInfo
import app.parabol.ui.LocalArtworkOverride
import app.parabol.ui.LocalLiveQualityPlaceholder
import app.parabol.ui.MovieDetailScreen
import app.parabol.ui.SeriesDetailScreen
import app.parabol.ui.LocalLiveVideoPlaceholder
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

/**
 * Renders the screenshots shown in the README (docs/screenshots).
 *
 * Everything on screen is made up for these images: channel names, programmes, titles, logos
 * and posters are fictional and generated here, so the images contain no third-party content.
 *
 * Run with: ./gradlew :app:recordRoborazziDebug
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
@OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class ReadmeScreenshots {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun demoViewModel(): MainViewModel {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        Demo.apply(vm)
        return vm
    }

    internal fun shoot(name: String, dir: String = "../docs/screenshots", content: @Composable () -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MaterialTheme(colorScheme = ParabolColors, typography = app.parabol.ui.ParabolTypography) {
                Surface(modifier = Modifier.fillMaxSize(), color = NightBg) {
                    CompositionLocalProvider(
                        LocalArtworkOverride provides Demo::artwork,
                        LocalLiveVideoPlaceholder provides { DemoVideo() }
                    ) {
                        TvScale { content() }
                    }
                }
            }
        }
        // Let effects run (group selection, resumed channel, scroll) without real waiting.
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    // ---- TV that reports a small dp screen (e.g. 4K set at 640x360 dp) ----
    // Not part of the README: rendered to build/tvscale to check nothing is cut off.

    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallHome() = shoot("home", "build/tvscale") { HomeScreen(demoViewModel()) {} }

    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallGuide() {
        val vm = demoViewModel()
        vm.lastLiveGroupId = "1"
        shoot("live-guide", "build/tvscale") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallSettings() = shoot("settings", "build/tvscale") {
        SettingsScreen(demoViewModel(), onBack = {}, onLogout = {}, onManageGroups = {}, onLicenses = {})
    }

    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallLogin() = shoot("login", "build/tvscale") { LoginScreen(demoViewModel(), onLoggedIn = {}, onBack = {}) }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneLogin() = shoot("login-phone", "build/tvscale") { LoginScreen(demoViewModel(), onLoggedIn = {}) }

    // ---- Remote control: every main action must be reachable with the D-pad ----

    /** Shows a screen as with a remote (not touch) and returns what [key] presses keys with. */
    private fun withRemote(name: String, content: @Composable () -> Unit): (Key) -> Unit {
        shoot(name, "build/tvscale") {
            val input = LocalInputModeManager.current
            LaunchedEffect(Unit) { input.requestInputMode(InputMode.Keyboard) }
            content()
        }
        return { key ->
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle() // passes the state change on to the composition
            repeat(20) { compose.mainClock.advanceTimeByFrame() }
        }
    }

    /** The login form can be walked through with the remote, from the first field to the last button. */
    @Test
    @Config(qualifiers = TV)
    fun remoteLogin() {
        var cancelled = false
        val press = withRemote("remote-login") { LoginScreen(demoViewModel(), onLoggedIn = {}, onBack = { cancelled = true }) }
        repeat(8) { press(Key.DirectionDown) }
        compose.onRoot().captureRoboImage("build/tvscale/remote-login-end.png")
        press(Key.DirectionCenter)
        assertEquals(true, cancelled)
    }

    /** Every subject and setting is within reach, and going back to the menu keeps the subject. */
    @Test
    @Config(qualifiers = TV)
    fun remoteSettings() {
        val vm = demoViewModel()
        Demo.applyAccounts(vm)
        val opened = mutableListOf<String>()
        val press = withRemote("settings-accounts") {
            SettingsScreen(vm, onBack = { opened += "back" }, onLogout = {}, onManageGroups = { opened += "groups" }, onLicenses = { opened += "licenses" })
        }
        fun snap(name: String) = compose.onRoot().captureRoboImage("build/tvscale/settings-$name.png")
        press(Key.DirectionDown) // movies and series
        press(Key.DirectionRight) // automatic
        press(Key.DirectionRight) // Dutch
        press(Key.DirectionCenter)
        assertEquals("DUTCH", vm.store.subtitles)
        snap("subtitles")
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        press(Key.DirectionDown) // live TV
        val before = vm.store.homeVideo
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, vm.store.ownGroups)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(!before, vm.store.homeVideo)
        snap("live")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, vm.store.useHls)
        press(Key.DirectionLeft)
        press(Key.DirectionLeft) // the menu, still at live TV
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("groups"), opened)
        snap("content")
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        snap("display")
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf("groups", "licenses"), opened)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        snap("about")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneSettings() {
        val vm = demoViewModel()
        Demo.applyAccounts(vm)
        shoot("settings-phone", "build/tvscale") { SettingsScreen(vm, onBack = {}, onLogout = {}, onManageGroups = {}, onLicenses = {}) }
    }

    /** The rows below each other, each with a remote; saving one shows up in the last row. */
    @Test
    @Config(qualifiers = TV)
    fun remoteHomeRows() {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo"
        Demo.apply(vm, watching = Demo.watching)
        assertEquals(app.parabol.data.HomeRow.Kind.values().toList(), vm.homeRows.map { it.kind })
        val opened = mutableListOf<String>()
        val press = withRemote("rows-top") { HomeScreen(vm) { opened += it } }
        press(Key.DirectionDown) // recommended
        settle()
        val key = vm.homeRows.first().titles.first().key
        assertEquals(false, vm.isFavorite(key))
        val hold = { compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter); advanceEventTime(1_200); keyUp(Key.DirectionCenter) }; settle() }
        hold()
        assertEquals(true, vm.isFavorite(key))
        compose.onRoot().captureRoboImage("build/tvscale/rows-saved.png")
        hold()
        assertEquals(false, vm.isFavorite(key))
        press(Key.DirectionDown) // new movies
        press(Key.DirectionCenter)
        assertEquals("movieDetail/" + vm.homeRows[1].titles.first().key.substringAfter(':'), opened.last())
    }

    /** Home is there at once with what it showed last time, and stays when nothing changed. */
    @Test
    fun homeIsKept() {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo"
        Demo.apply(vm, watching = Demo.watching)
        val dir = java.io.File(System.getProperty("java.io.tmpdir"), "home-${System.nanoTime()}")
        val cache = app.parabol.data.ContentCache(dir)
        assertEquals(emptyList<Any>(), cache.loadHome("demo"))
        assertEquals(true, cache.saveHome("demo", vm.homeRows))
        assertEquals(vm.homeRows, cache.loadHome("demo"))
        java.io.File(dir, "demo-home.json").writeText("""[{"kind":"SOMETHING_NEW","titles":[]}]""")
        assertEquals("a row of another version", emptyList<Any>(), cache.loadHome("demo"))
        dir.deleteRecursively()
        val rows = vm.homeRows
        kotlinx.coroutines.runBlocking { vm.updateHome() }
        assertTrue(rows === vm.homeRows)
    }

    /** One account opens by itself; with more there is something to choose. */
    private fun startWith(accounts: Int): MainViewModel {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val store = app.parabol.data.Store(context)
        repeat(accounts) { store.upsertProfile("Account $it", "http://127.0.0.1:9$it", "a", "b") }
        val vm = MainViewModel(context)
        shoot("start-$accounts", "build/tvscale") { ParabolApp(vm) }
        settle()
        return vm
    }

    @Test
    @Config(qualifiers = TV)
    fun startWithOneAccount() {
        val vm = startWith(1)
        assertEquals("Account 0", vm.activeProfile!!.name)
        compose.onNodeWithText("Wie kijkt er?").assertDoesNotExist()
        compose.onNodeWithText("Verder kijken").assertExists()
        compose.onNodeWithText("Account 0").performClick() // to add another one
        settle()
        compose.onNodeWithText("Wie kijkt er?").assertExists()
    }

    @Test
    @Config(qualifiers = TV)
    fun startWithTwoAccounts() {
        val vm = startWith(2)
        assertEquals(false, vm.isLoggedIn)
        compose.onNodeWithText("Wie kijkt er?").assertExists()
        compose.onNodeWithText("Account 1").performClick()
        settle()
        compose.onNodeWithText("Verder kijken").assertExists()
        assertEquals("Account 1", vm.activeProfile!!.name)
    }

    /** Without anything watched yet the remote starts on the first row that has something. */
    @Test
    @Config(qualifiers = TV)
    fun remoteHome() {
        val opened = mutableListOf<String>()
        val press = withRemote("remote-home") { HomeScreen(demoViewModel()) { opened += it } }
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(1, opened.size)
    }

    @Test
    fun suggestionsSkipHiddenGroups() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching)
        val recommended = { vm.homeRows.first { it.kind == app.parabol.data.HomeRow.Kind.RECOMMENDED }.titles }
        assertEquals(15, recommended().size)
        assertTrue(recommended().all { it.key.startsWith("vod:") && it.key != "vod:2001" })
        Demo.apply(vm, watching = Demo.watching, hidden = setOf("vod:m1"))
        assertTrue(recommended().none { it.group == "vod:m1" })
    }

    @Test
    @Config(qualifiers = TV)
    fun remoteGuide() {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo" // the last channel is remembered per account
        vm.lastLiveGroupId = "1"
        val opened = mutableListOf<String>()
        val press = withRemote("remote-guide") { LiveTvScreen(vm, onOpen = { opened += it }, onOpenGuide = {}) }
        press(Key.DirectionDown)
        compose.onRoot().captureRoboImage("build/tvscale/remote-guide-down.png")
        press(Key.DirectionCenter) // full screen, and remembered as last channel
        assertEquals("1" to 1001, vm.store.getLastChannel())
        compose.onRoot().captureRoboImage("build/tvscale/remote-full.png")
        press(Key.DirectionUp) // zap to the next channel
        assertEquals("1" to 1002, vm.store.getLastChannel())
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        repeat(20) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().captureRoboImage("build/tvscale/remote-guide-back.png")
        assertEquals(emptyList<String>(), opened)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(listOf("home"), opened)
    }

    /** After zapping, the list is at the channel that was on, also when its video stops with the full screen. */
    private fun zapAndBack(video: Boolean) {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo"
        vm.store.homeVideo = video
        vm.lastLiveGroupId = "1"
        val name = { vm.lineup.channels.first { it.streamId == vm.store.getLastChannel()!!.second }.name }
        val press = withRemote("zap-$video") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
        val back = { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle() }
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionUp) }
        val zapped = name()
        back()
        compose.onRoot().captureRoboImage("build/tvscale/zap-$video-back.png")
        compose.onNode(androidx.compose.ui.test.isFocused()).assert(androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(zapped)) or androidx.compose.ui.test.hasText(zapped))
        press(Key.DirectionDown) // and goes on from there
        press(Key.DirectionCenter)
        assertTrue(name() != zapped)
        vm.store.homeVideo = true
    }

    @Test
    @Config(qualifiers = TV)
    fun zapAndBackWithVideo() = zapAndBack(true)

    @Test
    @Config(qualifiers = TV)
    fun zapAndBackWithoutVideo() = zapAndBack(false)

    @Test
    @Config(qualifiers = TV)
    fun guideWithoutVideo() {
        val vm = demoViewModel()
        vm.store.homeVideo = false
        vm.lastLiveGroupId = "1"
        withRemote("guide-calm") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    @Config(qualifiers = TV)
    fun remoteLicenses() {
        val press = withRemote("licenses") { app.parabol.ui.LicensesScreen() }
        compose.onNodeWithText("Source code: https://github.com/abouzaggaoui-oss/Parabol").assertExists()
        repeat(16) { press(Key.DirectionDown) }
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertExists()
        compose.onRoot().captureRoboImage("build/tvscale/licenses-down.png")
    }

    // ---- Continue watching ----

    @Test
    @Config(qualifiers = TV)
    fun remoteContinueWatching() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching)
        val opened = mutableListOf<String>()
        val press = withRemote("watching-tv") { HomeScreen(vm) { opened += it } }
        press(Key.DirectionRight) // starts on the first poster
        press(Key.DirectionCenter) // the series can't be loaded here, so its own screen opens
        settle()
        assertEquals(listOf("seriesDetail/3002"), opened)
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        settle()
        val started = org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity
        assertEquals(PlayerActivity::class.java.name, started.component!!.className)
        assertEquals("vod:2001", PlayerQueue.items.single().watching!!.key)
        press(Key.DirectionDown)
        settle()
        compose.onRoot().captureRoboImage("build/tvscale/watching-tv-below.png")
        press(Key.DirectionCenter)
        assertEquals("movieDetail/" + vm.homeRows.first().titles.first().key.removePrefix("vod:"), opened.last())
    }

    /** Holding OK asks to remove a title; letting go of the button must not answer that question. */
    @Test
    @Config(qualifiers = TV)
    fun remoteRemoveWatching() {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo"
        Demo.apply(vm, watching = Demo.watching)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(false) // also for the dialog
        val opened = mutableListOf<String>()
        val press = withRemote("watching-hold") { HomeScreen(vm) { opened += it } }
        press(Key.DirectionRight)
        compose.onAllNodes(androidx.compose.ui.test.isRoot())[0].performKeyInput {
            keyDown(Key.DirectionCenter); advanceEventTime(1_200); keyUp(Key.DirectionCenter)
        }
        settle()
        compose.onNodeWithText("Dossier Delta verwijderen?").assertExists()
        assertEquals(emptyList<String>(), opened)
        assertEquals(3, vm.watching.size)
        // Still held while the question appears: its last repeats and the release arrive there.
        val question = compose.onAllNodes(androidx.compose.ui.test.isRoot())[1]
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        fun send(action: Int, repeat: Int) = compose.runOnUiThread {
            dialog.dispatchKeyEvent(android.view.KeyEvent(0, 0, action, android.view.KeyEvent.KEYCODE_DPAD_CENTER, repeat))
        }
        compose.onNodeWithText("Verwijderen").assertIsFocused()
        send(android.view.KeyEvent.ACTION_DOWN, 5)
        send(android.view.KeyEvent.ACTION_UP, 0)
        settle()
        assertEquals(3, vm.watching.size)
        question.captureRoboImage("build/tvscale/watching-remove.png")
        send(android.view.KeyEvent.ACTION_DOWN, 0)
        send(android.view.KeyEvent.ACTION_UP, 0)
        settle()
        assertEquals(listOf("vod:2001", "series:3009"), vm.store.getWatching().map { it.key })
        compose.onNodeWithContentDescription("Recherche Noord").assertIsFocused() // took its place
        press(Key.DirectionLeft)
        press(Key.DirectionCenter) // a short press still plays
        settle()
        assertEquals(PlayerActivity::class.java.name, org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity.component!!.className)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneContinueWatching() {
        val vm = demoViewModel()
        vm.store.activeProfileId = "demo"
        Demo.apply(vm, watching = Demo.watching)
        shoot("watching-phone", "build/tvscale") { HomeScreen(vm) {} }
        val others = vm.homeRows.sumOf { row -> row.titles.count { it.key == "vod:2001" } }
        compose.onAllNodesWithContentDescription("Stad van Glas")[0].performTouchInput { longClick() }
        settle()
        compose.onNodeWithText("Verwijderen").performClick()
        settle()
        compose.onAllNodesWithContentDescription("Stad van Glas").assertCountEquals(others) // only in the other rows
        assertEquals(listOf("series:3002", "series:3009"), vm.store.getWatching().map { it.key })
    }

    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallContinueWatching() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching)
        shoot("watching-tv-small", "build/tvscale") { HomeScreen(vm) {} }
    }

    /** With the built-in demo account: from the stored episode to the queue the player gets, and back to Home. */
    @Test
    fun continueSeriesOfDemoAccount() {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        val id = vm.store.upsertProfile("Demo", "demo", "demo", "demo").id
        vm.switchProfile(id)
        val loop = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        fun until(what: () -> Boolean) { repeat(200) { if (!what()) { Thread.sleep(20); loop.idle() } }; assertEquals(true, what()) }
        until { vm.seriesList.isNotEmpty() }
        val seriesId = vm.seriesList.first().seriesId
        vm.loadSeriesInfo(seriesId)
        until { vm.seriesInfo != null }
        val second = vm.episodeItems(seriesId)[1].watching!!
        assertEquals(vm.seriesList.first().name, second.title)

        // As the player does it: Home hears about it through the stored list.
        vm.store.setWatching(listOf(second))
        until { vm.watching == listOf(second) }
        val found = kotlinx.coroutines.runBlocking { vm.continueQueue(second) }!!
        assertEquals(1, found.second)
        assertEquals(second, found.first[1].watching)
        assertEquals(null, kotlinx.coroutines.runBlocking { vm.continueQueue(second.copy(episodeId = "gone")) })
        vm.removeProfile(id)
        assertEquals(emptyList<Watching>(), vm.watching)
    }

    // ---- Search by voice ----

    /** Gives the test device a speech recognition app; without one the button isn't shown. */
    private fun installSpeechRecognition() {
        val pm = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>().packageManager)
        val name = android.content.ComponentName("test.speech", "test.speech.Listen")
        pm.addActivityIfNotPresent(name)
        pm.addIntentFilterForActivity(name, android.content.IntentFilter(SPEECH).apply { addCategory(android.content.Intent.CATEGORY_DEFAULT) })
    }

    /** Lets the search, which runs in the background, finish. */
    private fun settle() = repeat(15) {
        Thread.sleep(20)
        compose.waitForIdle()
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
    }

    /** The speech recognition app answers with what it heard. */
    private fun answer(vararg heard: String) {
        val shadow = org.robolectric.Shadows.shadowOf(compose.activity)
        val request = shadow.nextStartedActivityForResult.intent
        assertEquals(SPEECH, request.action)
        compose.runOnUiThread {
            shadow.receiveResult(
                request, android.app.Activity.RESULT_OK,
                android.content.Intent().putStringArrayListExtra("android.speech.extra.RESULTS", arrayListOf(*heard))
            )
        }
        settle()
    }

    /** On TV the remote's own microphone fills the text field, so there is no button to speak. */
    @Test
    @Config(qualifiers = TV)
    fun remoteSearch() {
        installSpeechRecognition()
        val vm = demoViewModel()
        val opened = mutableListOf<String>()
        val press = withRemote("search-start") {
            SearchScreen(vm, onOpen = { opened += it }, onOpenMovie = { opened += "movie $it" }, onOpenSeries = { opened += "series $it" }, onBack = {})
        }
        settle()
        compose.onAllNodesWithText("Spreek in").assertCountEquals(0)
        compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.onNode(hasSetTextAction()).performTextInput("lumen drie")
        settle(); settle()
        compose.onRoot().captureRoboImage("build/tvscale/search-channel.png")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("live"), opened)
        assertEquals("Lumen 3", vm.resumeLiveSession!!.run { channels[index].name })

        compose.onNode(hasSetTextAction()).performTextReplacement("stad van glas")
        settle(); settle()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("movie 2001", opened.last())
    }

    // ---- Movie and series pages, picture and sound ----

    private val movieDetails = TitleInfo(
        plot = "Als de elektriciteit in de stad uitvalt, ontdekt glasblazer Noor dat haar ramen beelden van gisteren laten zien. Met haar broer zoekt ze uit wie de stad in het donker wil houden.",
        genre = "Drama, Mysterie", year = "2024", minutes = 100, score = 7.8,
        cast = "Noor de Wit, Bram Aerts, Lina Vos", director = "Eva Molenaar",
        quality = MediaQuality(3840, 1608, "HDR", "eac3", 6)
    )

    /** Pictures from the open films of the demo account; the last episode has none. */
    private val stills = listOf("big-buck-bunny.jpg", "elephants-dream.jpg", "sintel.jpg", "big-buck-bunny.jpg", "elephants-dream.jpg")

    private val episodeTitles = listOf("Hoog water", "De sluiswachter", "Stille getuigen", "Mist boven de plaat", "Het logboek", "Springtij")

    private fun seriesDetails(): SeriesInfoResponse {
        val part = { q: String -> com.google.gson.JsonParser.parseString(q) }
        return SeriesInfoResponse(
            SeriesInfoDetail(name = "Dossier Delta", plot = "Een rechercheteam in de Zeeuwse delta heropent oude zaken.", genre = part("\"Misdaad\""), releaseDate = part("\"2023-09-01\""), rating = part("\"8.1\"")),
            (1..2).associate { season -> "$season" to (1..6).map {
                Episode("${it + (season - 1) * 6}", episodeTitles[it - 1], "mkv", it, season, info = part(
                    """{"movie_image":"${stills.getOrNull(it - 1)?.let { s -> "https://still.invalid/$s" }.orEmpty()}","plot":"Bij eb komt een oude auto boven water. Het team vraagt zich af wie hem daar heeft achtergelaten, en waarom niemand hem miste.","duration_secs":2700,"video":{"width":1920,"height":1080},"audio":{"codec_name":"ac3","channels":6}}"""
                ))
            } }
        )
    }

    @Test
    @Config(qualifiers = TV)
    fun remoteMovieDetail() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching, movie = 2001 to movieDetails)
        val press = withRemote("movie-tv") { MovieDetailScreen(vm, 2001) {} }
        press(Key.DirectionCenter)
        assertEquals("vod:2001", PlayerQueue.items.single().watching!!.key)
        assertEquals(false, PlayerQueue.fromStart)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(true, PlayerQueue.fromStart)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(false, vm.isFavorite("vod:2001"))
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneMovieDetail() {
        val vm = demoViewModel()
        Demo.apply(vm, movie = 2001 to movieDetails)
        shoot("movie-phone", "build/tvscale") { MovieDetailScreen(vm, 2001) {} }
    }

    /** The provider gives nothing but the title: still a page that can be played. */
    @Test
    @Config(qualifiers = TV_SMALL)
    fun tvSmallMovieWithoutDetails() = shoot("movie-tv-bare", "build/tvscale") { MovieDetailScreen(demoViewModel(), 2003) {} }

    @Test
    @Config(qualifiers = TV)
    fun remoteSeriesDetail() {
        val vm = demoViewModel()
        Demo.apply(vm, openSeries = seriesDetails())
        val press = withRemote("series-tv") { SeriesDetailScreen(vm, 3002) {} }
        press(Key.DirectionDown) // the first episode, not the one below the button
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        compose.onRoot().captureRoboImage("build/tvscale/series-tv-episode.png")
        assertEquals(12, PlayerQueue.items.size)
        assertEquals(1, PlayerQueue.startIndex)
        repeat(4) { press(Key.DirectionRight) }
        compose.onRoot().captureRoboImage("build/tvscale/series-tv-last.png")
        press(Key.DirectionDown) // the next season starts at its first episode
        press(Key.DirectionCenter)
        assertEquals(6, PlayerQueue.startIndex)
        press(Key.DirectionUp) // back where the remote was in season 1
        press(Key.DirectionCenter)
        assertEquals(5, PlayerQueue.startIndex)
    }

    /** In the middle of a season: that episode is in view and is where the remote goes. */
    @Test
    @Config(qualifiers = TV)
    fun remoteSeriesContinues() {
        val vm = demoViewModel()
        val at = Watching("series:3002", "Dossier Delta", episodeId = "5", season = "1", episode = "5", positionMs = 31 * 60_000L, durationMs = 45 * 60_000L)
        Demo.apply(vm, watching = listOf(at), openSeries = seriesDetails())
        val press = withRemote("series-tv-going") { SeriesDetailScreen(vm, 3002) {} }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(4, PlayerQueue.startIndex)
        compose.onRoot().captureRoboImage("build/tvscale/series-tv-going.png")
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneSeriesDetail() {
        val vm = demoViewModel()
        Demo.apply(vm, openSeries = seriesDetails())
        shoot("series-phone", "build/tvscale") { SeriesDetailScreen(vm, 3002) {} }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvLiveBanner() {
        val vm = demoViewModel()
        vm.resumeLiveSession = Demo.session("1", 0)
        vm.resumeFullscreen = true
        shoot("live-banner", "build/tvscale") {
            CompositionLocalProvider(LocalLiveQualityPlaceholder provides MediaQuality(1920, 1080, audioCodec = "audio/ac3", channels = 6)) {
                LiveTvScreen(vm, onOpen = {}, onOpenGuide = {})
            }
        }
        compose.onNodeWithText("Full HD").assertExists()
        compose.onNodeWithText("Dolby Digital 5.1").assertExists()
    }

    /** Back from a movie's page the remote is on that movie again, not at the top of the list. */
    @Test
    @Config(qualifiers = TV)
    fun remoteReturnsToOpenedMovie() {
        val vm = demoViewModel()
        val page = androidx.compose.runtime.mutableStateOf(false)
        var id = 0
        val press = withRemote("browse-return") {
            val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            if (page.value) MovieDetailScreen(vm, id) {}
            else holder.SaveableStateProvider("list") {
                BrowseScreen(vm, BrowseType.MOVIES, onOpen = {}, onOpenTitle = { id = it; page.value = true }, initialGroupId = "m1")
            }
        }
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        settle()
        val first = id
        compose.runOnUiThread { page.value = false }
        settle()
        id = 0
        press(Key.DirectionCenter)
        assertEquals(first, id)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneVoiceSearch() {
        installSpeechRecognition()
        shoot("search-phone-start", "build/tvscale") { SearchScreen(demoViewModel(), {}, {}, {}, {}) }
        compose.onNodeWithContentDescription("Spreek in").performClick()
        answer("de")
        compose.onRoot().captureRoboImage("build/tvscale/search-phone.png")
    }

    /** No speech recognition (some TVs): no microphone button, typing still works. */
    @Test
    @Config(qualifiers = TV_SMALL)
    fun searchWithoutSpeech() {
        shoot("search-typing", "build/tvscale") { SearchScreen(demoViewModel(), {}, {}, {}, {}) }
        compose.onAllNodesWithText("Spreek in").assertCountEquals(0)
        compose.onNode(hasSetTextAction()).performTextInput("delta")
        settle()
        settle()
        compose.onNodeWithText("Delta 24").assertExists()
        compose.onRoot().captureRoboImage("build/tvscale/search-typed.png")
    }

    // ---- Phone ----

    @Test
    @Config(qualifiers = PHONE)
    fun phoneHome() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching)
        shoot("phone-home") { HomeScreen(vm) {} }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneLiveTv() {
        val vm = demoViewModel()
        vm.resumeLiveSession = Demo.session(groupId = "1", index = 0)
        shoot("phone-live") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    // ---- Live TV with names and groups like a real provider's ----

    private fun providerViewModel(): MainViewModel = demoViewModel().also { vm ->
        vm.store.activeProfileId = "demo"
        val groups = listOf("NL | Algemeen", "NL | Sport", "UK | Sports", "PPV Events", "AR | Maroc", "AR | Islamic", "IN | Hindi")
        val names = listOf("NL | Lumen 1 FHD", "NL | Lumen 2 HD", "NL | Kade TV 4K", "NL | Horizon HEVC", "NL | Studio Noord ᴴᴰ", "NL | Lumen 3 SD", "NL | Polder TV [FHD]", "NL | Lumen 1 SD")
            .map { 0 to it } + listOf(1 to "NL | Atlas Sport 1 FHD", 2 to "UK | Sprint Sport HD", 3 to "PPV 1 | Live: Bekerfinale", 4 to "MA | Al Aoula HD", 4 to "2M FHD", 5 to "AR | Makkah TV", 5 to "AR | Iqraa", 6 to "IN | Star HD")
        Demo.apply(
            vm, liveGroupsOverride = groups.mapIndexed { i, n -> Category("$i", n) },
            channelsOverride = names.mapIndexed { i, (g, n) -> Demo.channels[i].copy(name = n, num = 4000 + i, categoryId = "$g") }
        )
    }

    @Test
    @Config(qualifiers = TV)
    fun remoteOwnGroups() {
        val vm = providerViewModel()
        vm.lastLiveGroupId = "own:nl"
        val press = withRemote("own-groups") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
        compose.onAllNodesWithText("NL |", substring = true).assertCountEquals(0)
        assertEquals(listOf("own:nl", "own:sport", "own:ppv", "own:ar"), vm.lineup.groups.map { it.categoryId })
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onRoot().captureRoboImage("build/tvscale/own-groups-full.png")
        val last = vm.store.getLastChannel()!!
        assertEquals("own:", last.first!!.take(4))
        press(Key.DirectionUp) // next channel, in the same group
        assertEquals(last.first, vm.store.getLastChannel()!!.first)
        // Coming back opens the same group and channel.
        assertEquals(last.first, vm.startSession()!!.groupId)
        vm.chooseOwnGroups(false)
        kotlinx.coroutines.runBlocking { vm.updateLineup() }
        assertEquals(7, vm.lineup.groups.size)
        vm.chooseOwnGroups(true)
    }

    @Test
    @Config(qualifiers = TV)
    fun ownGroupsArabic() {
        val vm = providerViewModel()
        vm.lastLiveGroupId = "own:ar"
        shoot("own-groups-arabic", "build/tvscale") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun ownGroupsPhone() {
        val vm = providerViewModel()
        vm.lastLiveGroupId = "own:nl"
        shoot("own-groups-phone", "build/tvscale") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    fun aSharperVersionIsFoundAndRemembered() {
        val vm = providerViewModel()
        val (fhd, sd) = listOf("NL | Lumen 1 FHD", "NL | Lumen 1 SD").map { n -> vm.liveStreams.first { it.name == n }.streamId }
        vm.store.setHeights(emptyMap())
        assertEquals(listOf(fhd, sd), vm.versions(sd))
        assertEquals("SD won't be better", null, vm.sharperVersion(fhd, 720, emptySet()))
        assertEquals("but this is", fhd, vm.sharperVersion(sd, 576, emptySet()))
        assertEquals(null, vm.sharperVersion(sd, 576, setOf(fhd)))
        assertEquals("the name was wrong", sd, vm.sharperVersion(sd, 1080, emptySet()).let { vm.versions(fhd).first() })
        assertEquals(mapOf(fhd to 720, sd to 1080), vm.store.getHeights())
        vm.store.setHeights(emptyMap())
    }

    // ---- Guide of one channel ----

    private fun guideViewModel() = demoViewModel().also { vm ->
        vm.showDemoGuide(vm.epgCache[1000]!!.listings.let { l ->
            // yesterday as well
            l.map { it.copy(startTimestamp = (it.startSeconds(0) - 86_400).toString(), stopTimestamp = (it.stopSeconds(0) - 86_400).toString()) } + l
        })
    }

    @Test
    @Config(qualifiers = PHONE)
    fun guidePhone() {
        val vm = guideViewModel()
        shoot("epg-phone", "build/tvscale") { app.parabol.ui.EpgScreen(vm, 1000, onBack = {}) }
    }

    @Test
    @Config(qualifiers = TV)
    fun remoteGuideOfOneChannel() {
        val vm = guideViewModel()
        var back = 0
        val press = withRemote("epg-tv") { app.parabol.ui.EpgScreen(vm, 1000, onBack = { back++ }) }
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        settle()
        compose.onRoot().captureRoboImage("build/tvscale/epg-tv-open.png")
        repeat(3) { press(Key.DirectionUp) } // into yesterday, which can be watched back
        settle()
        compose.onRoot().captureRoboImage("build/tvscale/epg-tv-back.png")
        press(Key.DirectionCenter)
        assertEquals(PlayerActivity::class.java.name, org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity.component!!.className)
    }

    @Test
    fun searchListsEveryQualityOnce() {
        val vm = providerViewModel()
        val found = vm.searchableChannels(vm.lineup, vm.liveStreams, emptySet()).map { it.name }
        assertEquals(1, found.count { it == "Lumen 1" })
        assertTrue("Star" in found) // in none of the groups, still to be found
        val sd = vm.liveStreams.first { it.name == "NL | Lumen 1 SD" }
        assertEquals("own:nl" to 0, vm.sessionFor(sd).let { it.groupId to it.index })
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneMovies() {
        val vm = demoViewModel()
        shoot("phone-movies") {
            BrowseScreen(vm, BrowseType.MOVIES, onOpen = {}, onOpenTitle = {}, initialGroupId = "m1")
        }
    }

    // ---- TV ----

    @Test
    @Config(qualifiers = TV)
    fun tvHome() {
        val vm = demoViewModel()
        Demo.apply(vm, watching = Demo.watching)
        shoot("tv-home") { HomeScreen(vm) {} }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvGuide() {
        val vm = demoViewModel()
        vm.lastLiveGroupId = "1"
        shoot("tv-live-guide") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvLivePreview() {
        val vm = demoViewModel()
        vm.resumeLiveSession = Demo.session(groupId = "1", index = 2)
        shoot("tv-live-preview") { LiveTvScreen(vm, onOpen = {}, onOpenGuide = {}) }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvSeries() {
        val vm = demoViewModel()
        shoot("tv-series") {
            BrowseScreen(vm, BrowseType.SERIES, onOpen = {}, onOpenTitle = {}, initialGroupId = "s1")
        }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvGroups() {
        val vm = demoViewModel()
        Demo.applyCountries(vm)
        shoot("tv-groups") { GroupsManagerScreen(vm, onBack = {}) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneGroups() {
        val vm = demoViewModel()
        Demo.applyCountries(vm)
        shoot("phone-groups") { GroupsManagerScreen(vm, onBack = {}) }
    }

    @Test
    @Config(qualifiers = TV)
    fun tvAccounts() {
        val vm = demoViewModel()
        Demo.applyAccounts(vm)
        shoot("tv-accounts") { AccountsScreen(vm, onOpen = {}, onAdd = {}) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun phoneAccounts() {
        val vm = demoViewModel()
        Demo.applyAccounts(vm)
        shoot("phone-accounts") { AccountsScreen(vm, onOpen = {}, onAdd = {}) }
    }

    companion object {
        const val SPEECH = "android.speech.action.RECOGNIZE_SPEECH"
        const val PHONE = "nl-w411dp-h891dp-port-xhdpi"
        const val TV = "nl-w960dp-h540dp-land-television-xhdpi"
        const val TV_SMALL = "nl-w640dp-h360dp-land-television-xxhdpi"
    }
}

/** Fictional demo content for the README screenshots. */
private object Demo {

    private val palette = listOf(
        0xFFF5B841, 0xFF9C8CFF, 0xFF4FD1C5, 0xFFFF7A6B, 0xFF6BB8FF, 0xFF8BD17C, 0xFFE58BD8, 0xFFFFA45C
    ).map { it.toInt() }

    private val liveGroups = listOf(
        "Algemeen", "Nieuws", "Sport", "Natuur & Docu", "Kids", "Muziek", "Film", "Lifestyle", "Regio"
    ).mapIndexed { i, name -> Category("${i + 1}", name) }

    private data class Ch(val name: String, val group: String, val shows: List<Pair<String, Int>>)

    private val channelSpecs = listOf(
        Ch("Lumen 1", "1", listOf("Ochtendkoffie" to 60, "Het Weerpraatje" to 15, "Lumen Journaal" to 30, "Wie Weet Het?" to 45, "Polderpraat" to 60, "De Avondshow" to 90)),
        Ch("Lumen 2", "1", listOf("Tuinieren met Toon" to 45, "Keukengeheimen" to 30, "Reizen op Rails" to 60, "Het Grote Bouwen" to 60, "Quizavond" to 45)),
        Ch("Kade TV", "1", listOf("Havenverhalen" to 30, "Stadsgezichten" to 60, "Kade Live" to 90, "Late Kade" to 60)),
        Ch("Horizon", "1", listOf("Wereldkeuken" to 45, "Verre Kusten" to 60, "Horizon Journaal" to 30, "Sterrenkijkers" to 60, "Nachtvlucht" to 90)),
        Ch("Studio Noord", "1", listOf("Noorderlicht" to 60, "Kunst & Kraam" to 30, "Muziek in de Molen" to 60, "Gesprek van de Dag" to 45)),
        Ch("Lumen 3", "1", listOf("Jong Geleerd" to 30, "Muziekquiz" to 45, "De Werkplaats" to 60, "Filmhuis" to 90)),
        Ch("Polder TV", "1", listOf("Bouwen aan de Dijk" to 60, "Fietsroutes" to 30, "Polderpraat Extra" to 45, "Laat op de Dijk" to 60)),
        Ch("Ster 8", "1", listOf("Kookduel" to 45, "Huizenjacht" to 60, "Ster Journaal" to 20, "Comedyavond" to 70)),
        Ch("Delta 24", "2", listOf("Nieuws van het Uur" to 30, "Delta Vandaag" to 60, "Het Debat" to 45, "Weer & Verkeer" to 15, "Nieuws van het Uur" to 30)),
        Ch("Kompas Nieuws", "2", listOf("Kompas Ochtend" to 90, "Economie Kort" to 30, "Kompas Middag" to 60, "Achtergrond" to 45)),
        Ch("Atlas Sport", "3", listOf("Voetbal Vooraf" to 30, "Live: Bekerfinale" to 120, "Nabeschouwing" to 45, "Sportjournaal" to 30)),
        Ch("Sprint TV", "3", listOf("Wielrennen: Etappe 6" to 150, "Sprint Studio" to 45, "Tennis Samenvatting" to 60)),
        Ch("Wildland", "4", listOf("Wadden in de Winter" to 60, "Bergen van IJs" to 60, "Het Verborgen Rif" to 45, "Nachtdieren" to 60)),
        Ch("Ontdek!", "4", listOf("Hoe Werkt Het?" to 30, "Machines van Morgen" to 60, "Oude Beschavingen" to 60)),
        Ch("Pixel Kids", "5", listOf("Robbie Robot" to 25, "De Ruimtemuizen" to 25, "Knutselklub" to 30, "Avonturen van Fien" to 25)),
        Ch("Ritme TV", "6", listOf("Top 30 Countdown" to 60, "Live Sessies" to 60, "Nachtklanken" to 120)),
        Ch("Cinema Noord", "7", listOf("Middagfilm: De Brug" to 105, "Filmpraat" to 30, "Avondfilm: Stille Wateren" to 120)),
        Ch("Smaak", "8", listOf("Snel & Simpel" to 30, "Bakwedstrijd" to 60, "Wonen & Zo" to 45)),
        Ch("Regio West", "9", listOf("West Vandaag" to 30, "Marktpraat" to 30, "Regio Journaal" to 30, "Weekendtips" to 30))
    )

    val channels: List<LiveStream> = channelSpecs.mapIndexed { i, ch ->
        LiveStream(
            num = i + 1,
            name = ch.name,
            streamId = 1000 + i,
            streamIcon = "demo://logo/$i/${ch.name}",
            categoryId = ch.group,
            tvArchive = if (i % 3 == 0) 1 else 0,
            tvArchiveDuration = "7"
        )
    }

    private val movieGroups = listOf("Uitgelicht", "Actie", "Drama", "Komedie", "Familie", "Thriller", "Documentaire", "Bioscoop", "Blockbusters")
        .mapIndexed { i, name -> Category("m${i + 1}", name) }

    private val movieTitles = listOf(
        "De Laatste Vuurtoren", "Stad van Glas", "Noorderzon", "Echo's uit de Diepte", "Het Zilveren Uur",
        "Koers Zuid", "Papieren Vleugels", "De Stille Haven", "Nachtrit", "Zeven Zomers",
        "Het Oranje Veld", "Onder de Brug", "Ijzeren Hart", "De Kaartmaker", "Wolkenkrabbers",
        "Tegen de Wind", "Lichtjaren", "De Verloren Sleutel"
    )

    private val seriesGroups = listOf("Nieuw", "Drama", "Misdaad", "Komedie", "Sci-fi", "Docuseries")
        .mapIndexed { i, name -> Category("s${i + 1}", name) }

    private val seriesTitles = listOf(
        "Het Kanaal", "Polderblues", "Dossier Delta", "Station Mars", "De Buren", "Grensland",
        "Kroniek van Kade", "Zout", "Hoge Bomen", "Recherche Noord", "Ruis", "Wildwater",
        "De Erfenis", "Code Oranje", "Nachtdienst", "Tussen Twee Steden"
    )

    val movies: List<VodStream> = movieTitles.mapIndexed { i, t ->
        VodStream(t, 2000 + i, "demo://poster/$i/$t", "m1", "mp4", "7.${i % 9}", added = daysAgo(i))
    } + listOf(
        "Zonder Kompas", "De Tiende Etage", "Maanlicht op Zee", "Vuurproef", "Het Laatste Spoor", "Stormvogels", "De Klokkenluider", "Nulpunt"
    ).mapIndexed { i, t -> VodStream(t, 2100 + i, "demo://poster/${i + 3}/$t", "m8", "mp4", "6.$i", added = daysAgo(i + 10)) } + listOf(
        "Titanenstrijd", "Operatie Poolster", "De Grote Oversteek", "Koningen van Staal", "Planeet Negen", "Dubbelspion", "Het Verloren Rijk", "Breekpunt"
    ).mapIndexed { i, t -> VodStream(t, 2200 + i, "demo://poster/${i + 7}/$t", "m9", "mp4", "8.$i", added = daysAgo(i + 40), year = "2023") }

    private fun daysAgo(days: Int) = System.currentTimeMillis() / 1000 - days * 86_400L

    val series: List<SeriesStream> = seriesTitles.mapIndexed { i, t ->
        SeriesStream(t, 3000 + i, "demo://poster/${i + 5}/$t", "s1", added = daysAgo(i))
    }

    val watching: List<Watching> = listOf(
        Watching("vod:2001", movieTitles[1], movies[1].streamIcon, "mp4", positionMs = 52 * 60_000L, durationMs = 100 * 60_000L),
        Watching("series:3002", seriesTitles[2], series[2].cover, episodeId = "9", season = "1", episode = "4", positionMs = 31 * 60_000L, durationMs = 45 * 60_000L),
        Watching("series:3009", seriesTitles[9], series[9].cover, episodeId = "12", season = "2", episode = "1")
    )

    fun session(groupId: String, index: Int): LiveSession {
        val list = channels.filter { it.categoryId == groupId }
        return LiveSession(groupId, list, index)
    }

    /** Many provider-style groups ("NL | Sport"), some countries hidden, for the groups screen. */
    fun applyCountries(vm: MainViewModel) {
        val kinds = listOf("Algemeen", "Nieuws", "Sport", "Kids", "Film", "Muziek", "Docu", "Entertainment",
            "Regionaal", "Lifestyle", "Comedy", "Series")
        // code, number of groups, number visible
        val spec = listOf("NL" to (12 to 12), "BE" to (6 to 6), "UK" to (9 to 3), "US" to (10 to 0),
            "DE" to (8 to 0), "AR" to (9 to 0), "FR" to (7 to 0), "TR" to (6 to 0), "ES" to (5 to 0),
            "IT" to (5 to 0), "PT" to (4 to 0))
        val groups = mutableListOf<Category>()
        val hidden = mutableSetOf<String>()
        spec.forEach { (code, counts) ->
            val (total, visible) = counts
            repeat(total) { i ->
                val id = "g$code$i"
                groups += Category(id, "$code | ${kinds[i % kinds.size]}")
                if (i >= visible) hidden += "live:$id"
            }
        }
        listOf("Radio", "Evenementen", "Demo", "Wereldnieuws").forEachIndexed { i, name ->
            groups += Category("gx$i", name)
            hidden += "live:gx$i"
        }
        apply(vm, groups, hidden)
    }

    /** Three fictional accounts for the account screen. */
    fun applyAccounts(vm: MainViewModel) {
        apply(vm, profiles = listOf(
            Profile("demo", "Thuis", "https://tv.voorbeeld.invalid", "familie", "x"),
            Profile("demo2", "Vakantiehuis", "https://media.voorbeeld.invalid", "zomer", "x"),
            Profile("demo3", "Sport", "https://sport.voorbeeld.invalid", "sportfan", "x")
        ))
    }

    fun apply(vm: MainViewModel, liveGroupsOverride: List<Category>? = null, hidden: Set<String> = emptySet(), profiles: List<Profile>? = null, watching: List<Watching> = emptyList(), movie: Pair<Int, TitleInfo>? = null, openSeries: SeriesInfoResponse? = null, channelsOverride: List<LiveStream>? = null) {
        val nowSec = System.currentTimeMillis() / 1000
        val slot = nowSec - nowSec % 1800 // start of the current half hour
        val guide = channels.mapIndexed { i, ch ->
            // Start each channel's schedule a little before "now", at varying offsets.
            var t = slot - (20 + (i * 17) % 50) * 60L
            val shows = channelSpecs[i].shows
            val listings = mutableListOf<EpgListing>()
            var k = 0
            while (t < nowSec + 6 * 3600) {
                val (title, minutes) = shows[k % shows.size]
                listings += EpgListing(
                    id = "$i-$k",
                    titleB64 = b64(title),
                    descriptionB64 = b64("Verzonnen programma: alle zenders en titels in deze demo zijn fictief."),
                    startTimestamp = t.toString(),
                    stopTimestamp = (t + minutes * 60L).toString()
                )
                t += minutes * 60L
                k++
            }
            ch.streamId to listings
        }.toMap()

        vm.showDemoContent(
            profile = Profile("demo", "Thuis", "https://demo.invalid", "demo", "demo"),
            user = UserInfo(username = "demo", status = "Active", expDate = (nowSec + 200L * 86400).toString()),
            liveGroups = liveGroupsOverride ?: liveGroups,
            channels = channelsOverride ?: channels,
            movieGroups = movieGroups,
            movies = movies,
            seriesGroups = seriesGroups,
            series = series,
            favoriteKeys = setOf("live:1000", "live:1005", "live:1007", "vod:2001", "vod:2004", "series:3002"),
            guide = guide,
            hiddenKeys = hidden,
            allProfiles = profiles,
            continueWatching = watching,
            movie = movie,
            openSeries = openSeries
        )
    }

    private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

    // ---- Generated artwork ----

    private val cache = HashMap<String, Painter>()

    fun artwork(url: String?): Painter? {
        if (url != null && url.startsWith("https://still.invalid/")) return cache.getOrPut(url) {
            BitmapPainter(android.graphics.BitmapFactory.decodeFile("../docs/demo/" + url.substringAfterLast('/')).asImageBitmap())
        }
        if (url == null || !url.startsWith("demo://")) return null
        return cache.getOrPut(url) {
            val parts = url.removePrefix("demo://").split("/", limit = 3)
            val index = parts[1].toInt()
            val label = parts[2]
            BitmapPainter(
                (if (parts[0] == "logo") logo(index, label) else poster(index, label)).asImageBitmap()
            )
        }
    }

    /** Channel logo: initials on a coloured rounded square. */
    private fun logo(index: Int, name: String): Bitmap {
        val size = 128
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val color = palette[index % palette.size]
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        c.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), 28f, 28f, bg)
        val initials = name.split(" ", "!").filter { it.isNotBlank() }
            .take(2).joinToString("") { it.first().uppercase() }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFF10141A.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (initials.length > 1) 54f else 64f
            textAlign = Paint.Align.CENTER
        }
        val y = size / 2f - (text.descent() + text.ascent()) / 2f
        c.drawText(initials, size / 2f, y, text)
        return bmp
    }

    /** Poster: two-tone gradient, a simple shape and the title. */
    private fun poster(index: Int, title: String): Bitmap {
        val w = 300
        val h = 450
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val a = palette[index % palette.size]
        val b = palette[(index + 3) % palette.size]
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), darken(a, 0.55f), darken(b, 0.18f), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val shape = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = a; alpha = 210 }
        when (index % 3) {
            0 -> c.drawCircle(w * 0.62f, h * 0.34f, 78f, shape)
            1 -> c.drawRect(w * 0.18f, h * 0.18f, w * 0.82f, h * 0.24f, shape).also {
                c.drawRect(w * 0.18f, h * 0.30f, w * 0.60f, h * 0.36f, shape)
            }
            else -> {
                val p = android.graphics.Path().apply {
                    moveTo(0f, h * 0.62f); lineTo(w * 0.42f, h * 0.30f); lineTo(w * 0.70f, h * 0.50f)
                    lineTo(w.toFloat(), h * 0.36f); lineTo(w.toFloat(), h * 0.62f); close()
                }
                c.drawPath(p, shape)
            }
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF2F4F7.toInt()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 34f
        }
        // Simple word wrap at the bottom of the poster.
        val lines = mutableListOf<String>()
        var line = ""
        title.uppercase().split(" ").forEach { word ->
            val next = if (line.isEmpty()) word else "$line $word"
            if (text.measureText(next) > w - 40) { lines += line; line = word } else line = next
        }
        if (line.isNotEmpty()) lines += line
        var y = h - 30f - (lines.size - 1) * 40f
        lines.forEach { c.drawText(it, 22f, y, text); y += 40f }
        return bmp
    }

    private fun darken(color: Int, factor: Float): Int {
        val r = ((color shr 16 and 0xFF) * factor).toInt()
        val g = ((color shr 8 and 0xFF) * factor).toInt()
        val bl = ((color and 0xFF) * factor).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }
}

/** Still picture in place of the live video: a dusk landscape, drawn here. */
@Composable
private fun DemoVideo() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                listOf(Color(0xFF1B2A4A), Color(0xFF6B4A7A), Color(0xFFF2A65A)),
                startY = 0f, endY = size.height * 0.75f
            )
        )
        drawCircle(Color(0xFFFFD27A), radius = size.minDimension * 0.11f, center = Offset(size.width * 0.68f, size.height * 0.58f))
        fun hills(base: Float, amp: Float, color: Color, phase: Float) {
            val p = Path().apply {
                moveTo(0f, size.height)
                lineTo(0f, size.height * base)
                val steps = 6
                for (i in 0..steps) {
                    val x = size.width * i / steps
                    val y = size.height * (base - amp * kotlin.math.sin(i * 1.3f + phase))
                    lineTo(x, y)
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(p, color)
        }
        hills(0.70f, 0.06f, Color(0xFF3A2D4F), 0.4f)
        hills(0.80f, 0.05f, Color(0xFF221B33), 1.9f)
        hills(0.90f, 0.03f, Color(0xFF120F1C), 3.1f)
    }
}
