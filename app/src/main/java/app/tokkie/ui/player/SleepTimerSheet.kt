package app.tokkie.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.tokkie.playback.SleepTimer
import app.tokkie.ui.components.formatDuration
import kotlinx.coroutines.delay

@Composable
fun SleepTimerSheet(timer: SleepTimer, state: SleepTimer.State, onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) {
        while (state is SleepTimer.State.Until) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            val status =
                when (state) {
                    SleepTimer.State.Off -> "Off"
                    SleepTimer.State.EndOfTrack -> "Stops at the end of this track"
                    is SleepTimer.State.Until -> "Stops in ${formatDuration(state.endsAtMs - now)}"
                }
            Text(
                status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.size(8.dp))
            listOf(5, 15, 30, 45, 60).forEach { minutes ->
                Option("$minutes minutes") {
                    timer.start(minutes)
                    onDismiss()
                }
            }
            Option("End of track") {
                timer.endOfTrack()
                onDismiss()
            }
            if (state !is SleepTimer.State.Off) {
                Option("Turn off") {
                    timer.cancel()
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun Option(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
    )
}
