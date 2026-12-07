package app.tokkie.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC") fun observeAll(): Flow<List<Track>>

    @Query("SELECT * FROM tracks WHERE id = :id") suspend fun get(id: Long): Track?
    @Query("SELECT * FROM tracks") suspend fun getAll(): List<Track>

    @Query("SELECT * FROM tracks WHERE id = :id") fun observe(id: Long): Flow<Track?>

    @Query("SELECT * FROM tracks WHERE id IN (:ids)") suspend fun getMany(ids: List<Long>): List<Track>

    @Query("SELECT * FROM tracks WHERE videoId = :videoId LIMIT 1")
    suspend fun findByVideoId(videoId: String): Track?

    @Query("SELECT * FROM tracks WHERE sourceUrl = :url LIMIT 1")
    suspend fun findBySourceUrl(url: String): Track?

    @Insert suspend fun insert(track: Track): Long

    @Update suspend fun update(track: Track)

    @Delete suspend fun delete(track: Track)

    @Query("UPDATE tracks SET isFavorite = :favorite, favoritedAt = :at WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, at: Long?)

    @Query("SELECT COALESCE(SUM(fileSize), 0) FROM tracks") fun observeTotalSize(): Flow<Long>
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY isBuiltIn DESC, createdAt ASC")
    fun observeAll(): Flow<List<Playlist>>

    @Query("SELECT * FROM playlists ORDER BY isBuiltIn DESC, createdAt ASC")
    suspend fun getAll(): List<Playlist>

    @Query("SELECT * FROM playlists WHERE id = :id") fun observe(id: Long): Flow<Playlist?>

    @Query("SELECT * FROM playlists WHERE id = :id") suspend fun get(id: Long): Playlist?

    @Insert suspend fun insert(playlist: Playlist): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIfMissing(playlist: Playlist): Long

    @Update suspend fun update(playlist: Playlist)

    @Query("DELETE FROM playlists WHERE id = :id AND isBuiltIn = 0") suspend fun deleteUserPlaylist(id: Long): Int

    @Query(
        """SELECT t.* FROM tracks t JOIN playlist_tracks pt ON pt.trackId = t.id
           WHERE pt.playlistId = :playlistId ORDER BY pt.position ASC"""
    )
    fun observeTracks(playlistId: Long): Flow<List<Track>>

    @Query(
        """SELECT t.* FROM tracks t JOIN playlist_tracks pt ON pt.trackId = t.id
           WHERE pt.playlistId = :playlistId ORDER BY pt.position ASC"""
    )
    suspend fun getTracks(playlistId: Long): List<Track>

    @Query(
        """SELECT pt.playlistId AS playlistId, pt.trackId AS trackId, pt.position AS position,
                  COALESCE(t.customCoverPath, t.thumbnailPath) AS coverPath
           FROM playlist_tracks pt JOIN tracks t ON t.id = pt.trackId
           ORDER BY pt.playlistId, pt.position"""
    )
    fun observeEntryCovers(): Flow<List<PlaylistEntryCover>>

    @Query("SELECT playlistId FROM playlist_tracks WHERE trackId = :trackId")
    suspend fun playlistIdsFor(trackId: Long): List<Long>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEntry(entry: PlaylistTrack): Long

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun deleteEntry(playlistId: Long, trackId: Long): Int

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun setPosition(playlistId: Long, trackId: Long, position: Int)

    /** Appends [trackId] to the end of the playlist. No-op if it is already there. */
    @Transaction
    suspend fun append(playlistId: Long, trackId: Long): Boolean {
        val pos = maxPosition(playlistId) + 1
        return insertEntry(PlaylistTrack(playlistId, trackId, pos)) != -1L
    }

    /** Rewrites positions so the playlist matches [orderedTrackIds]. */
    @Transaction
    suspend fun reorder(playlistId: Long, orderedTrackIds: List<Long>) {
        orderedTrackIds.forEachIndexed { index, trackId -> setPosition(playlistId, trackId, index) }
    }
}

@Dao
interface StatsDao {
    @Insert suspend fun insertListen(event: ListenEvent): Long

    @Query("SELECT * FROM listen_events WHERE startedAt >= :from ORDER BY startedAt")
    suspend fun listensSince(from: Long): List<ListenEvent>

    @Query("SELECT COUNT(*) FROM listen_events")
    fun observeListenCount(): Flow<Int>

    @Insert suspend fun insertScore(score: GameScore): Long

    @Query("SELECT * FROM game_scores WHERE playedAt >= :from ORDER BY playedAt")
    suspend fun scoresSince(from: Long): List<GameScore>

    @Query("SELECT game, NULL AS trackId, MAX(score) AS score FROM game_scores GROUP BY game")
    fun observeBestPerGame(): Flow<List<BestScore>>

    @Query("SELECT MAX(score) FROM game_scores WHERE game = :game AND trackId = :trackId")
    suspend fun bestFor(game: String, trackId: Long): Int?

    @Query("SELECT MAX(score) FROM game_scores WHERE game = :game")
    suspend fun bestFor(game: String): Int?

    @Query("DELETE FROM listen_events") suspend fun clearListens()

    @Query("DELETE FROM game_scores") suspend fun clearScores()
}
