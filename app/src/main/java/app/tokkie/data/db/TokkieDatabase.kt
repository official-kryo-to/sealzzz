package app.tokkie.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Track::class, Playlist::class, PlaylistTrack::class, ListenEvent::class, GameScore::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class TokkieDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun statsDao(): StatsDao

    companion object {
        /** Seeds the built-in Favourites playlist with a fixed id. */
        val seedCallback =
            object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "INSERT OR IGNORE INTO playlists (id, name, customCoverPath, isBuiltIn, createdAt) " +
                            "VALUES (${Playlist.FAVOURITES_ID}, '${Playlist.FAVOURITES_NAME}', NULL, 1, 0)"
                    )
                }
            }

        fun create(context: Context): TokkieDatabase =
            Room.databaseBuilder(context, TokkieDatabase::class.java, "tokkie.db")
                .addCallback(seedCallback)
                .build()
    }
}
