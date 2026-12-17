package app.tokkie.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tokkie.data.db.Track

enum class TrackAction(val label: String) {
    PlayNext("Play next"),
    AddToQueue("Add to queue"),
    AddToPlaylists("Add to playlists…"),
    RemoveFromPlaylist("Remove from this playlist"),
    Edit("Edit details"),
    ChangeCover("Change cover"),
    ResetCover("Use original cover"),
    Delete("Delete"),
}

/** The one splash of colour in lists: a filled heart. */
val FavouriteRed = Color(0xFFFF375F)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    actions: List<TrackAction>,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onAction: (TrackAction) -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Null outside selection mode; otherwise whether this row is ticked. */
    selected: Boolean? = null,
    /** Long-press: starts selecting. */
    onLongClick: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .background(if (selected == true) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .combinedClickable(
                onClick = onClick,
                onLongClick =
                    onLongClick?.let { f ->
                        {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            f()
                        }
                    },
            )
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                if (selected) "Selected" else "Not selected",
                tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(end = 14.dp).size(24.dp),
            )
        }
        leading?.invoke()
        Box {
            CoverImage(track.coverPath, Modifier.size(56.dp), shape = MaterialTheme.shapes.small)
            if (isCurrent) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                    modifier = Modifier.size(56.dp),
                ) {
                    Icon(Icons.Outlined.GraphicEq, "Now playing", tint = Color.White, modifier = Modifier.padding(16.dp))
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${track.artist} · ${formatDuration(track.durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected != null) {
            Spacer(Modifier.width(12.dp))
            return@Row
        }
        IconButton(onClick = onFavorite, modifier = Modifier.size(48.dp)) {
            Icon(
                if (track.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (track.isFavorite) "Remove from Favourites" else "Add to Favourites",
                tint = if (track.isFavorite) FavouriteRed else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (action in actions) {
                    if (action == TrackAction.ResetCover && track.customCoverPath == null) continue
                    DropdownMenuItem(
                        text = {
                            Text(
                                action.label,
                                color = if (action == TrackAction.Delete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        onClick = {
                            menu = false
                            onAction(action)
                        },
                    )
                }
            }
        }
        trailing?.invoke()
    }
}
