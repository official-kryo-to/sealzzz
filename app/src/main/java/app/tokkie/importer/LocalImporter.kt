package app.tokkie.importer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import app.tokkie.data.CoverStore
import app.tokkie.data.LibraryRepository
import app.tokkie.data.db.Track
import app.tokkie.download.MediaTitles
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Progress of the current (or last) import from the phone's storage. */
data class ImportState(
    val running: Boolean = false,
    val label: String = "",
    val total: Int = 0,
    val processed: Int = 0,
    val added: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val playlistName: String? = null,
) {
    val finished get() = !running && total > 0
}

/**
 * Imports audio files the user picks (a few files, or a whole folder) into Tokkie's library. Files
 * are copied into app storage, like downloads, so they keep playing even if the originals move,
 * and title/artist/cover come from the file's own tags.
 */
class LocalImporter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val library: LibraryRepository,
    private val covers: CoverStore,
) {
    private val _state = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = _state.asStateFlow()
    private val lock = Mutex()

    private val musicDir: File
        get() = File(context.filesDir, "music").apply { mkdirs() }

    private data class Source(val uri: Uri, val name: String, val size: Long)

    fun importFiles(uris: List<Uri>, playlistId: Long?) {
        if (uris.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                _state.value = ImportState(running = true, label = "Reading files…")
                val sources = uris.mapNotNull { describe(it) }.filter { isAudio(it.name, mime(it.uri)) }
                run(sources, playlistId, playlistName = null, label = if (sources.size == 1) sources[0].name else "${sources.size} files")
            }
        }
    }

    /** Imports every audio file in the tree (subfolders included); saved as a playlist named after the folder when [playlistId] is null. */
    fun importFolder(tree: Uri, playlistId: Long?) {
        scope.launch(Dispatchers.IO) {
            lock.withLock {
                _state.value = ImportState(running = true, label = "Scanning folder…")
                val rootId = DocumentsContract.getTreeDocumentId(tree)
                val folderName = displayName(DocumentsContract.buildDocumentUriUsingTree(tree, rootId)) ?: "Imported"
                val sources = ArrayList<Source>()
                walk(tree, rootId, sources, depth = 0)
                sources.sortBy { it.name.lowercase() }
                val target = playlistId ?: if (sources.isNotEmpty()) library.createPlaylist(folderName) else null
                run(sources, target, playlistName = if (playlistId == null && sources.isNotEmpty()) folderName else null, label = folderName)
            }
        }
    }

    fun dismiss() {
        if (!_state.value.running) _state.value = ImportState()
    }

    private suspend fun run(sources: List<Source>, playlistId: Long?, playlistName: String?, label: String) {
        _state.value = ImportState(running = true, label = label, total = sources.size, playlistName = playlistName)
        for (s in sources) {
            val outcome = runCatching { importOne(s, playlistId) }.onFailure { Log.w(TAG, "import failed: ${s.name}", it) }.getOrNull()
            _state.update {
                it.copy(
                    processed = it.processed + 1,
                    added = it.added + if (outcome == true) 1 else 0,
                    skipped = it.skipped + if (outcome == false) 1 else 0,
                    failed = it.failed + if (outcome == null) 1 else 0,
                )
            }
        }
        _state.update { it.copy(running = false) }
    }

    /** True when added, false when it was already in the library. */
    private suspend fun importOne(s: Source, playlistId: Long?): Boolean {
        val key = sourceKey(s.name, s.size)
        library.findExisting(null, key)?.let { existing ->
            playlistId?.let { runCatching { library.addToPlaylist(it, existing.id) } }
            return false
        }
        val stem = "l" + System.currentTimeMillis().toString(36) + (0..999).random()
        val ext = s.name.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 } ?: "m4a"
        val target = File(musicDir, "$stem.$ext")
        context.contentResolver.openInputStream(s.uri).use { input ->
            requireNotNull(input) { "Can't open ${s.name}" }
            target.outputStream().use { input.copyTo(it, 256 * 1024) }
        }
        val tags = readTags(target, stem)
        if (tags.durationMs <= 0) {
            target.delete()
            error("${s.name} isn't playable audio")
        }
        val (title, artist) = titleAndArtist(tags.title, tags.artist, s.name)
        val track =
            Track(
                title = title,
                artist = artist,
                uploader = tags.album ?: "On this phone",
                sourceUrl = key,
                durationMs = tags.durationMs,
                filePath = target.absolutePath,
                fileSize = target.length(),
                thumbnailPath = tags.cover,
            )
        val id = library.addTrack(track)
        playlistId?.let { runCatching { library.addToPlaylist(it, id) } }
        return true
    }

    private class Tags(val title: String?, val artist: String?, val album: String?, val durationMs: Long, val cover: String?)

    private fun readTags(file: File, stem: String): Tags {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            fun get(key: Int) = r.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            val picture = r.embeddedPicture
            val cover =
                picture?.let { bytes ->
                    val tmp = File(context.cacheDir, "$stem-art.jpg")
                    tmp.writeBytes(bytes)
                    covers.importThumbnail(tmp, stem).also { tmp.delete() }
                }
            return Tags(
                title = get(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = get(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: get(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                album = get(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                durationMs = get(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
                cover = cover,
            )
        } catch (e: Exception) {
            return Tags(null, null, null, 0L, null)
        } finally {
            r.release()
        }
    }

    private fun walk(tree: Uri, docId: String, out: MutableList<Source>, depth: Int) {
        if (depth > 8 || out.size >= MAX_FILES) return
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
            )
        val dirs = ArrayList<String>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val mime = c.getString(2).orEmpty()
                val size = if (c.isNull(3)) -1L else c.getLong(3)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) dirs += id
                else if (isAudio(name, mime) && out.size < MAX_FILES) out += Source(DocumentsContract.buildDocumentUriUsingTree(tree, id), name, size)
            }
        }
        for (d in dirs) walk(tree, d, out, depth + 1)
    }

    private fun describe(uri: Uri): Source? =
        runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (!c.moveToFirst()) return@use null
                    val name = c.getString(0) ?: uri.lastPathSegment ?: "audio"
                    val size = if (c.isNull(1)) -1L else c.getLong(1)
                    Source(uri, name, size)
                }
            }
            .getOrNull()

    private fun displayName(uri: Uri): String? =
        runCatching {
                context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }
            .getOrNull()

    private fun mime(uri: Uri): String = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()

    companion object {
        private const val TAG = "LocalImporter"
        const val MAX_FILES = 2000
        private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "oga", "opus", "wav", "wave", "amr", "3gp", "mka", "weba", "webm", "mp4a")

        fun isAudio(name: String, mime: String?): Boolean =
            mime.orEmpty().startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS

        /** Same file picked twice (even through another app) is recognised by its name and size. */
        fun sourceKey(name: String, size: Long) = "local:$name:$size"

        /** Tags first; untagged files use their name ("Artist - Song.mp3"). */
        fun titleAndArtist(tagTitle: String?, tagArtist: String?, fileName: String): Pair<String, String> {
            val base = fileName.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { fileName }
            return when {
                tagTitle != null -> tagTitle to (tagArtist ?: "Unknown artist")
                else -> MediaTitles.split(base, tagArtist ?: "Unknown artist")
            }
        }
    }
}
