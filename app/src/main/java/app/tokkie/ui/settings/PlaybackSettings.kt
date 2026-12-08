package app.tokkie.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.data.Prefs
import app.tokkie.playback.AudioEffects
import app.tokkie.ui.theme.MonoMedium
import kotlin.math.roundToInt

/** Settings → Playback: crossfade, speed, skip silence, equalizer, bass boost. */
@Composable
fun PlaybackSettings(prefs: Prefs) {
    val crossfade by prefs.crossfadeMs.collectAsStateWithLifecycle()
    val speed by prefs.playbackSpeed.collectAsStateWithLifecycle()
    val skip by prefs.skipSilence.collectAsStateWithLifecycle()
    val eq by prefs.eqPreset.collectAsStateWithLifecycle()
    val bass by prefs.bassBoost.collectAsStateWithLifecycle()
    val presets = remember { AudioEffects.presetNames() }

    SliderRow(
        title = "Crossfade",
        value = crossfade / 1000f,
        range = 0f..12f,
        steps = 11,
        label = { if (it < 0.5f) "Off" else "${it.roundToInt()} s" },
        subtitle = "Blend the end of each track into the next.",
        onDone = { prefs.setCrossfadeMs((it.roundToInt()) * 1000) },
    )
    SliderRow(
        title = "Speed",
        value = speed,
        range = 0.5f..2f,
        steps = 5,
        label = { "%.2f×".format(it).replace(".00×", "×") },
        subtitle = "Pitch stays the same. 1× is normal.",
        onDone = { prefs.setPlaybackSpeed((it * 4).roundToInt() / 4f) },
    )
    SwitchRow("Skip silence", "Trim silent gaps at the start and end of tracks.", skip, prefs::setSkipSilence)
    if (presets.isNotEmpty()) {
        var open by remember { mutableStateOf(false) }
        Box {
            Row(
                Modifier.fillMaxWidth().clickable { open = true }.heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Equalizer", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        presets.getOrNull(eq) ?: "Off",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(Icons.Outlined.ExpandMore, null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("Off") }, onClick = { open = false; prefs.setEqPreset(-1) })
                presets.forEachIndexed { i, name -> DropdownMenuItem(text = { Text(name) }, onClick = { open = false; prefs.setEqPreset(i) }) }
            }
        }
    }
    SliderRow(
        title = "Bass boost",
        value = bass / 1000f * 10f,
        range = 0f..10f,
        steps = 9,
        label = { if (it < 0.5f) "Off" else "${it.roundToInt()}" },
        subtitle = "Uses your phone's bass boost; some phones only apply it on headphones.",
        onDone = { prefs.setBassBoost((it.roundToInt()) * 100) },
    )
}

@Composable
private fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    label: (Float) -> String,
    subtitle: String,
    onDone: (Float) -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var local by remember { mutableFloatStateOf(value) }
    val shown = if (dragging) local else value
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(label(shown), style = MonoMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = shown,
            onValueChange = {
                dragging = true
                local = it
            },
            onValueChangeFinished = {
                dragging = false
                onDone(local)
            },
            valueRange = range,
            steps = steps,
            colors =
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.onSurface,
                    activeTrackColor = MaterialTheme.colorScheme.onSurface,
                    inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                ),
        )
    }
}
