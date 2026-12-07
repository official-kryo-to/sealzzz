package app.tokkie.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File

/** Square artwork from a local file, with a soft gradient placeholder. */
@Composable
fun CoverImage(
    path: String?,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.small,
    placeholderIcon: ImageVector = Icons.Rounded.MusicNote,
    iconSize: Dp = 24.dp,
) {
    var failed by remember(path) { mutableStateOf(false) }
    Box(modifier.aspectRatio(1f).clip(shape), contentAlignment = Alignment.Center) {
        if (path == null || failed) {
            Placeholder(placeholderIcon, iconSize)
        } else {
            AsyncImage(
                model = File(path),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        }
    }
}

@Composable
private fun Placeholder(icon: ImageVector, iconSize: Dp) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.secondaryContainer))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = c.onPrimaryContainer.copy(alpha = 0.7f), modifier = Modifier.size(iconSize))
    }
}

/**
 * A playlist cover: the custom picture when set, otherwise a 2x2 grid of the first four track
 * covers (one track: that cover; two or three: the grid repeats them).
 */
@Composable
fun PlaylistCover(
    customCover: String?,
    autoCovers: List<String?>,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    isFavourites: Boolean = false,
    iconSize: Dp = 36.dp,
) {
    val icon = if (isFavourites) Icons.Rounded.Favorite else Icons.AutoMirrored.Rounded.QueueMusic
    when {
        customCover != null -> CoverImage(customCover, modifier, shape, icon, iconSize)
        autoCovers.isEmpty() -> CoverImage(null, modifier, shape, icon, iconSize)
        autoCovers.size == 1 -> CoverImage(autoCovers[0], modifier, shape, icon, iconSize)
        else -> {
            val tiles = autoGridTiles(autoCovers)
            Column(modifier.aspectRatio(1f).clip(shape)) {
                for (row in 0..1) {
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (col in 0..1) {
                            CoverImage(
                                tiles[row * 2 + col],
                                Modifier.weight(1f),
                                shape = androidx.compose.ui.graphics.RectangleShape,
                                placeholderIcon = Icons.Rounded.MusicNote,
                                iconSize = iconSize / 2,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The four tiles of an auto cover, cycling when the playlist has fewer than four tracks. */
fun autoGridTiles(covers: List<String?>): List<String?> =
    if (covers.isEmpty()) List(4) { null } else List(4) { covers[it % covers.size] }
