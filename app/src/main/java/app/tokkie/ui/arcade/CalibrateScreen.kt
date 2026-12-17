package app.tokkie.ui.arcade

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.games.Calibration
import app.tokkie.games.SongClock
import app.tokkie.games.rememberGameAudio
import app.tokkie.ui.theme.GeistMono
import app.tokkie.ui.theme.ScopedTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tap along to clicks to measure how late your headphones or speakers play sound. Nothing on
 * screen moves with the beat, so the taps follow your ears alone.
 */
@Composable
fun CalibrateScreen(container: AppContainer, onExit: () -> Unit) {
    val context = LocalContext.current
    val audio = rememberGameAudio()
    val sampler = remember { AudioSampler(audio) }
    val clock = remember { SongClock(sampler::estimate) { sampler.playing } }
    val errors = remember { mutableStateListOf<Long>() }
    var taps by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<Calibration.Outcome?>(null) }
    val current by container.prefs.gameOffsetMs.collectAsStateWithLifecycle()
    val press = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { container.player.pause() }

    DisposableEffect(Unit) {
        sampler.start()
        onDispose { sampler.stop() }
    }

    fun start() {
        errors.clear()
        taps = 0
        outcome = null
        scope.launch {
            val file = File(context.cacheDir, "tokkie-clicks.wav")
            withContext(Dispatchers.IO) { if (!file.exists()) Calibration.writeClickTrack(file) }
            audio.load(file.absolutePath)
            clock.reset()
            audio.play()
            running = true
            // Keep the clock fed, and stop at the end of the click track.
            while (running) {
                withFrameMillis { clock.onFrame(System.nanoTime()) }
                if (sampler.ended || sampler.positionMs > Calibration.endMs + 300) {
                    running = false
                    audio.pause()
                    outcome = Calibration.result(errors.toList())
                }
            }
        }
    }

    ScopedTheme(gameColors(MaterialTheme.colorScheme, CoverAccent.FALLBACK)) {
        GameScaffold(title = "Audio sync", onClose = onExit) {
            Column(
                Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val o = outcome
                when {
                    o is Calibration.Outcome.Offset -> {
                        Text("YOUR DELAY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${o.ms} ms", fontFamily = GeistMono, fontSize = 56.sp)
                        Text(
                            "Your taps were within about ${o.spreadMs} ms of each other. Audio sync is ${current} ms now.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = { container.prefs.setGameOffsetMs(o.ms); onExit() }, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 52.dp)) {
                            Text("Use ${o.ms} ms")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = ::start, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
                    }
                    o != null -> {
                        Text(if (o == Calibration.Outcome.TooFewTaps) "Not enough taps" else "Taps were too uneven", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(8.dp))
                        Text("Tap once on every click, keeping a steady rhythm.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(24.dp))
                        Button(onClick = ::start, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 52.dp)) { Text("Try again") }
                    }
                    !running -> {
                        Text("Tap along to the clicks", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Put on the headphones or speakers you play with. You'll hear ${Calibration.CLICKS} clicks: tap the circle on each one, by ear. It takes about 15 seconds.",
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(28.dp))
                        Button(onClick = ::start, shape = MaterialTheme.shapes.small, modifier = Modifier.heightIn(min = 52.dp)) { Text("Start") }
                    }
                    else -> {
                        Text("Tap on every click", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(32.dp))
                        Box(
                            Modifier.size(220.dp).scale(press.value).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), CircleShape)
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            val e = awaitPointerEvent()
                                            for (c in e.changes) {
                                                if (!c.pressed || c.previousPressed) continue
                                                c.consume()
                                                val t = clock.at(c.uptimeMillis.takeIf { it > 0 } ?: SystemClock.uptimeMillis())
                                                Calibration.errorOf(t)?.let { errors += it }
                                                taps++
                                                scope.launch {
                                                    press.snapTo(0.92f)
                                                    press.animateTo(1f, tween(160))
                                                }
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("TAP", fontFamily = GeistMono, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(24.dp))
                        Row { Text("$taps taps", fontFamily = GeistMono, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}
