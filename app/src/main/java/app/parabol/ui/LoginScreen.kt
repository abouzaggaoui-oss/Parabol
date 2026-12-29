package app.parabol.ui

import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.R
import app.parabol.isTelevision

@Composable
fun LoginScreen(vm: MainViewModel, onLoggedIn: () -> Unit, onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val tv = remember { isTelevision(context) }
    val type = MaterialTheme.typography
    // A form filled with the remote does not need touch-sized fields: smaller text and a narrow column.
    MaterialTheme(typography = if (tv) type.copy(bodyLarge = type.bodyMedium) else type) {
        LoginForm(vm, tv, onLoggedIn, onBack)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoginForm(vm: MainViewModel, tv: Boolean, onLoggedIn: () -> Unit, onBack: (() -> Unit)?) {
    // widthIn has to come before fillMaxWidth, otherwise the maximum is ignored.
    val column = Modifier.widthIn(max = if (tv) 360.dp else 480.dp).fillMaxWidth()
    val field = Modifier.tvTextField().then(column)
    val gap = if (tv) 6.dp else 12.dp
    val colors = OutlinedTextFieldDefaults.colors(
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
    )
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("xtream") } // or "m3u"
    var playlist by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf("") }
    var showFillWarning by remember { mutableStateOf(false) }

    // Leave the screen once THIS login succeeded (not because another account is already open).
    val startTick = remember { vm.loginSuccessTick }
    LaunchedEffect(vm.loginSuccessTick) {
        if (vm.loginSuccessTick != startTick) onLoggedIn()
    }
    if (onBack != null) androidx.activity.compose.BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(if (tv) 40.dp else 56.dp))
            Spacer(Modifier.width(if (tv) 10.dp else 14.dp))
            Image(painterResource(R.drawable.ic_wordmark), contentDescription = "Parabol", modifier = Modifier.height(if (tv) 21.dp else 30.dp))
        }
        Spacer(Modifier.height(gap))
        Text(
            text = stringResource(R.string.login_title),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(if (tv) 18.dp else 32.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.account_name_label)) },
            placeholder = { Text(stringResource(R.string.account_name_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = nextFieldActions(),
            colors = colors,
            shape = RoundedCornerShape(10.dp),
            modifier = field
        )
        Spacer(Modifier.height(gap + 8.dp)) // text fields keep 8 dp free above their border for the label
        AccountKindChoice(kind, column, if (tv) 8.dp else 12.dp) { kind = it; showFillWarning = false }
        if (kind == "m3u") {
            Spacer(Modifier.height(gap))
            OutlinedTextField(
                value = playlist,
                onValueChange = { playlist = it },
                label = { Text(stringResource(R.string.m3u_playlist_url)) },
                placeholder = { Text("https://…/playlist.m3u") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                colors = colors,
                shape = RoundedCornerShape(10.dp),
                modifier = field
            )
            Spacer(Modifier.height(gap))
            OutlinedTextField(
                value = guide,
                onValueChange = { guide = it },
                label = { Text(stringResource(R.string.m3u_guide_url)) },
                supportingText = { Text(stringResource(R.string.m3u_guide_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = nextFieldActions(),
                colors = colors,
                shape = RoundedCornerShape(10.dp),
                modifier = field
            )
        } else {
            Spacer(Modifier.height(gap))
            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                label = { Text(stringResource(R.string.login_server)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                colors = colors,
                shape = RoundedCornerShape(10.dp),
                modifier = field
            )
            Spacer(Modifier.height(gap))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.login_username)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                colors = colors,
                shape = RoundedCornerShape(10.dp),
                modifier = field
            )
            Spacer(Modifier.height(gap))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.login_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = nextFieldActions(),
                colors = colors,
                shape = RoundedCornerShape(10.dp),
                modifier = field
            )

        }
        Spacer(Modifier.height(if (tv) 16.dp else 24.dp))

        Button(
            onClick = {
                if (kind == "m3u") {
                    if (name.isBlank() || playlist.isBlank()) {
                        showFillWarning = true
                    } else {
                        showFillWarning = false
                        vm.connectM3u(withScheme(playlist), guide.trim().takeIf { it.isNotBlank() }?.let(::withScheme).orEmpty(), name.trim())
                    }
                } else if (name.isBlank() || server.isBlank() || username.isBlank() || password.isBlank()) {
                    showFillWarning = true
                } else {
                    showFillWarning = false
                    var normalized = server.trim()
                    if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
                        normalized = "http://$normalized"
                    }
                    vm.connect(normalized, username.trim(), password.trim(), name.trim())
                }
            },
            enabled = !vm.loading,
            modifier = column.height(if (tv) 42.dp else 52.dp)
        ) {
            if (vm.loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(stringResource(R.string.login_button), fontSize = if (tv) 14.sp else 16.sp)
            }
        }

        if (showFillWarning) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.login_fill_all),
                color = MaterialTheme.colorScheme.error
            )
        }
        if (vm.loginError) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.login_error),
                color = MaterialTheme.colorScheme.error
            )
        }
        if (onBack != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
        }
    }
}

/** "Xtream" or "M3U-link": which kind of account is being added. */
@Composable
fun AccountKindChoice(
    kind: String,
    modifier: Modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
    padding: Dp = 12.dp,
    onChange: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
    ) {
        listOf("xtream" to R.string.account_kind_xtream, "m3u" to R.string.account_kind_m3u).forEach { (key, label) ->
            val selected = kind == key
            Box(
                Modifier
                    .weight(1f)
                    .tvClickable(cornerRadius = 22) { onChange(key) }
                    .background(
                        if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
                        RoundedCornerShape(22.dp)
                    )
                    .padding(vertical = padding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** "example.com/list.m3u" -> "http://example.com/list.m3u". */
fun withScheme(url: String): String {
    val t = url.trim()
    return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "http://$t"
}
