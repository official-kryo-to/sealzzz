package app.tokkie.games

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/**
 * A private ExoPlayer for games. It takes audio focus, so the main player pauses by itself while a
 * game runs; it never touches the user's queue.
 */
class GameAudio(context: Context) {
    val player: ExoPlayer =
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_GAME).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .build()

    fun load(path: String, startMs: Long = 0) {
        player.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))), startMs)
        player.prepare()
    }

    val positionMs: Long get() = player.currentPosition
    val isEnded: Boolean get() = player.playbackState == Player.STATE_ENDED
    val isReady: Boolean get() = player.playbackState == Player.STATE_READY

    fun play() = player.play()

    fun pause() = player.pause()

    fun release() = player.release()
}

@OptIn(UnstableApi::class)
@Composable
fun rememberGameAudio(): GameAudio {
    val context = LocalContext.current
    val audio = remember { GameAudio(context) }
    DisposableEffect(audio) { onDispose { audio.release() } }
    return audio
}
