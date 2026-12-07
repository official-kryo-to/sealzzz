package app.tokkie

import app.tokkie.data.LibrarySort
import app.tokkie.data.db.Track
import app.tokkie.ui.components.autoGridTiles
import app.tokkie.ui.components.formatDuration
import app.tokkie.ui.library.filterAndSort
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryLogicTest {
    private fun t(id: Long, title: String, artist: String, added: Long) =
        Track(id = id, title = title, artist = artist, uploader = artist, sourceUrl = "u$id", filePath = "f$id", addedAt = added)

    private val tracks = listOf(t(1, "banana", "Zed", 10), t(2, "Apple", "amy", 30), t(3, "cherry", "Amy", 20))

    @Test
    fun sorting() {
        assertEquals(listOf(2L, 3L, 1L), filterAndSort(tracks, "", LibrarySort.RECENT).map { it.id })
        assertEquals(listOf(2L, 1L, 3L), filterAndSort(tracks, "", LibrarySort.TITLE).map { it.id })
        assertEquals(listOf(2L, 3L, 1L), filterAndSort(tracks, "", LibrarySort.ARTIST).map { it.id })
    }

    @Test
    fun search() {
        assertEquals(listOf(2L, 3L), filterAndSort(tracks, "AMY", LibrarySort.TITLE).map { it.id })
        assertEquals(listOf(3L), filterAndSort(tracks, " cher ", LibrarySort.TITLE).map { it.id })
    }

    @Test
    fun `auto cover is a 2x2 grid of the first four, cycling when short`() {
        assertEquals(listOf("a", "b", "c", "d"), autoGridTiles(listOf("a", "b", "c", "d")))
        assertEquals(listOf("a", "b", "a", "b"), autoGridTiles(listOf("a", "b")))
        assertEquals(listOf("a", "b", "c", "a"), autoGridTiles(listOf("a", "b", "c")))
    }

    @Test
    fun durations() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("1:05", formatDuration(65_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
    }
}
