package app.tokkie.ui.arcade

import app.tokkie.ui.theme.ScopedTheme
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.core.view.WindowCompat
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import android.view.SurfaceView
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.db.GameScore
import app.tokkie.data.db.Track
import app.tokkie.games.BeatGrid
import app.tokkie.games.Difficulty
import app.tokkie.games.Onset
import app.tokkie.games.SongClock
import app.tokkie.games.Tempo
import app.tokkie.games.rememberGameAudio
import app.tokkie.stats.Game
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Everything a track game is built from. */
class TrackGameSetup(val track: Track, val onsets: List<Onset>, val grid: BeatGrid, val difficulty: Difficulty)

class RunResult(
    val headline: String,
    val big: String,
    val stats: List<Pair<String, String>>,
    val score: Int,
    val accuracy: Float,
    val maxCombo: Int,
    /** Beat Drop: a suggested change to the audio sync offset, from the player's average timing. */
    val syncChange: Long? = null,
)

/**
 * One play of a track game. The host calls [step] once per vsync with smooth song time, then
 * redraws the canvas through [draw]; only the draw phase is invalidated each frame, so the rest of
 * the UI doesn't recompose. HUD values live in Compose state and change only when they change.
 */
abstract class TrackGameRun {
    /** Haptic feedback hook (HapticFeedbackConstants). */
    var haptic: (Int) -> Unit = {}

    /** Draws floating labels on the canvas (set by the host). */
    lateinit var labels: CanvasLabels

    /** One shared particle pool per run. */
    val particles = Particles()

    /** Guards game state: the render thread steps/draws under it, touch handlers mutate under it. */
    val lock = Any()

    /** One-line instructions shown during the countdown. */
    abstract val hint: String

    abstract fun step(t: Long)

    /** The run ended early (out of lives, tower fell, …). */
    abstract val over: Boolean

    /** The run is finished before the audio ends (e.g. all notes judged). */
    open fun done(t: Long): Boolean = false

    abstract fun DrawScope.draw(t: Long, c: ColorScheme)

    /**
     * Pointer handling (UI thread); [songTime] maps an event's uptime to song time, [live] is false
     * while paused. Mutate game state only inside `synchronized(lock)`.
     */
    abstract suspend fun PointerInputScope.input(songTime: (Long) -> Long, live: () -> Boolean)

    @Composable open fun BoxScope.Hud(c: ColorScheme) {}

    abstract fun result(completed: Boolean): RunResult
}

private enum class Phase { Countdown, Playing, Results }

@Composable
fun TrackGameScreen(
    container: AppContainer,
    game: Game,
    trackId: Long,
    difficulty: Difficulty,
    onExit: () -> Unit,
    create: (TrackGameSetup) -> TrackGameRun,
) {
    val track by remember(trackId) { container.library.track(trackId) }.collectAsStateWithLifecycle(null)
    val beats = rememberBeats(container, track)
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { container.player.pause() }
    val title = if (game == Game.BEAT_DROP) "${game.title} · ${difficulty.label}" else game.title

    val accent by produceState<Color?>(null, track?.coverPath) {
        value = withContext(Dispatchers.IO) { CoverAccent.of(track?.coverPath) } ?: CoverAccent.FALLBACK
    }
    val scheme = gameColors(MaterialTheme.colorScheme, accent ?: CoverAccent.FALLBACK)
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = controller?.isAppearanceLightStatusBars
        val navBefore = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (before != null) controller.isAppearanceLightStatusBars = before
            if (navBefore != null) controller.isAppearanceLightNavigationBars = navBefore
        }
    }

    ScopedTheme(scheme) {
        GameScaffold(title = title, onClose = onExit) {
            when (val b = beats) {
                BeatsState.Loading -> CenterMessage("Listening for the beat…", track?.title, busy = true)
                is BeatsState.Failed -> CenterMessage("Can't play this one", b.message, action = "Back" to onExit)
                is BeatsState.Ready -> {
                    val t = track ?: return@GameScaffold
                    if (accent == null) return@GameScaffold
                    val grid = remember(b) { Tempo.estimate(b.onsets) ?: BeatGrid(500, 0) }
                    key(attempt) {
                        TrackGameRunHost(
                            container = container,
                            game = game,
                            track = t,
                            run = remember { create(TrackGameSetup(t, b.onsets, grid, difficulty)) },
                            onRetry = { attempt++ },
                            onExit = onExit,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackGameRunHost(
    container: AppContainer,
    game: Game,
    track: Track,
    run: TrackGameRun,
    onRetry: () -> Unit,
    onExit: () -> Unit,
) {
    val audio = rememberGameAudio()
    val offset by container.prefs.gameOffsetMs.collectAsStateWithLifecycle()
    val sampler = remember { AudioSampler(audio) }
    val clock = remember { SongClock(sampler::estimate) { sampler.playing } }
    clock.offsetMs = offset.toLong()
    var phase by remember { mutableStateOf(Phase.Countdown) }
    var paused by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<RunResult?>(null) }
    var previousBest by remember { mutableStateOf<Int?>(null) }
    var ending by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    run.haptic = { kind -> view.post { view.performHapticFeedback(kind) } }
    val measurer = rememberTextMeasurer(cacheSize = 64)
    run.labels = remember(measurer) { CanvasLabels(measurer) }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val loop =
        remember {
            GameRenderLoop(run, clock, sampler, colors, density) { completed -> view.post { ending = completed } }
                .also { it.lastT = -offset.toLong() }
        }
    loop.steady60 = container.prefs.gameSteady60.collectAsStateWithLifecycle().value
    loop.showFps = container.prefs.gameShowFps.collectAsStateWithLifecycle().value

    DisposableEffect(Unit) {
        sampler.start()
        onDispose {
            sampler.stop()
            loop.release()
        }
    }
    LaunchedEffect(Unit) { audio.load(track.filePath) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (phase == Phase.Playing) {
            paused = true
        }
    }
    BackHandler(enabled = phase == Phase.Playing && !paused) { paused = true }

    fun finish(completed: Boolean) {
        if (phase == Phase.Results) return
        loop.active = false
        audio.pause()
        val r = synchronized(run.lock) { run.result(completed) }
        result = r
        phase = Phase.Results
        scope.launch {
            previousBest =
                container.stats.saveScore(
                    GameScore(game = game.id, trackId = track.id, score = r.score, accuracy = r.accuracy, maxCombo = r.maxCombo)
                ) ?: -1
        }
    }

    LaunchedEffect(ending) { ending?.let { finish(it) } }
    LaunchedEffect(phase, paused) {
        if (phase != Phase.Playing) return@LaunchedEffect
        if (paused) {
            loop.active = false
            audio.pause()
            sampler.sample()
        } else {
            clock.reset()
            audio.play()
            loop.active = true
        }
    }

    val r = result
    if (phase == Phase.Results && r != null) {
        val best = previousBest
        ResultsPanel(
            headline = r.headline,
            big = r.big,
            stats = r.stats,
            newBest = best != null && r.score > best && r.score > 0,
            onRetry = onRetry,
            onDone = onExit,
            extra =
                r.syncChange?.let { change ->
                    {
                        SyncSuggestion(change, offset) { container.prefs.setGameOffsetMs(offset + change.toInt()) }
                    }
                },
        )
        return
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx -> SurfaceView(ctx).apply { holder.addCallback(loop) } },
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().pointerInput(run) {
                with(run) { input(clock::at) { phase == Phase.Playing && !paused } }
            }
        )
        with(run) { Hud(colors) }
        if (phase == Phase.Countdown) {
            Column(Modifier.align(Alignment.Center).padding(horizontal = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(200.dp)) { Countdown(onDone = { phase = Phase.Playing }) }
                Spacer(Modifier.height(8.dp))
                Text(run.hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (paused) PausedOverlay(onResume = { paused = false }, onQuit = onExit)
    }
}

/** The run for each track game. */
fun trackGameRun(game: Game, setup: TrackGameSetup): TrackGameRun =
    when (game) {
        Game.BEAT_DROP -> BeatDropRun(setup)
        Game.WAVE_RIDER -> WaveRiderRun(setup)
        Game.BEAT_STACK -> BeatStackRun(setup)
        Game.PULSE_DODGE -> PulseDodgeRun(setup)
        Game.BEAT_SNAKE -> BeatSnakeRun(setup)
        else -> error("${game.id} isn't played to a track")
    }
