package app.tokkie.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.tokkie.data.db.Track
import java.io.File

const val EXTRA_FAVORITE = "tokkie.favorite"

fun Track.toMediaItem(): MediaItem {
    val uri = Uri.fromFile(File(filePath))
    return MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        // The URI is dropped when an item crosses from controller to session; requestMetadata
        // survives, so the session callback rebuilds the item from it.
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(coverPath?.let { Uri.fromFile(File(it)) })
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .setExtras(Bundle().apply { putBoolean(EXTRA_FAVORITE, isFavorite) })
                .build()
        )
        .build()
}

/** Restores the playable URI of an item that came from a controller. */
fun MediaItem.withPlayableUri(): MediaItem {
    if (localConfiguration != null) return this
    val uri = requestMetadata.mediaUri ?: return this
    return buildUpon().setUri(uri).build()
}
