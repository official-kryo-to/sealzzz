package app.tokkie.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import app.tokkie.BuildConfig
import app.tokkie.data.Prefs
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Self-update from the project's GitHub Releases: checks `releases/latest`, downloads the APK for
 * this device's ABI, verifies it against the release's SHA256SUMS.txt and the installed app's
 * signing certificate, then hands it to PackageInstaller (Android shows its own confirmation).
 */
class AppUpdater(private val context: Context, private val prefs: Prefs, private val scope: CoroutineScope) {

    sealed interface Install {
        data object Idle : Install
        /** [progress] in 0..1, or -1 when the size is unknown. */
        data class Downloading(val progress: Float) : Install
        data object Verifying : Install
        data object WaitingForInstaller : Install
        data class Failed(val message: String) : Install
    }

    data class State(
        val currentVersion: String = BuildConfig.VERSION_NAME,
        val checking: Boolean = false,
        val lastCheck: Long = 0L,
        val latest: ReleaseInfo? = null,
        val updateAvailable: Boolean = false,
        val checkError: String? = null,
        val install: Install = Install.Idle,
    )

    private val _state = MutableStateFlow(State(lastCheck = prefs.appUpdateLastCheck))
    val state: StateFlow<State> = _state.asStateFlow()
    private val lock = Mutex()
    private val updatesDir = File(context.cacheDir, "updates")

    /** Launch hook: drop leftovers from a previous update, then check if a day has passed. */
    fun onAppStart() {
        if (_state.value.install == Install.Idle) updatesDir.deleteRecursively()
        if (!prefs.appUpdateAutoCheck.value) return
        if (!isCheckDue(prefs.appUpdateLastCheck, System.currentTimeMillis()) || !isOnline()) return
        scope.launch { check() }
    }

    /** Asks GitHub for the latest release. Returns it when it is newer than this build. */
    suspend fun check(): ReleaseInfo? =
        lock.withLock {
            _state.update { it.copy(checking = true, checkError = null) }
            val result = runCatching { withContext(Dispatchers.IO) { fetchLatest() } }
            val now = System.currentTimeMillis()
            prefs.appUpdateLastCheck = now
            val release = result.getOrNull()
            val newer = release != null && isNewer(release.version, BuildConfig.VERSION_NAME)
            _state.update {
                it.copy(
                    checking = false,
                    lastCheck = now,
                    latest = release ?: it.latest,
                    updateAvailable = if (result.isSuccess) newer else it.updateAvailable,
                    checkError = result.exceptionOrNull()?.let(::describe),
                )
            }
            result.exceptionOrNull()?.let { Log.w(TAG, "update check failed", it) }
            if (newer) release else null
        }

    /** Whether Android lets Tokkie install packages; if not, send the user to [installPermissionIntent]. */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun installPermissionIntent(): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())

    /** Downloads, verifies and installs the latest release found by [check]. */
    fun downloadAndInstall() {
        val release = _state.value.latest ?: return
        if (_state.value.install is Install.Downloading || _state.value.install == Install.Verifying) return
        scope.launch {
            lock.withLock {
                val failure =
                    runCatching { withContext(Dispatchers.IO) { downloadVerifyInstall(release) } }.exceptionOrNull()
                if (failure != null) {
                    Log.w(TAG, "self-update failed", failure)
                    _state.update { it.copy(install = Install.Failed(describe(failure))) }
                }
            }
        }
    }

    /** Called by [UpdateInstallReceiver]; null means success (the process is replaced right after). */
    fun onInstallResult(error: String?) {
        _state.update { it.copy(install = if (error == null) Install.Idle else Install.Failed(error)) }
    }

    fun dismissInstallError() {
        _state.update { if (it.install is Install.Failed) it.copy(install = Install.Idle) else it }
    }

    private fun fetchLatest(): ReleaseInfo? {
        val token = prefs.githubToken.value
        val conn = open("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest", token)
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> return Releases.parse(conn.inputStream.bufferedReader().use { it.readText() })
                // GitHub answers 404 both when there is no release and when the repository is
                // private and the request has no (or a too-weak) token.
                HttpURLConnection.HTTP_NOT_FOUND ->
                    throw UpdateException(
                        if (token == null) "No published release found. If ${BuildConfig.UPDATE_REPO} is private, add a GitHub token below."
                        else "No published release found (or the token can't read ${BuildConfig.UPDATE_REPO})"
                    )
                HttpURLConnection.HTTP_UNAUTHORIZED -> throw UpdateException("GitHub rejected the token; it may have expired")
                HttpURLConnection.HTTP_FORBIDDEN, 429 -> throw UpdateException("GitHub is rate-limiting update checks; try again later")
                else -> throw UpdateException("GitHub answered HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Opens a release asset. Without a token: its public link. With one: the API link, which
     * redirects to a short-lived signed URL that must be fetched without the token.
     */
    private fun openAsset(asset: ReleaseAsset): HttpURLConnection {
        val token = prefs.githubToken.value
        if (token == null || asset.apiUrl.isBlank()) return open(asset.url)
        val api = open(asset.apiUrl, token)
        api.instanceFollowRedirects = false
        api.setRequestProperty("Accept", "application/octet-stream")
        val code = api.responseCode
        if (code in 300..399) {
            val location = api.getHeaderField("Location")
            api.disconnect()
            if (location.isNullOrBlank()) throw UpdateException("Download failed: no redirect from GitHub")
            return open(location)
        }
        return api
    }

    private suspend fun downloadVerifyInstall(release: ReleaseInfo) {
        val apk =
            Releases.pickApk(release.assets, Build.SUPPORTED_ABIS.toList())
                ?: throw UpdateException("This release has no APK for your device")
        updatesDir.deleteRecursively()
        updatesDir.mkdirs()
        val file = File(updatesDir, apk.name.substringAfterLast('/'))

        _state.update { it.copy(install = Install.Downloading(if (apk.size > 0) 0f else -1f)) }
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = openAsset(apk)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw UpdateException("Download failed: HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: apk.size
            var done = 0L
            var lastReported = 0f
            conn.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            if (p - lastReported >= 0.01f) {
                                lastReported = p
                                _state.update { it.copy(install = Install.Downloading(p)) }
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }

        _state.update { it.copy(install = Install.Verifying) }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        release.assets.firstOrNull { it.name == Releases.SUMS_FILE }?.let { sums ->
            val expected = Releases.parseSums(readText(sums))[apk.name]
                ?: throw UpdateException("${apk.name} is missing from ${Releases.SUMS_FILE}")
            if (!expected.equals(hash, ignoreCase = true)) throw UpdateException("Checksum mismatch; the download was discarded")
        }
        verifyPackage(file)

        _state.update { it.copy(install = Install.WaitingForInstaller) }
        install(file)
    }

    /** Same package, newer version code, same signing certificate as the running app. */
    private fun verifyPackage(file: File) {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else @Suppress("DEPRECATION") PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: throw UpdateException("The download isn't a valid APK")
        if (archive.packageName != context.packageName) {
            throw UpdateException(
                if (context.packageName.endsWith(".debug")) "Debug builds can't update themselves" else "The APK is for a different app"
            )
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(archive) <= PackageInfoCompat.getLongVersionCode(installed)) {
            throw UpdateException("The release isn't newer than the installed app")
        }
        val theirs = signerDigests(archive)
        val ours = signerDigests(installed)
        // Android refuses a mismatched signature anyway; this check just explains it up front.
        if (theirs.isNotEmpty() && ours.isNotEmpty() && theirs != ours) {
            throw UpdateException("The release is signed with a different key than this app")
        }
    }

    private fun signerDigests(info: PackageInfo): Set<String> {
        val sigs =
            if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.let { si ->
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            }
            else @Suppress("DEPRECATION") info.signatures
        val md = MessageDigest.getInstance("SHA-256")
        return sigs.orEmpty().map { s -> md.digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun install(file: File) {
        val installer = context.packageManager.packageInstaller
        val params =
            PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("tokkie.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val callback = Intent(context, UpdateInstallReceiver::class.java).setPackage(context.packageName)
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(context, id, callback, PendingIntent.FLAG_UPDATE_CURRENT or mutable)
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    private fun readText(asset: ReleaseAsset): String {
        val conn = openAsset(asset)
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw UpdateException("Couldn't fetch checksums: HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun open(url: String, token: String? = null): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Tokkie/${BuildConfig.VERSION_NAME}")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun describe(t: Throwable): String =
        when (t) {
            is UpdateException -> t.message.orEmpty()
            is java.net.UnknownHostException -> "No connection"
            is java.net.SocketTimeoutException -> "The connection timed out"
            is IOException -> "Network error: ${t.message}"
            else -> t.message ?: t.javaClass.simpleName
        }

    class UpdateException(message: String) : IOException(message)

    companion object {
        private const val TAG = "AppUpdater"
        const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L

        fun isCheckDue(lastCheck: Long, now: Long): Boolean =
            lastCheck <= 0 || now - lastCheck >= CHECK_INTERVAL_MS || now < lastCheck

        fun isNewer(candidate: AppVersion, current: String): Boolean {
            val installed = AppVersion.parse(current) ?: return false
            return candidate > installed
        }
    }
}
