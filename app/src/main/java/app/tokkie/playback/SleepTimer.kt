package app.tokkie.playback

import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Pauses playback after a delay, or at the end of the current track. */
class SleepTimer(private val scope: CoroutineScope) {
    sealed interface State {
        data object Off : State

        data class Until(val endsAtMs: Long) : State

        data object EndOfTrack : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state.asStateFlow()
    private var job: Job? = null
    private var player: Player? = null

    /** Called by the playback service; the timer only works while a player exists. */
    fun attach(player: Player) {
        this.player = player
    }

    fun detach() {
        cancel()
        player = null
    }

    fun start(minutes: Int) {
        val player = player ?: return
        cancel()
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        _state.value = State.Until(endsAt)
        job =
            scope.launch {
                while (isActive && System.currentTimeMillis() < endsAt) delay(1_000)
                player.pause()
                _state.value = State.Off
            }
    }

    fun endOfTrack() {
        val player = player ?: return
        cancel()
        _state.value = State.EndOfTrack
        val startItem = player.currentMediaItemIndex
        job =
            scope.launch {
                // Poll so we stop right at the boundary even with repeat-one.
                while (isActive) {
                    val remaining = player.duration - player.currentPosition
                    if (player.currentMediaItemIndex != startItem || (player.duration > 0 && remaining in 0..400)) {
                        player.pause()
                        break
                    }
                    delay(200)
                }
                _state.value = State.Off
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.value = State.Off
    }
}
