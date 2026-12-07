package app.tokkie.download

import android.content.Context
import android.media.MediaMetadataRetriever
import app.tokkie.data.AudioFormat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import org.json.JSONObject

/** What yt-dlp reported for a finished download. */
data class DownloadedAudio(
    val videoId: String?,
    val title: String,
    val artist: String,
    val uploader: String,
    val sourceUrl: String,
    val durationMs: Long,
    val file: File,
    val thumbnail: File?,
)

/**
 * Builds and runs the yt-dlp command. The option set follows Seal's audio download path
 * (extract audio, embed metadata and a square-cropped thumbnail) and was verified against desktop
 * yt-dlp. Files go to the app's private storage so playback works offline.
 */
class AudioDownloader(private val context: Context) {
    val musicDir: File
        get() = File(context.filesDir, "music").apply { mkdirs() }

    private val thumbsDir: File
        get() = File(context.cacheDir, "thumbs").apply { mkdirs() }

    private val tempDir: File
        get() = File(context.cacheDir, "ytdlp-tmp").apply { mkdirs() }

    fun buildRequest(url: String, format: AudioFormat, fileStem: String): YoutubeDLRequest =
        YoutubeDLRequest(url).addCommands(buildArgs(format, fileStem, musicDir, thumbsDir, tempDir))

    /**
     * Runs one download. [onProgress] gets 0..100 (or -1 while post-processing) plus the ETA in
     * seconds. Throws [YoutubeDLException] with yt-dlp's stderr on failure.
     */
    fun download(
        url: String,
        format: AudioFormat,
        processId: String,
        onProgress: (Float, Long) -> Unit,
    ): DownloadedAudio {
        val stem = "t" + System.currentTimeMillis().toString(36)
        val request = buildRequest(url, format, stem)
        val response =
            YoutubeDL.execute(request, processId) { progress, eta, _ -> onProgress(progress, eta) }
        val json =
            response.out.lineSequence().lastOrNull { it.startsWith(RESULT_MARKER) }?.removePrefix(RESULT_MARKER)?.trim()
                ?: throw YoutubeDLException(
                    if ("does not pass filter" in response.out + response.err) "Live streams can't be saved; try again once it has ended"
                    else "yt-dlp finished without reporting a file.\n${response.err}"
                )
        return parseResult(json, url, thumbsDir, stem)
    }

    /** The entries of a playlist or album page, without downloading anything. */
    fun list(url: String, processId: String): Listing {
        val request =
            YoutubeDLRequest(url).addCommands(listOf("--flat-playlist", "-J", "--playlist-end", MAX_ENTRIES.toString(), "--socket-timeout", "20"))
        val response = YoutubeDL.execute(request, processId, null)
        return parseListing(response.out)
    }

    data class Listing(val title: String?, val urls: List<String>)

    companion object {
        const val RESULT_MARKER = "TOKKIE_RESULT "
        const val MAX_ENTRIES = 300

        /** Parses `yt-dlp --flat-playlist -J`: the list's title and each entry's link. */
        fun parseListing(json: String): Listing {
            val o = JSONObject(json.trim().ifEmpty { "{}" })
            val entries = o.optJSONArray("entries")
            val urls =
                (0 until (entries?.length() ?: 0)).mapNotNull { i ->
                    val e = entries!!.optJSONObject(i) ?: return@mapNotNull null
                    val url = e.optString("url").takeIf { it.isNotBlank() && it != "null" } ?: e.optString("webpage_url")
                    when {
                        url.startsWith("http") -> url
                        url.isNotBlank() && e.optString("ie_key") == "Youtube" -> "https://www.youtube.com/watch?v=$url"
                        else -> null
                    }
                }
                    .distinct()
                    .take(MAX_ENTRIES)
            val title = o.optString("title").takeIf { it.isNotBlank() && it != "null" }?.take(80)
            return Listing(title, urls)
        }

        /** TikTok's placeholder names for sounds without a real title, in common languages. */
        private const val ORIGINAL_SOUND_RAW =
            "(?i)^(original sound|son original|sonido original|som original|suono originale|" +
                "originalton|originele sound|dźwięk oryginalny|orijinal ses|оригинальный звук|" +
                "оригінальний звук|الصوت الأصلي|オリジナル楽曲|原声|原聲|오리지널 사운드).*$"

        /**
         * Non-ASCII characters are sent as \uXXXX escapes (understood by both Python's and Java's
         * regex engines) so the pattern survives any process-argument encoding.
         */
        val ORIGINAL_SOUND_PATTERN: String =
            buildString {
                for (ch in ORIGINAL_SOUND_RAW) {
                    if (ch.code < 128) append(ch) else append("\\u%04x".format(ch.code))
                }
            }

        private const val SQUARE_CROP = "crop='if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'"

        /** The full yt-dlp argument list (without the URL). Pure, so it is unit tested. */
        fun buildArgs(
            format: AudioFormat,
            fileStem: String,
            musicDir: File,
            thumbsDir: File,
            tempDir: File,
        ): List<String> =
            listOf(
                "--no-playlist",
                "-f", "ba/b",
                "-x",
                "--audio-format", format.ext,
                "--audio-quality", "0",
                "--embed-metadata",
                "--embed-thumbnail",
                "--write-thumbnail",
                "--convert-thumbnails", "jpg",
                "--ppa", "EmbedThumbnail+ffmpeg_o:-c:v mjpeg -vf \"$SQUARE_CROP\"",
                // Prefer real track metadata (a TikTok sound's name, YouTube Music, SoundCloud…);
                // TikTok's "original sound - xyz" is treated as none.
                "--replace-in-metadata", "track", ORIGINAL_SOUND_PATTERN, "",
                "--parse-metadata", "%(track|)s:(?P<meta_title>.+)",
                "--parse-metadata", "%(artist|)s:(?P<meta_artist>.+)",
                "-P", musicDir.absolutePath,
                "-P", "temp:${tempDir.absolutePath}",
                "-P", "thumbnail:${thumbsDir.absolutePath}",
                "-o", "$fileStem.%(ext)s",
                "-o", "thumbnail:$fileStem.%(ext)s",
                "--match-filter", "!is_live",
                "--no-mtime",
                "--socket-timeout", "20",
                "-R", "3",
                "--progress",
                "--newline",
                "--print",
                "after_move:$RESULT_MARKER%(.{id,extractor_key,title,track,artist,uploader,channel,duration,filepath,webpage_url,meta_title,meta_artist})j",
            )

        fun parseResult(json: String, requestedUrl: String, thumbsDir: File, stem: String): DownloadedAudio {
            val o = JSONObject(json)
            fun str(key: String): String? = o.optString(key, "").takeIf { it.isNotBlank() && it != "null" }

            val file = File(str("filepath") ?: throw YoutubeDLException("yt-dlp did not report a file path"))
            if (!file.exists()) throw YoutubeDLException("Downloaded file is missing: ${file.name}")
            val uploader = str("uploader") ?: str("channel") ?: "Unknown"
            val pageUrl = str("webpage_url") ?: requestedUrl
            val extractor = str("extractor_key")
            val tiktok = extractor?.startsWith("TikTok", ignoreCase = true) ?: Links.isTikTok(pageUrl)
            val rawTitle = str("title")
            val (title, artist) =
                when {
                    str("meta_title") != null -> str("meta_title")!! to (str("meta_artist") ?: MediaTitles.cleanUploader(uploader))
                    tiktok -> (rawTitle?.let(::cleanCaption) ?: file.nameWithoutExtension) to (str("meta_artist") ?: uploader)
                    rawTitle != null -> MediaTitles.split(rawTitle, uploader).let { (t, a) -> t to (str("meta_artist") ?: a) }
                    else -> file.nameWithoutExtension to (str("meta_artist") ?: MediaTitles.cleanUploader(uploader))
                }
            // Ids are only unique per site: TikTok's stay bare (as in earlier versions), others get the site prefixed.
            val id = str("id")?.let { if (tiktok || extractor == null) it else "$extractor:$it" }
            val durationSec = o.optDouble("duration", 0.0).takeIf { !it.isNaN() } ?: 0.0
            val thumb =
                thumbsDir.listFiles()?.filter { it.name.startsWith(stem) }?.maxByOrNull { it.lastModified() }
            return DownloadedAudio(
                videoId = id,
                title = title,
                artist = artist,
                uploader = uploader,
                sourceUrl = pageUrl,
                durationMs = (durationSec * 1000).toLong(),
                file = file,
                thumbnail = thumb,
            )
        }

        /** Captions are often a wall of hashtags; keep the words around them. */
        fun cleanCaption(caption: String): String {
            val withoutTags = caption.replace(Regex("""(^|\s)#\S+"""), " ").replace(Regex("\\s+"), " ").trim()
            return withoutTags.ifEmpty { caption.trim() }.take(120)
        }

        fun probeDurationMs(file: File): Long =
            runCatching {
                    MediaMetadataRetriever().run {
                        try {
                            setDataSource(file.absolutePath)
                            extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        } finally {
                            release()
                        }
                    }
                }
                .getOrDefault(0L)
    }
}
