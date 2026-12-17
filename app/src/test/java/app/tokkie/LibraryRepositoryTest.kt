package app.tokkie

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tokkie.data.CoverStore
import app.tokkie.data.LibraryRepository
import app.tokkie.data.Prefs
import app.tokkie.data.db.Playlist
import app.tokkie.data.db.TokkieDatabase
import app.tokkie.data.db.Track
import app.tokkie.playback.QueueStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
// A plain Application: TokkieApp's startup (yt-dlp, WorkManager, update check) isn't needed here
// and WorkManager has no initializer under Robolectric.
@Config(sdk = [35], application = Application::class)
class LibraryRepositoryTest {
    private lateinit var context: Context
    private lateinit var db: TokkieDatabase
    private lateinit var repo: LibraryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db =
            Room.inMemoryDatabaseBuilder(context, TokkieDatabase::class.java)
                .addCallback(TokkieDatabase.seedCallback)
                .allowMainThreadQueries()
                .build()
        repo = LibraryRepository(db, CoverStore(context))
    }

    @After fun tearDown() = db.close()

    private suspend fun addTrack(title: String, file: File? = null): Long =
        repo.addTrack(
            Track(
                title = title,
                artist = "artist",
                uploader = "uploader",
                sourceUrl = "https://www.tiktok.com/@a/video/$title",
                videoId = title,
                durationMs = 1000,
                filePath = (file ?: File(context.filesDir, "$title.m4a")).absolutePath,
            )
        )

    @Test
    fun `favourites playlist exists, is first and cannot be deleted or renamed`() = runTest {
        repo.ensureFavourites()
        val p = repo.createPlaylist("Gym")
        val lists = repo.playlistSummaries.first()
        assertEquals(Playlist.FAVOURITES_ID, lists.first().playlist.id)
        assertTrue(lists.first().playlist.isBuiltIn)
        assertEquals(listOf("Favourites", "Gym"), lists.map { it.playlist.name })
        assertFalse(repo.deletePlaylist(Playlist.FAVOURITES_ID))
        repo.renamePlaylist(Playlist.FAVOURITES_ID, "Nope")
        assertEquals("Favourites", repo.getPlaylists().first().name)
        assertTrue(repo.deletePlaylist(p))
    }

    @Test
    fun `heart puts a track in Favourites and back out`() = runTest {
        val id = addTrack("one")
        repo.toggleFavorite(id)
        assertTrue(repo.getTrack(id)!!.isFavorite)
        assertEquals(listOf(id), repo.getPlaylistTracks(Playlist.FAVOURITES_ID).map { it.id })
        repo.toggleFavorite(id)
        assertFalse(repo.getTrack(id)!!.isFavorite)
        assertTrue(repo.getPlaylistTracks(Playlist.FAVOURITES_ID).isEmpty())
    }

    @Test
    fun `one track in several playlists, reorder, remove`() = runTest {
        val a = addTrack("a")
        val b = addTrack("b")
        val c = addTrack("c")
        val chill = repo.createPlaylist("Chill")
        val party = repo.createPlaylist("Party")
        repo.setMemberships(a, setOf(chill, party, Playlist.FAVOURITES_ID))
        repo.addToPlaylist(chill, b)
        repo.addToPlaylist(chill, c)
        assertEquals(setOf(chill, party, Playlist.FAVOURITES_ID), repo.playlistIdsFor(a))
        assertTrue(repo.getTrack(a)!!.isFavorite)
        assertEquals(listOf(a, b, c), repo.getPlaylistTracks(chill).map { it.id })

        repo.reorderPlaylist(chill, listOf(c, a, b))
        assertEquals(listOf(c, a, b), repo.getPlaylistTracks(chill).map { it.id })

        repo.removeFromPlaylist(chill, a)
        assertEquals(listOf(c, b), repo.getPlaylistTracks(chill).map { it.id })
        // Adding again appends at the end and never duplicates.
        repo.addToPlaylist(chill, c)
        repo.addToPlaylist(chill, a)
        assertEquals(listOf(c, b, a), repo.getPlaylistTracks(chill).map { it.id })
    }

    @Test
    fun `auto cover uses the first four tracks in playlist order`() = runTest {
        val ids = (1..5).map { addTrack("t$it") }
        ids.forEachIndexed { i, id ->
            repo.updateTrack(repo.getTrack(id)!!.copy(thumbnailPath = "/covers/$i.jpg"))
        }
        val p = repo.createPlaylist("Five")
        ids.reversed().forEach { repo.addToPlaylist(p, it) }
        val summary = repo.playlistSummaries.first().first { it.playlist.id == p }
        assertEquals(5, summary.trackCount)
        assertEquals(listOf("/covers/4.jpg", "/covers/3.jpg", "/covers/2.jpg", "/covers/1.jpg"), summary.autoCovers)
        // A custom cover overrides the track's TikTok thumbnail.
        repo.updateTrack(repo.getTrack(ids[4])!!.copy(customCoverPath = "/covers/mine.jpg"))
        assertEquals("/covers/mine.jpg", repo.playlistSummaries.first().first { it.playlist.id == p }.autoCovers.first())
    }

    @Test
    fun `deleting a track removes its file and every playlist entry`() = runTest {
        val file = File(context.filesDir, "gone.m4a").apply { writeText("audio") }
        val id = addTrack("gone", file)
        val p = repo.createPlaylist("P")
        repo.addToPlaylist(p, id)
        repo.setFavorite(id, true)
        repo.deleteTrack(id)
        assertNull(repo.getTrack(id))
        assertFalse(file.exists())
        assertTrue(repo.getPlaylistTracks(p).isEmpty())
        assertTrue(repo.getPlaylistTracks(Playlist.FAVOURITES_ID).isEmpty())
    }

    @Test
    fun `saved queue resumes at the same track and position, skipping deleted tracks`() = runTest {
        val a = addTrack("qa")
        val b = addTrack("qb")
        val c = addTrack("qc")
        val prefs = Prefs(context)
        prefs.savedQueue = listOf(a, b, c)
        prefs.savedQueueIndex = 2
        prefs.savedPositionMs = 42_000
        repo.deleteTrack(b)
        val saved = QueueStore(prefs, repo).load()!!
        assertEquals(listOf(a, c), saved.tracks.map { it.id })
        assertEquals(1, saved.index)
        assertEquals(42_000, saved.positionMs)
    }

    @Test
    fun addManyToPlaylistSkipsDuplicatesAndKeepsOrder() = runTest {
        val a = addTrack("a")
        val b = addTrack("b")
        val c = addTrack("c")
        val p = repo.createPlaylist("Mix")
        repo.addToPlaylist(p, b)
        assertEquals(2, repo.addManyToPlaylist(p, listOf(a, b, c, a)))
        assertEquals(listOf(b, a, c), repo.getPlaylistTracks(p).map { it.id })
        // Favourites: adding hearts the tracks.
        assertEquals(2, repo.addManyToPlaylist(Playlist.FAVOURITES_ID, listOf(a, c)))
        assertTrue(repo.getTrack(a)!!.isFavorite)
        assertEquals(0, repo.addManyToPlaylist(Playlist.FAVOURITES_ID, listOf(a)))
    }
}
