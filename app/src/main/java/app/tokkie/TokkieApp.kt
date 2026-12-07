package app.tokkie

import android.app.Application
import app.tokkie.download.DownloadService
import app.tokkie.ytdlp.YtDlpUpdateWorker
import kotlinx.coroutines.launch

class TokkieApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val container = AppContainer.get(this)
        container.scope.launch { container.library.ensureFavourites() }
        DownloadService.createChannel(this)

        // yt-dlp: unpack, then update on first launch / when the last check is >12 h old,
        // plus a 24 h Wi-Fi job.
        container.ytDlp.initialize()
        container.ytDlp.autoUpdateOnLaunchIfDue()
        YtDlpUpdateWorker.schedule(this)

        // Tokkie itself: a GitHub Releases check at most once a day (can be turned off).
        container.appUpdater.onAppStart()
    }
}
