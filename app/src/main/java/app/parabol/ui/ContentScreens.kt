package app.parabol.ui

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import app.parabol.MainViewModel
import app.parabol.R
import app.parabol.data.EpgListing
import app.parabol.data.LiveStream
import app.parabol.data.SeriesStream
import app.parabol.data.VodStream
import app.parabol.playQueue
import app.parabol.playSingle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formats epoch seconds as HH:mm in the device's own timezone. */
fun formatEpochTime(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochSeconds * 1000))
}

// ---------------- Shared components ----------------

@Composable
fun SearchField(
    query: String,
    hint: String = stringResource(R.string.search),
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        label = { Text(hint) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .tvTextField()
    )
}

/**
 * Poster tile for movies and series: one focus target. Long-press toggles the favorite,
 * shown as a star badge on the poster.
 */
@Composable
fun PosterCard(
    title: String,
    imageUrl: String?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    Column(
        Modifier.tvClickable(
            cornerRadius = 10,
            focusRequester = focusRequester,
            onLongClick = onToggleFavorite,
            onClick = onClick
        )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surface)
        ) {
            Artwork(
                url = imageUrl,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                fallbackText = title
            )
            if (isFavorite) {
                Icon(
                    Icons.Default.Star,
                    contentDescription = stringResource(R.string.tab_favorites),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(Color(0x99000000), RoundedCornerShape(50))
                        .padding(4.dp)
                        .size(16.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
        )
    }
}
