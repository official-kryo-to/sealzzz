package app.tokkie.playback

import androidx.media3.common.Player
import app.tokkie.data.LibraryRepository
import app.tokkie.data.Prefs
import app.tokkie.data.db.Track

data class SavedQueue(val tracks: List<Track>, val index: Int, val positionMs: Long)

/** Persists the play queue, current item, position, shuffle and repeat across process death. */
class QueueStore(private val prefs: Prefs, private val library: LibraryRepository) {
    fun save(player: Player) {
        val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        prefs.savedQueue = ids
        prefs.savedQueueIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        prefs.savedPositionMs = player.currentPosition.coerceAtLeast(0)
        prefs.savedShuffle = player.shuffleModeEnabled
        prefs.savedRepeatMode = player.repeatMode
    }

    fun savePosition(player: Player) {
        prefs.savedPositionMs = player.currentPosition.coerceAtLeast(0)
    }

    /** Loads the saved queue, skipping tracks deleted since. Null when there is nothing to resume. */
    suspend fun load(): SavedQueue? {
        val ids = prefs.savedQueue
        if (ids.isEmpty()) return null
        val savedIndex = prefs.savedQueueIndex.coerceIn(0, ids.lastIndex)
        val currentId = ids[savedIndex]
        val tracks = library.getTracks(ids)
        if (tracks.isEmpty()) return null
        val index = tracks.indexOfFirst { it.id == currentId }
        return if (index >= 0) SavedQueue(tracks, index, prefs.savedPositionMs)
        else SavedQueue(tracks, 0, 0L)
    }
}
