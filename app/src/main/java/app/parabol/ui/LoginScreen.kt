package app.parabol.ui

import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parabol.MainViewModel
import app.parabol.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(vm: MainViewModel, onLoggedIn: () -> Unit, onBack: (() -> Unit)? = null) {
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
            Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(56.dp))
            Spacer(Modifier.width(14.dp))
            Image(painterResource(R.drawable.ic_wordmark), contentDescription = "Parabol", modifier = Modifier.height(30.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.login_title),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.account_name_label)) },
            placeholder = { Text(stringResource(R.string.account_name_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = nextFieldActions(),
            modifier = Modifier
                .tvTextField()
                .fillMaxWidth()
                .widthIn(max = 480.dp)
        )
        Spacer(Modifier.height(12.dp))
        AccountKindChoice(kind) { kind = it; showFillWarning = false }
        if (kind == "m3u") {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = playlist,
                onValueChange = { playlist = it },
                label = { Text(stringResource(R.string.m3u_playlist_url)) },
                placeholder = { Text("https://…/playlist.m3u") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                modifier = Modifier.tvTextField().fillMaxWidth().widthIn(max = 480.dp)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = guide,
                onValueChange = { guide = it },
                label = { Text(stringResource(R.string.m3u_guide_url)) },
                supportingText = { Text(stringResource(R.string.m3u_guide_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = nextFieldActions(),
                modifier = Modifier.tvTextField().fillMaxWidth().widthIn(max = 480.dp)
            )
        } else {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                label = { Text(stringResource(R.string.login_server)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                modifier = Modifier
                    .tvTextField()
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.login_username)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = nextFieldActions(),
                modifier = Modifier
                    .tvTextField()
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.login_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = nextFieldActions(),
                modifier = Modifier
                    .tvTextField()
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
            )

        }
        Spacer(Modifier.height(24.dp))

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
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .height(52.dp)
        ) {
            if (vm.loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(stringResource(R.string.login_button), fontSize = 16.sp)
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
            TextButton(onClick = onBack) { Text(stringResource(R.string.recording_cancel_confirm)) }
        }
    }
}

/** "Xtream" or "M3U-link": which kind of account is being added. */
@Composable
fun AccountKindChoice(kind: String, onChange: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().widthIn(max = 480.dp)
    ) {
        listOf("xtream" to R.string.account_kind_xtream, "m3u" to R.string.account_kind_m3u).forEach { (key, label) ->
            val selected = kind == key
            Box(
                Modifier
                    .weight(1f)
                    .tvClickable(cornerRadius = 22) { onChange(key) }
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
                    )
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(label),
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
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
