package app.parabol.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.NightBg
import app.parabol.R
import app.parabol.TvUiSizeState
import app.parabol.data.Profile
import app.parabol.isTelevision
import app.parabol.player.SubtitleChoice

private enum class Section(val icon: ImageVector, val title: Int, val hint: Int) {
    ACCOUNTS(Icons.Default.Person, R.string.section_accounts, R.string.section_accounts_hint),
    TITLES(Icons.Default.Movie, R.string.section_titles, R.string.section_titles_hint),
    LIVE(Icons.Default.LiveTv, R.string.section_live, R.string.section_live_hint),
    CONTENT(Icons.Default.GridView, R.string.section_content, R.string.section_content_hint),
    DISPLAY(Icons.Default.Tv, R.string.section_display, R.string.section_display_hint),
    ABOUT(Icons.Default.Info, R.string.settings_about, R.string.settings_licenses)
}

private val Block = RoundedCornerShape(16.dp)

/**
 * TV and tablet: the subjects on the left, their settings on the right. With a remote, pointing at
 * a subject shows it. Phone: everything below each other.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onLogout: () -> Unit, onManageGroups: () -> Unit, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val sections = remember { Section.values().filter { it != Section.DISPLAY || isTelevision(context) } }
    var current by rememberSaveable { mutableStateOf(Section.ACCOUNTS) }
    var removing by remember { mutableStateOf<Profile?>(null) }

    // Removing an account also deletes its favorites and hidden groups, so ask first.
    removing?.let { profile ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.account_remove_title, profile.name)) },
            text = { Text(stringResource(R.string.account_remove_message)) },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    vm.removeProfile(profile.id)
                    if (vm.activeProfile == null) onLogout()
                }) { Text(stringResource(R.string.account_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }

    // [first] is where the remote arrives when it goes to the settings of a subject.
    val content: @Composable (Section, FocusRequester) -> Unit = { section, first ->
        when (section) {
            Section.ACCOUNTS -> AccountSettings(vm, first) { removing = it }
            Section.TITLES -> TitleSettings(vm, first)
            Section.LIVE -> LiveSettings(vm, first)
            Section.CONTENT -> ContentSettings(vm, first, onManageGroups)
            Section.DISPLAY -> DisplaySettings(vm, first)
            Section.ABOUT -> AboutSettings(vm, first, onLicenses)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(NightBg)) {
        val wide = maxWidth >= 600.dp
        DuskBackground()
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) WidePadding - 12.dp else 0.dp)) {
            if (wide) Spacer(Modifier.height(12.dp))
            ScreenTopBar(stringResource(R.string.tab_settings), onBack)
            if (wide) Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                val menu = remember { sections.associateWith { FocusRequester() } }
                LaunchedEffect(Unit) { menu.getValue(current).requestAfterLayout() }
                Column(
                    Modifier
                        .width(256.dp)
                        // Coming back from the right, stay at the same subject.
                        .focusProperties { enter = { menu.getValue(current) } }
                        .focusGroup()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    sections.forEach { section ->
                        MenuItem(section, section == current, menu.getValue(section)) { current = section }
                    }
                }
                key(current) {
                    val first = remember { FocusRequester() }
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .widthIn(max = 720.dp)
                            .focusProperties { enter = { first } }
                            .focusGroup()
                            .padding(top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) { content(current, first) }
                }
            } else Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                sections.forEach { section ->
                    Text(
                        stringResource(section.title), fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = 16.dp)
                    )
                    content(section, remember { FocusRequester() })
                }
            }
        }
    }
}

// ---------------- Subjects ----------------

@Composable
private fun AccountSettings(vm: MainViewModel, first: FocusRequester, onRemove: (Profile) -> Unit) {
    vm.profiles.forEachIndexed { index, profile ->
        val active = profile.id == vm.activeProfile?.id
        val until = if (active) vm.userInfo?.expDate?.toLongOrNull()?.takeIf { it > 0 } else null
        // Only the server's name: a playlist link can hold the password.
        val server = Uri.parse(profile.baseUrl).host ?: profile.baseUrl.substringBefore('/')
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingRow(
                title = profile.name,
                hint = listOfNotNull(
                    (if (profile.isM3u) "M3U" else profile.username) + " · " + server,
                    until?.let {
                        stringResource(R.string.settings_subscription_until, java.text.DateFormat.getDateInstance().format(java.util.Date(it * 1000)))
                    }
                ).joinToString("\n"),
                icon = Icons.Default.Person,
                modifier = Modifier.weight(1f),
                focusRequester = first.takeIf { index == 0 },
                onClick = { if (!active) vm.switchProfile(profile.id) }
            ) { ink ->
                if (active) Text(stringResource(R.string.account_active), color = ink ?: MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            Pill(
                onClick = { onRemove(profile) }, icon = Icons.Default.Delete,
                contentDescription = stringResource(R.string.account_remove_title, profile.name).removeSuffix("?")
            )
        }
    }
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) AddAccountForm(vm = vm, onDone = { adding = false })
    else SettingRow(stringResource(R.string.account_add), icon = Icons.Default.Add, onClick = { adding = true })
}

@Composable
private fun TitleSettings(vm: MainViewModel, first: FocusRequester) {
    var subtitles by remember { mutableStateOf(SubtitleChoice.of(vm.store.subtitles)) }
    SettingChoice(
        stringResource(R.string.subtitles_title), stringResource(R.string.subtitles_hint), Icons.Default.Subtitles,
        SubtitleChoice.values().map { it to stringResource(it.label) }, subtitles, first
    ) { subtitles = it; vm.store.subtitles = it.name }
}

@Composable
private fun LiveSettings(vm: MainViewModel, first: FocusRequester) {
    SettingRow(
        stringResource(R.string.own_groups), stringResource(R.string.own_groups_hint), Icons.Default.GridView, checked = vm.ownGroups,
        focusRequester = first, onClick = { vm.chooseOwnGroups(!vm.ownGroups) }
    )
    var background by remember { mutableStateOf(vm.store.homeVideo) }
    SettingRow(
        stringResource(R.string.settings_home_video), stringResource(R.string.settings_home_video_hint), Icons.Default.Slideshow, checked = background,
        onClick = { background = !background; vm.store.homeVideo = background }
    )
    var hls by remember { mutableStateOf(vm.store.useHls) }
    SettingChoice(
        stringResource(R.string.settings_stream_format), stringResource(R.string.settings_stream_format_hint), Icons.Default.SettingsInputAntenna,
        listOf(true to "HLS", false to "MPEG-TS"), hls
    ) { hls = it; vm.store.useHls = it }
}

@Composable
private fun ContentSettings(vm: MainViewModel, first: FocusRequester, onManageGroups: () -> Unit) {
    val total = vm.liveCategories.size + vm.vodCategories.size + vm.seriesCategories.size
    SettingRow(
        stringResource(R.string.manage_groups),
        listOfNotNull(
            stringResource(R.string.manage_groups_hint),
            if (total > 0) stringResource(R.string.groups_visible_summary, (total - vm.hiddenGroups.size).coerceAtLeast(0), total) else null
        ).joinToString("\n"),
        Icons.Default.GridView, focusRequester = first, onClick = onManageGroups
    ) { ink -> Icon(Icons.Default.ChevronRight, null, tint = ink ?: LocalContentColor.current) }
    SettingRow(
        stringResource(R.string.settings_refresh),
        stringResource(if (vm.loading) R.string.settings_refreshing else R.string.settings_refresh_hint),
        Icons.Default.Refresh, onClick = { if (!vm.loading) vm.loadAll(force = true) }
    )
}

@Composable
private fun DisplaySettings(vm: MainViewModel, first: FocusRequester) = SettingChoice(
    stringResource(R.string.settings_tv_size), stringResource(R.string.settings_tv_size_hint), Icons.Default.FormatSize,
    listOf(
        "small" to stringResource(R.string.tv_size_small),
        "normal" to stringResource(R.string.tv_size_normal),
        "large" to stringResource(R.string.tv_size_large)
    ),
    TvUiSizeState.value ?: vm.store.tvUiSize, first
) { vm.store.tvUiSize = it; TvUiSizeState.value = it }

@Composable
private fun AboutSettings(vm: MainViewModel, first: FocusRequester, onLicenses: () -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    SettingRow(
        stringResource(R.string.settings_licenses), stringResource(R.string.settings_licenses_hint), Icons.Default.Code, focusRequester = first, onClick = onLicenses
    ) { ink -> Icon(Icons.Default.ChevronRight, null, tint = ink ?: LocalContentColor.current) }
    var details by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.settings_version, version),
        if (details) technicalDetails(vm) else stringResource(R.string.settings_details) + ". " + stringResource(R.string.settings_details_hint),
        Icons.Default.Info, onClick = { details = !details }
    ) { ink -> Icon(if (details) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = ink ?: LocalContentColor.current) }
}

@Composable
private fun technicalDetails(vm: MainViewModel): String {
    val screen = LocalContext.current.resources.displayMetrics
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val loaded = ParabolImages.loaded.get()
    val failed = ParabolImages.failed.get()
    return listOfNotNull(
        stringResource(
            R.string.screen_info, screen.widthPixels, screen.heightPixels, config.screenWidthDp, config.screenHeightDp,
            screen.density, config.fontScale, androidx.compose.ui.platform.LocalDensity.current.density
        ),
        if (loaded + failed == 0) null
        else "Afbeeldingen: $loaded geladen, $failed mislukt" + if (failed > 0) " (laatste: ${ParabolImages.lastFailure})" else "",
        vm.contentReport.ifBlank { null }
    ).joinToString("\n")
}

// ---------------- Building blocks ----------------

/** A subject in the menu on the left. Pointing at it with the remote is enough to show it. */
@Composable
private fun MenuItem(section: Section, selected: Boolean, focusRequester: FocusRequester, onSelect: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val ink = if (focused) FocusInk else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onSelect() }
            .clip(Block)
            .background(if (focused) FocusFill else if (selected) PillFill else Color.Transparent)
            .clickable(source, androidx.compose.foundation.LocalIndication.current, role = Role.Tab, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            section.icon, null, modifier = Modifier.size(22.dp),
            tint = if (focused) FocusInk else if (selected) MaterialTheme.colorScheme.primary else ink.copy(alpha = 0.8f)
        )
        Column(Modifier.padding(start = 14.dp)) {
            Text(stringResource(section.title), color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(section.hint), color = ink.copy(alpha = 0.75f), fontSize = 12.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One setting that does something when chosen; with [checked] it is a switch. [trailing] gets the text color while the remote is on it. */
@Composable
private fun SettingRow(
    title: String, hint: String? = null, icon: ImageVector? = null, modifier: Modifier = Modifier, checked: Boolean? = null,
    focusRequester: FocusRequester? = null, onClick: () -> Unit, trailing: @Composable (Color?) -> Unit = {}
) {
    val source = remember { MutableInteractionSource() }
    val focused = source.isRemoteFocused()
    val state = checked?.let { stringResource(if (it) R.string.switch_on else R.string.switch_off) }
    Row(
        modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(Block)
            .background(if (focused) FocusFill else PillFill)
            .clickable(source, androidx.compose.foundation.LocalIndication.current, role = if (checked != null) Role.Switch else Role.Button, onClick = onClick)
            .semantics { if (state != null) stateDescription = state }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingText(title, hint, icon, if (focused) FocusInk else MaterialTheme.colorScheme.onSurface, focused, Modifier.weight(1f))
        Spacer(Modifier.width(16.dp))
        trailing(if (focused) FocusInk else null)
        if (checked != null) Switch(checked = checked, onCheckedChange = null)
    }
}

/** One setting with a few options, all in sight. The remote arrives at the one that is chosen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SettingChoice(
    title: String, hint: String, icon: ImageVector, options: List<Pair<T, String>>, selected: T,
    focusRequester: FocusRequester? = null, onSelect: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().clip(Block).background(PillFill).padding(16.dp)) {
        SettingText(title, hint, icon, MaterialTheme.colorScheme.onSurface, false, Modifier)
        FlowRow(
            Modifier.padding(start = 40.dp, top = 14.dp).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                Pill(
                    onClick = { onSelect(value) }, text = label, selected = value == selected,
                    icon = if (value == selected) Icons.Default.Check else null,
                    focusRequester = focusRequester?.takeIf { value == selected },
                    modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun SettingText(title: String, hint: String?, icon: ImageVector?, ink: Color, focused: Boolean, modifier: Modifier) {
    Row(modifier) {
        if (icon != null) Icon(
            icon, null, tint = if (focused) FocusInk else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(end = 16.dp, top = 1.dp).size(24.dp)
        )
        Column {
            Text(title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (!hint.isNullOrEmpty()) Text(hint, color = ink.copy(alpha = 0.78f), fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun AddAccountForm(vm: MainViewModel, onDone: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf("xtream") }
    var playlist by rememberSaveable { mutableStateOf("") }
    var guide by rememberSaveable { mutableStateOf("") }

    // Close the form automatically once a new account has successfully been added.
    val initialProfileCount = remember { vm.profiles.size }
    LaunchedEffect(vm.profiles.size, vm.loading, vm.loginError) {
        if (!vm.loading && !vm.loginError && vm.profiles.size > initialProfileCount) {
            onDone()
        }
    }

    Box(Modifier.fillMaxWidth().clip(Block).background(PillFill)) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.account_add), style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.account_name_label)) },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                keyboardActions = nextFieldActions(),
                modifier = Modifier.fillMaxWidth().tvTextField()
            )
            Spacer(Modifier.height(8.dp))
            AccountKindChoice(kind) { kind = it }
            if (kind == "m3u") {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = playlist,
                    onValueChange = { playlist = it },
                    label = { Text(stringResource(R.string.m3u_playlist_url)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                    keyboardActions = nextFieldActions(),
                    modifier = Modifier.fillMaxWidth().tvTextField()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = guide,
                    onValueChange = { guide = it },
                    label = { Text(stringResource(R.string.m3u_guide_url)) },
                    supportingText = { Text(stringResource(R.string.m3u_guide_hint)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = nextFieldActions(),
                    modifier = Modifier.fillMaxWidth().tvTextField()
                )
            } else {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text(stringResource(R.string.login_server)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                    keyboardActions = nextFieldActions(),
                    modifier = Modifier.fillMaxWidth().tvTextField()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.login_username)) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                    keyboardActions = nextFieldActions(),
                    modifier = Modifier.fillMaxWidth().tvTextField()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.login_password)) },
                    singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                    keyboardActions = nextFieldActions(),
                    modifier = Modifier.fillMaxWidth().tvTextField()
                )
            }
            if (vm.loginError) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.login_error),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (kind == "m3u") {
                            vm.connectM3u(withScheme(playlist), guide.trim().takeIf { it.isNotBlank() }?.let(::withScheme).orEmpty(), name.trim())
                        } else {
                            vm.connect(withScheme(server), username.trim(), password.trim(), name.trim())
                        }
                    },
                    enabled = !vm.loading && name.isNotBlank() && (
                        if (kind == "m3u") playlist.isNotBlank()
                        else server.isNotBlank() && username.isNotBlank() && password.isNotBlank()
                    )
                ) {
                    if (vm.loading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.login_button))
                    }
                }
                TextButton(onClick = onDone) {
                    Text(stringResource(R.string.back))
                }
            }
        }
    }
}
