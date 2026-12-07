package app.tokkie.ytdlp

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.core.content.getSystemService
import app.tokkie.data.Prefs
import app.tokkie.data.YtDlpChannel
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class YtDlpState(
    val ready: Boolean = false,
    val initError: String? = null,
    val version: String? = null,
    val updating: Boolean = false,
    val lastCheck: Long = 0L,
    val lastResult: String? = null,
)

/**
 * Owns the bundled yt-dlp (from youtubedl-android, as in Seal) and keeps it up to date:
 * - on first launch and on any launch more than [LAUNCH_INTERVAL_MS] after the last check
 * - every 24 h on Wi-Fi via [YtDlpUpdateWorker]
 * - on demand from Settings
 * - once, automatically, when a download fails with an extractor error
 */
class YtDlpManager(
    private val context: Context,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) {
    private val ready = CompletableDeferred<Boolean>()

    /** Held while yt-dlp runs or is replaced, so an update never swaps the binary mid-download. */
    val lock = Mutex()

    private val _state =
        MutableStateFlow(YtDlpState(version = prefs.ytDlpVersion, lastCheck = prefs.ytDlpLastCheck))
    val state: StateFlow<YtDlpState> = _state.asStateFlow()

    fun initialize() {
        scope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.init(context)
                FFmpeg.init(context)
                val version = YoutubeDL.version(context) ?: prefs.ytDlpVersion ?: queryVersion()
                prefs.ytDlpVersion = version
                _state.update { it.copy(ready = true, version = version) }
                ready.complete(true)
            } catch (t: Throwable) {
                Log.e(TAG, "yt-dlp init failed", t)
                _state.update { it.copy(initError = t.message ?: t.javaClass.simpleName) }
                ready.complete(false)
            }
        }
    }

    suspend fun awaitReady(): Boolean = ready.await()

    /** Called on every app start. */
    fun autoUpdateOnLaunchIfDue(now: Long = System.currentTimeMillis()) {
        if (!isLaunchUpdateDue(prefs.ytDlpLastCheck, now)) return
        scope.launch {
            if (isOnline()) update(reason = "launch")
        }
    }

    /**
     * Runs one update. Returns true if a newer yt-dlp was installed. Never throws; failures are
     * reported through [state].
     */
    suspend fun update(reason: String): Boolean {
        if (!awaitReady()) return false
        _state.update { it.copy(updating = true, lastResult = null) }
        return withContext(Dispatchers.IO) {
            try {
                lock.withLock {
                    val channel =
                        when (prefs.ytDlpChannel.value) {
                            YtDlpChannel.STABLE -> YoutubeDL.UpdateChannel.STABLE
                            YtDlpChannel.NIGHTLY -> YoutubeDL.UpdateChannel.NIGHTLY
                        }
                    val status = YoutubeDL.updateYoutubeDL(context, channel)
                    val now = System.currentTimeMillis()
                    prefs.ytDlpLastCheck = now
                    val version = YoutubeDL.version(context) ?: prefs.ytDlpVersion
                    prefs.ytDlpVersion = version
                    val installed = status == YoutubeDL.UpdateStatus.DONE
                    Log.i(TAG, "update ($reason): $status -> $version")
                    _state.update {
                        it.copy(
                            updating = false,
                            version = version,
                            lastCheck = now,
                            lastResult = if (installed) "Updated to $version" else "Already up to date",
                        )
                    }
                    installed
                }
            } catch (t: Throwable) {
                Log.w(TAG, "update ($reason) failed", t)
                _state.update {
                    it.copy(updating = false, lastResult = "Update failed: ${ExtractorErrors.shortMessage(t.message)}")
                }
                false
            }
        }
    }

    private fun queryVersion(): String? =
        runCatching {
                YoutubeDL.execute(YoutubeDLRequest(emptyList()).addOption("--version")).out.trim()
            }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }

    fun isOnline(): Boolean {
        val cm = context.getSystemService<ConnectivityManager>() ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val TAG = "YtDlpManager"
        const val LAUNCH_INTERVAL_MS = 12L * 60 * 60 * 1000

        /** True on first launch (never checked) or when the last check is older than 12 h. */
        fun isLaunchUpdateDue(lastCheck: Long, now: Long): Boolean =
            lastCheck <= 0L || now - lastCheck > LAUNCH_INTERVAL_MS || now < lastCheck
    }
}
