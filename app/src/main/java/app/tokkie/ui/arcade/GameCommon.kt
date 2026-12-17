package app.tokkie.ui.arcade

import app.tokkie.ui.theme.InkFor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import app.tokkie.ui.theme.hairline
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tokkie.AppContainer
import app.tokkie.data.db.Track
import app.tokkie.games.Onset
import app.tokkie.ui.theme.Geist
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.MonoSmall
import java.text.NumberFormat
import kotlinx.coroutines.delay

fun formatScore(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** Full-screen game frame: close and pause buttons over a page-colored background. */
@Composable
fun GameScaffold(
    title: String,
    onClose: () -> Unit,
    onPause: (() -> Unit)? = null,
    hud: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    InkFor(MaterialTheme.colorScheme) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Quit") }
            Text(title.uppercase(), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            hud()
            if (onPause != null) IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Pause, "Pause") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
    }
    }
}

/** Loads (or computes, the first time) a track's beats. */
sealed interface BeatsState {
    data object Loading : BeatsState
    data class Ready(val onsets: List<Onset>) : BeatsState
    data class Failed(val message: String) : BeatsState
}

@Composable
fun rememberBeats(container: AppContainer, track: Track?): BeatsState {
    var state by remember(track?.id) { mutableStateOf<BeatsState>(BeatsState.Loading) }
    LaunchedEffect(track?.id) {
        if (track == null) return@LaunchedEffect
        state =
            runCatching { container.beatMaps.onsets(track) }
                .fold(
                    { if (it.size < 8) BeatsState.Failed("This track is too quiet or too short to find a beat.") else BeatsState.Ready(it) },
                    { BeatsState.Failed("Couldn't read this track: ${it.message}") },
                )
    }
    return state
}

@Composable
fun CenterMessage(title: String, body: String? = null, busy: Boolean = false, action: Pair<String, () -> Unit>? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(20.dp))
        }
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(8.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Button(onClick = action.second, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) { Text(action.first) }
        }
    }
}

/** "Track title — artist" header used before a run starts. */
@Composable
fun TrackBadge(track: Track) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** 3 · 2 · 1, then [onDone]. */
@Composable
fun Countdown(onDone: () -> Unit) {
    var n by remember { mutableIntStateOf(3) }
    val scale = remember { Animatable(1.6f) }
    LaunchedEffect(Unit) {
        while (n > 0) {
            scale.snapTo(1.6f)
            scale.animateTo(1f, tween(500))
            delay(150)
            n--
        }
        onDone()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (n > 0) {
            Text(
                "$n",
                fontFamily = GeistMono,
                fontSize = 120.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.scale(scale.value).graphicsLayer { alpha = (2f - scale.value).coerceIn(0f, 1f) },
            )
        }
    }
}

/** The end-of-game card. */
@Composable
fun ResultsPanel(
    headline: String,
    big: String,
    stats: List<Pair<String, String>>,
    newBest: Boolean,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(600)) }
    Column(
        Modifier.fillMaxSize().padding(28.dp).graphicsLayer {
            alpha = enter.value
            translationY = (1f - enter.value) * 60f
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(headline.uppercase(), style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Text(big, fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 96.sp, letterSpacing = (-4).sp, lineHeight = 100.sp)
        if (newBest) {
            Spacer(Modifier.height(4.dp))
            Box(
                Modifier.background(MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.extraSmall).padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text("NEW BEST", style = MonoSmall, color = MaterialTheme.colorScheme.surface)
            }
        }
        Spacer(Modifier.height(28.dp))
        Column(Modifier.fillMaxWidth()) {
            stats.forEach { (label, value) ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(value, fontFamily = GeistMono, fontSize = 15.sp)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (extra != null) {
            Spacer(Modifier.height(16.dp))
            extra()
        }
        Spacer(Modifier.height(28.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onDone, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp).width(130.dp)) { Text("Done") }
            Button(onClick = onRetry, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp).width(130.dp)) { Text("Play again") }
        }
    }
}

/** Overlay shown while a game is paused. */
@Composable
fun PausedOverlay(onResume: () -> Unit, onQuit: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Paused", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onResume, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp).width(180.dp)) { Text("Resume") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onQuit, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp).width(180.dp)) { Text("Quit") }
        }
    }
}

/** After a rhythm run: "you tapped 40 ms late on average", with a button to fix the sync. */
@Composable
fun SyncSuggestion(change: Long, current: Int, onApply: () -> Unit) {
    var applied by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().border(hairline(), MaterialTheme.shapes.medium).padding(14.dp),
    ) {
        Text(
            if (change > 0) "You tapped ${change} ms late on average." else "You tapped ${-change} ms early on average.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Headphones and speakers add delay. Audio sync is ${current} ms now.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                onApply()
                applied = true
            },
            enabled = !applied,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(if (applied) "Applied: ${current} ms" else "Set audio sync to ${current + change} ms")
        }
    }
}
