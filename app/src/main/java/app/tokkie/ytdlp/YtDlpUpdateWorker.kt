package app.tokkie.ytdlp

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tokkie.AppContainer
import java.util.concurrent.TimeUnit

/** Periodic yt-dlp update: every 24 h, only on an unmetered (Wi-Fi) network. */
class YtDlpUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ytDlp = AppContainer.get(applicationContext).ytDlp
        ytDlp.update(reason = "periodic")
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "ytdlp-periodic-update"

        fun schedule(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<YtDlpUpdateWorker>(24, TimeUnit.HOURS)
                    .setConstraints(
                        Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
                    )
                    .setInitialDelay(1, TimeUnit.HOURS)
                    .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
