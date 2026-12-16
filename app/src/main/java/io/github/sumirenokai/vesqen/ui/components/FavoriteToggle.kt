package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack

/** The heart that shows and changes a track's favorite state, on Now and in its track details. */
@Composable
internal fun FavoriteToggle(track: AudioTrack?, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val favorite = track?.isFavorite == true
    IconToggleButton(
        checked = favorite,
        onCheckedChange = onToggle,
        enabled = track != null,
        modifier = modifier.size(48.dp),
    ) {
        Icon(
            if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            stringResource(if (favorite) R.string.remove_favorite else R.string.favorite),
            tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
