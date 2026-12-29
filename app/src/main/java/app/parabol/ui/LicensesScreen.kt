package app.parabol.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** The files of docs/licenses, which are packed into the app. */
val LicenseFiles = listOf("NOTICES.txt", "GPL-3.0.txt", "Apache-2.0.txt", "InstrumentSans-OFL.txt")

/** Parabol's own license and those of the components in it, as the licenses require. */
@Composable
fun LicensesScreen() {
    val context = LocalContext.current
    // In parts that can take the focus, so a remote can scroll through the text.
    val parts = remember {
        LicenseFiles.flatMap { file ->
            context.assets.open(file).bufferedReader().use { it.readText() }
                .replace("\u000c", "").split(Regex("\n\\s*\n")).filter { it.isNotBlank() }.map { it.trim('\n') }
        }
    }
    val first = rememberFirstItemFocus(ready = true)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 860.dp).fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            itemsIndexed(parts) { index, part ->
                Text(
                    part,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvClickable(focusRequester = if (index == 0) first else null) {}
                        .padding(8.dp)
                )
            }
        }
    }
}
