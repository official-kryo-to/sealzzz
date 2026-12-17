package app.tokkie.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tokkie.ui.theme.tokkieTopBarColors

/** Readable on both the light and the dark inverse bar. */
private val DeleteRed = androidx.compose.ui.graphics.Color(0xFFFF453A)

/** Pure helpers for multi-select, unit-tested. */
object SelectionLogic {
    fun toggle(selection: Set<Long>, id: Long): Set<Long> = if (id in selection) selection - id else selection + id

    /** "Select all" when not everything shown is ticked, otherwise "none". */
    fun toggleAll(selection: Set<Long>, shown: List<Long>): Set<Long> =
        if (shown.isNotEmpty() && selection.containsAll(shown)) selection - shown.toSet() else selection + shown

    fun label(n: Int) = if (n == 0) "Select songs" else if (n == 1) "1 selected" else "$n selected"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionTopBar(count: Int, allSelected: Boolean, onClose: () -> Unit, onToggleAll: () -> Unit) {
    TopAppBar(
        colors = tokkieTopBarColors(),
        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Stop selecting") } },
        title = { Text(SelectionLogic.label(count), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = { TextButton(onClick = onToggleAll) { Text(if (allSelected) "Select none" else "Select all") } },
    )
}

/** What the floating bar can do with the selected songs. */
enum class BulkAction(val label: String, val icon: ImageVector) {
    AddToPlaylist("Playlist", Icons.AutoMirrored.Outlined.PlaylistAdd),
    PlayNext("Play next", Icons.Outlined.PlaylistPlay),
    AddToQueue("Queue", Icons.AutoMirrored.Outlined.QueueMusic),
    Favourite("Favourite", Icons.Outlined.FavoriteBorder),
    RemoveFromPlaylist("Remove", Icons.Outlined.RemoveCircleOutline),
    Delete("Delete", Icons.Outlined.DeleteOutline),
}

/** Floating action bar for a selection, in inverse colours so it reads on any background. */
@Composable
fun SelectionActionBar(count: Int, actions: List<BulkAction>, onAction: (BulkAction) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Surface(
        color = c.inverseSurface,
        contentColor = c.inverseOnSurface,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 12.dp,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (a in actions) {
                val enabled = count > 0
                Column(
                    Modifier.weight(1f).clickable(enabled = enabled) { onAction(a) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        a.icon,
                        null,
                        tint = if (!enabled) c.inverseOnSurface.copy(alpha = 0.4f) else if (a == BulkAction.Delete) DeleteRed else c.inverseOnSurface,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(a.label, style = MaterialTheme.typography.labelSmall, color = c.inverseOnSurface.copy(alpha = if (enabled) 1f else 0.4f), maxLines = 1)
                }
            }
        }
    }
}
