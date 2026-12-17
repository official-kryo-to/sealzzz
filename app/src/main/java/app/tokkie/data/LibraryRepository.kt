package app.tokkie.data

import androidx.room.withTransaction
import app.tokkie.data.db.Playlist
import app.tokkie.data.db.TokkieDatabase
import app.tokkie.data.db.Track
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class PlaylistSummary(
    val playlist: Playlist,
    val trackCount: Int,
    /** Covers of the first four tracks, in playlist order, used for the auto 2x2 cover. */
    val autoCovers: List<String?>,
)

/** Single entry point to tracks, playlists and favourites. */
class LibraryRepository(private val db: TokkieDatabase, private val covers: CoverStore) {
    private val tracks = db.trackDao()
    private val playlists = db.playlistDao()

    val allTracks: Flow<List<Track>> = tracks.observeAll()
    val totalSize: Flow<Long> = tracks.observeTotalSize()

    val playlistSummaries: Flow<List<PlaylistSummary>> =
        combine(playlists.observeAll(), playlists.observeEntryCovers()) { lists, entries ->
            val byPlaylist = entries.groupBy { it.playlistId }
            lists.map { p ->
                val items = byPlaylist[p.id].orEmpty()
                PlaylistSummary(p, items.size, items.take(4).map { it.coverPath })
            }
        }

    fun track(id: Long): Flow<Track?> = tracks.observe(id)

    fun playlist(id: Long): Flow<Playlist?> = playlists.observe(id)

    fun playlistTracks(id: Long): Flow<List<Track>> = playlists.observeTracks(id)

    suspend fun getTrack(id: Long): Track? = tracks.get(id)

    suspend fun getTracks(ids: List<Long>): List<Track> {
        val byId = tracks.getMany(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    suspend fun getPlaylistTracks(id: Long): List<Track> = playlists.getTracks(id)

    suspend fun getPlaylists(): List<Playlist> = playlists.getAll()

    suspend fun findExisting(videoId: String?, url: String): Track? =
        videoId?.let { tracks.findByVideoId(it) } ?: tracks.findBySourceUrl(url)

    suspend fun ensureFavourites() {
        playlists.insertIfMissing(
            Playlist(
                id = Playlist.FAVOURITES_ID,
                name = Playlist.FAVOURITES_NAME,
                isBuiltIn = true,
                createdAt = 0,
            )
        )
    }

    suspend fun addTrack(track: Track): Long = tracks.insert(track)

    suspend fun updateTrack(track: Track) = tracks.update(track)

    suspend fun renameTrack(id: Long, title: String, artist: String) {
        val t = tracks.get(id) ?: return
        tracks.update(t.copy(title = title.trim().ifEmpty { t.title }, artist = artist.trim()))
    }

    /** Favourites are both a flag on the track and entries in the built-in playlist. */
    suspend fun setFavorite(trackId: Long, favorite: Boolean) {
        db.withTransaction {
            tracks.setFavorite(trackId, favorite, if (favorite) System.currentTimeMillis() else null)
            if (favorite) playlists.append(Playlist.FAVOURITES_ID, trackId)
            else playlists.deleteEntry(Playlist.FAVOURITES_ID, trackId)
        }
    }

    suspend fun toggleFavorite(trackId: Long) {
        val t = tracks.get(trackId) ?: return
        setFavorite(trackId, !t.isFavorite)
    }

    suspend fun createPlaylist(name: String): Long =
        playlists.insert(Playlist(name = name.trim().ifEmpty { "New playlist" }))

    suspend fun renamePlaylist(id: Long, name: String) {
        val p = playlists.get(id) ?: return
        if (p.isBuiltIn || name.isBlank()) return
        playlists.update(p.copy(name = name.trim()))
    }

    suspend fun deletePlaylist(id: Long): Boolean {
        val p = playlists.get(id) ?: return false
        if (p.isBuiltIn) return false
        val deleted = playlists.deleteUserPlaylist(id) > 0
        if (deleted) covers.delete(p.customCoverPath)
        return deleted
    }

    suspend fun setPlaylistCover(id: Long, path: String?) {
        val p = playlists.get(id) ?: return
        if (p.customCoverPath != path) covers.delete(p.customCoverPath)
        playlists.update(p.copy(customCoverPath = path))
    }

    suspend fun setTrackCover(id: Long, path: String?) {
        val t = tracks.get(id) ?: return
        if (t.customCoverPath != path) covers.delete(t.customCoverPath)
        tracks.update(t.copy(customCoverPath = path))
    }

    suspend fun playlistIdsFor(trackId: Long): Set<Long> = playlists.playlistIdsFor(trackId).toSet()

    suspend fun addToPlaylist(playlistId: Long, trackId: Long) {
        if (playlistId == Playlist.FAVOURITES_ID) setFavorite(trackId, true)
        else playlists.append(playlistId, trackId)
    }

    /** Adds several tracks at the end of a playlist, skipping ones already in it; returns how many were added. */
    suspend fun addManyToPlaylist(playlistId: Long, trackIds: List<Long>): Int =
        db.withTransaction {
            var added = 0
            if (playlistId == Playlist.FAVOURITES_ID) {
                for (id in trackIds) {
                    val t = tracks.get(id) ?: continue
                    if (!t.isFavorite) {
                        setFavorite(id, true)
                        added++
                    }
                }
            } else {
                val already = playlists.getTracks(playlistId).map { it.id }.toHashSet()
                for (id in trackIds.distinct()) if (id !in already && playlists.append(playlistId, id)) added++
            }
            added
        }

    suspend fun removeFromPlaylist(playlistId: Long, trackId: Long) {
        if (playlistId == Playlist.FAVOURITES_ID) setFavorite(trackId, false)
        else playlists.deleteEntry(playlistId, trackId)
    }

    /** Applies the checkbox state of the "Add to playlists" dialog. */
    suspend fun setMemberships(trackId: Long, playlistIds: Set<Long>) {
        val current = playlistIdsFor(trackId)
        (playlistIds - current).forEach { addToPlaylist(it, trackId) }
        (current - playlistIds).forEach { removeFromPlaylist(it, trackId) }
    }

    suspend fun reorderPlaylist(playlistId: Long, orderedTrackIds: List<Long>) =
        db.withTransaction { playlists.reorder(playlistId, orderedTrackIds) }

    /** Deletes the audio file, its covers and (via cascade) every playlist entry. */
    suspend fun deleteTrack(trackId: Long) {
        val t = tracks.get(trackId) ?: return
        tracks.delete(t)
        File(t.filePath).delete()
        covers.delete(t.thumbnailPath)
        covers.delete(t.customCoverPath)
    }
}
