package app.tokkie.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** One downloaded audio file. */
@Entity(
    tableName = "tracks",
    indices = [Index("videoId"), Index("sourceUrl"), Index("addedAt")],
)
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Display title (TikTok sound name, or the video caption for "original sound"). */
    val title: String,
    /** Display artist (sound artist, falls back to the uploader). */
    val artist: String,
    /** Raw uploader / account name as reported by yt-dlp. */
    val uploader: String,
    val sourceUrl: String,
    /** yt-dlp extractor id, used to detect duplicates of the same video. */
    val videoId: String? = null,
    val durationMs: Long = 0,
    val filePath: String,
    val fileSize: Long = 0,
    /** Square cover cut from the TikTok thumbnail. */
    val thumbnailPath: String? = null,
    /** User-picked cover. Wins over [thumbnailPath] when set. */
    val customCoverPath: String? = null,
    val isFavorite: Boolean = false,
    val favoritedAt: Long? = null,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val coverPath: String?
        get() = customCoverPath ?: thumbnailPath
}

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Picked with the photo picker; when null the cover is a 2x2 grid of the first tracks. */
    val customCoverPath: String? = null,
    /** The built-in Favourites playlist: always first, cannot be deleted or renamed. */
    val isBuiltIn: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val FAVOURITES_ID = 1L
        const val FAVOURITES_NAME = "Favourites"
    }
}

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys =
        [
            ForeignKey(
                entity = Playlist::class,
                parentColumns = ["id"],
                childColumns = ["playlistId"],
                onDelete = ForeignKey.CASCADE,
            ),
            ForeignKey(
                entity = Track::class,
                parentColumns = ["id"],
                childColumns = ["trackId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
    indices = [Index("trackId"), Index(value = ["playlistId", "position"])],
)
data class PlaylistTrack(
    val playlistId: Long,
    val trackId: Long,
    val position: Int,
    val addedAt: Long = System.currentTimeMillis(),
)

/** Row used to build playlist summaries (count + the first four covers). */
data class PlaylistEntryCover(val playlistId: Long, val trackId: Long, val position: Int, val coverPath: String?)
