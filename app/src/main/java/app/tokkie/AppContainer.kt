package app.tokkie

import app.tokkie.importer.LocalImporter
import android.content.Context
import app.tokkie.data.CoverStore
import app.tokkie.data.LibraryRepository
import app.tokkie.data.Prefs
import app.tokkie.data.db.TokkieDatabase
import app.tokkie.download.AudioDownloader
import app.tokkie.download.DownloadQueue
import app.tokkie.playback.PlayerConnection
import app.tokkie.playback.QueueStore
import app.tokkie.playback.SleepTimer
import app.tokkie.update.AppUpdater
import app.tokkie.games.BeatMaps
import app.tokkie.stats.StatsRepository
import app.tokkie.ytdlp.YtDlpManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-rolled dependency container; one per process. */
class AppContainer(context: Context) {
    private val app = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val prefs = Prefs(app)
    val database = TokkieDatabase.create(app)
    val covers = CoverStore(app)
    val library = LibraryRepository(database, covers)
    val ytDlp = YtDlpManager(app, prefs, scope)
    val downloader = AudioDownloader(app)
    val downloads = DownloadQueue(app, scope, prefs, ytDlp, library, covers, downloader)
    val queueStore = QueueStore(prefs, library)
    val sleepTimer = SleepTimer(scope)
    val player = PlayerConnection(app, scope, queueStore)
    val appUpdater = AppUpdater(app, prefs, scope)
    val stats = StatsRepository(database.statsDao(), database.trackDao())
    val beatMaps = BeatMaps(app)
    val importer = LocalImporter(app, scope, library, covers)

    companion object {
        @Volatile private var instance: AppContainer? = null

        fun get(context: Context): AppContainer =
            instance ?: synchronized(this) { instance ?: AppContainer(context).also { instance = it } }
    }
}
