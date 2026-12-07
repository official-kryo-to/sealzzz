package app.tokkie.download

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import app.tokkie.data.AudioFormat
import app.tokkie.data.CoverStore
import app.tokkie.data.LibraryRepository
import app.tokkie.data.Prefs
import app.tokkie.data.db.Track
import app.tokkie.ytdlp.ExtractorErrors
import app.tokkie.ytdlp.YtDlpManager
import app.tokkie.ytdlp.withExtractorRetry
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock

sealed interface JobStatus {
    data object Queued : JobStatus

    data class Running(val progress: Float, val etaSeconds: Long) : JobStatus

    /** First attempt hit an extractor error; yt-dlp is updating before the single retry. */
    data object UpdatingYtDlp : JobStatus

    data class Done(val trackId: Long, val alreadyInLibrary: Boolean) : JobStatus

    data class Failed(val message: String) : JobStatus

    /** A playlist or album link, split into [count] queued downloads (saved to [playlistName], if any). */
    data class Expanded(val count: Int, val playlistName: String?) : JobStatus

    data object Cancelled : JobStatus
}

data class DownloadJob(
    val id: Long,
    val url: String,
    val playlistId: Long?,
    val format: AudioFormat,
    val status: JobStatus = JobStatus.Queued,
    val title: String? = null,
    val retried: Boolean = false,
) {
    val isActive: Boolean
        get() = status is JobStatus.Queued || status is JobStatus.Running || status is JobStatus.UpdatingYtDlp
}

/**
 * Sequential download queue. Several links can be queued at once; they run one at a time (gentle
 * on sites' rate limits) while [DownloadService] keeps the process in the foreground.
 */
class DownloadQueue(
    private val context: Context,
    private val scope: CoroutineScope,
    private val prefs: Prefs,
    private val ytDlp: YtDlpManager,
    private val library: LibraryRepository,
    private val covers: CoverStore,
    private val downloader: AudioDownloader,
) {
    private val ids = AtomicLong(1)
    private val _jobs = MutableStateFlow<List<DownloadJob>>(emptyList())
    val jobs: StateFlow<List<DownloadJob>> = _jobs.asStateFlow()

    private val wakeUp = Channel<Unit>(Channel.CONFLATED)
    private var current: Pair<Long, Job>? = null

    init {
        scope.launch(Dispatchers.IO) {
            for (signal in wakeUp) {
                while (true) {
                    val next = _jobs.value.firstOrNull { it.status == JobStatus.Queued } ?: break
                    val job = launch { run(next) }
                    current = next.id to job
                    job.join()
                    current = null
                }
            }
        }
    }

    /** Queues every link in [urls]. Returns how many were added. */
    fun enqueue(urls: List<String>, playlistId: Long?, format: AudioFormat = prefs.audioFormat.value): Int {
        val active = _jobs.value.filter { it.isActive }.map { it.url }.toSet()
        val fresh = urls.map { it.trim() }.filter { it.isNotEmpty() && it !in active }.distinct()
        if (fresh.isEmpty()) return 0
        _jobs.update { list ->
            list + fresh.map { DownloadJob(id = ids.getAndIncrement(), url = it, playlistId = playlistId, format = format) }
        }
        ContextCompat.startForegroundService(context, DownloadService.intent(context))
        wakeUp.trySend(Unit)
        return fresh.size
    }

    fun cancel(jobId: Long) {
        val running = current
        if (running != null && running.first == jobId) {
            YoutubeDL.destroyProcessById(processId(jobId))
            running.second.cancel()
        }
        setStatus(jobId, JobStatus.Cancelled)
    }

    fun retry(jobId: Long) {
        _jobs.update { list -> list.map { if (it.id == jobId) it.copy(status = JobStatus.Queued, retried = false) else it } }
        ContextCompat.startForegroundService(context, DownloadService.intent(context))
        wakeUp.trySend(Unit)
    }

    fun dismiss(jobId: Long) = _jobs.update { list -> list.filterNot { it.id == jobId && !it.isActive } }

    fun clearFinished() = _jobs.update { list -> list.filter { it.isActive } }

    private suspend fun run(job: DownloadJob) {
        try {
            if (!ytDlp.awaitReady()) {
                setStatus(job.id, JobStatus.Failed("yt-dlp could not start: ${ytDlp.state.value.initError}"))
                return
            }
            library.findExisting(null, job.url)?.let { existing ->
                finish(job, existing, alreadyInLibrary = true)
                return
            }
            if (!ytDlp.isOnline()) {
                setStatus(job.id, JobStatus.Failed("You're offline. Connect to the internet and retry."))
                return
            }
            setStatus(job.id, JobStatus.Running(0f, -1))
            if (Links.isCollection(job.url)) {
                expand(job)
                return
            }

            val result =
                withExtractorRetry(
                    attempt = { attemptNo -> attempt(job, attemptNo) },
                    update = { ytDlp.update(reason = "extractor error") },
                    onRetry = { e ->
                        Log.w(TAG, "extractor error, updating yt-dlp and retrying once: ${e.message}")
                        _jobs.update { list ->
                            list.map { if (it.id == job.id) it.copy(status = JobStatus.UpdatingYtDlp, retried = true) else it }
                        }
                    },
                )
            store(job, result)
        } catch (e: CancellationException) {
            setStatus(job.id, JobStatus.Cancelled)
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            setStatus(job.id, JobStatus.Cancelled)
        } catch (e: Throwable) {
            Log.e(TAG, "download failed: ${job.url}", e)
            if (statusOf(job.id) != JobStatus.Cancelled) {
                setStatus(job.id, JobStatus.Failed(ExtractorErrors.shortMessage(e.message ?: e.toString())))
            }
        }
    }

    /** Lists a playlist/album and queues each entry; with no target playlist, makes one named after it. */
    private suspend fun expand(job: DownloadJob) {
        val listing =
            withExtractorRetry(
                attempt = { attemptNo ->
                    if (attemptNo > 1) setStatus(job.id, JobStatus.Running(0f, -1))
                    ytDlp.lock.withLock { runInterruptible(Dispatchers.IO) { downloader.list(job.url, processId(job.id)) } }
                },
                update = { ytDlp.update(reason = "extractor error") },
                onRetry = { setStatus(job.id, JobStatus.UpdatingYtDlp) },
            )
        if (listing.urls.isEmpty()) {
            setStatus(job.id, JobStatus.Failed("Nothing to download: the list is empty or private"))
            return
        }
        var target = job.playlistId
        var targetName: String? = null
        if (target == null && listing.title != null) {
            target = library.createPlaylist(listing.title)
            targetName = listing.title
        }
        enqueue(listing.urls, target, job.format)
        _jobs.update { list ->
            list.map { if (it.id == job.id) it.copy(status = JobStatus.Expanded(listing.urls.size, targetName), title = listing.title) else it }
        }
    }

    private suspend fun attempt(job: DownloadJob, attemptNo: Int): DownloadedAudio {
        if (attemptNo == 1 && prefs.simulateExtractorFailure.value) {
            // One-shot test hook (Settings > Troubleshooting) for the update-and-retry path.
            prefs.setSimulateExtractorFailure(false)
            throw YoutubeDLException("ERROR: [generic] simulated: Unable to extract webpage video data")
        }
        if (attemptNo > 1) setStatus(job.id, JobStatus.Running(0f, -1))
        return ytDlp.lock.withLock {
            runInterruptible(Dispatchers.IO) {
                downloader.download(job.url, job.format, processId(job.id)) { progress, eta ->
                    setStatus(job.id, JobStatus.Running(progress.coerceIn(0f, 100f), eta))
                }
            }
        }
    }

    private suspend fun store(job: DownloadJob, audio: DownloadedAudio) {
        val existing = library.findExisting(audio.videoId, audio.sourceUrl)
        if (existing != null) {
            // Same video downloaded before (e.g. via a different short link): keep the original.
            audio.file.delete()
            audio.thumbnail?.delete()
            finish(job, existing, alreadyInLibrary = true)
            return
        }
        val cover = audio.thumbnail?.let { covers.importThumbnail(it, audio.file.nameWithoutExtension) }
        audio.thumbnail?.delete()
        val duration = audio.durationMs.takeIf { it > 0 } ?: AudioDownloader.probeDurationMs(audio.file)
        val track =
            Track(
                title = audio.title,
                artist = audio.artist,
                uploader = audio.uploader,
                sourceUrl = audio.sourceUrl,
                videoId = audio.videoId,
                durationMs = duration,
                filePath = audio.file.absolutePath,
                fileSize = audio.file.length(),
                thumbnailPath = cover,
            )
        val id = library.addTrack(track)
        finish(job, track.copy(id = id), alreadyInLibrary = false)
    }

    private suspend fun finish(job: DownloadJob, track: Track, alreadyInLibrary: Boolean) {
        job.playlistId?.let { runCatching { library.addToPlaylist(it, track.id) } }
        _jobs.update { list ->
            list.map {
                if (it.id == job.id) it.copy(status = JobStatus.Done(track.id, alreadyInLibrary), title = track.title) else it
            }
        }
    }

    private fun statusOf(jobId: Long): JobStatus? = _jobs.value.firstOrNull { it.id == jobId }?.status

    private fun setStatus(jobId: Long, status: JobStatus) =
        _jobs.update { list -> list.map { if (it.id == jobId) it.copy(status = status) else it } }

    private fun processId(jobId: Long) = "tokkie-$jobId"

    private companion object {
        const val TAG = "DownloadQueue"
    }
}
