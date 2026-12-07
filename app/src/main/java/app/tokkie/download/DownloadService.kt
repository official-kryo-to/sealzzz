package app.tokkie.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.tokkie.AppContainer
import app.tokkie.MainActivity
import app.tokkie.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Keeps downloads alive while the app is in the background and shows their progress. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observer: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel(this)
        val queue = AppContainer.get(this).downloads
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(queue.jobs.value),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (observer == null) {
            observer =
                queue.jobs
                    .debounce(300)
                    .onEach { jobs ->
                        if (jobs.none { it.isActive }) {
                            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                            postSummary(jobs)
                            stopSelf()
                        } else {
                            notifyIfAllowed(NOTIFICATION_ID, buildNotification(jobs))
                        }
                    }
                    .launchIn(scope)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ caps dataSync services; stop cleanly instead of crashing.
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun contentIntent(): PendingIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_ADD),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun buildNotification(jobs: List<DownloadJob>): Notification {
        val active = jobs.filter { it.isActive }
        val running = active.firstOrNull { it.status !is JobStatus.Queued }
        val total = jobs.count { it.isActive || it.status is JobStatus.Done }
        val done = jobs.count { it.status is JobStatus.Done }
        val builder =
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tokkie)
                .setContentTitle(
                    if (total > 1) "Downloading ${(done + 1).coerceAtMost(total)} of $total" else "Downloading audio"
                )
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(contentIntent())
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        when (val s = running?.status) {
            is JobStatus.Running ->
                builder.setProgress(100, s.progress.toInt(), s.progress <= 0f).setContentText(running.url)
            JobStatus.UpdatingYtDlp ->
                builder.setProgress(0, 0, true).setContentText("Updating yt-dlp and retrying…")
            else -> builder.setProgress(0, 0, true).setContentText("Starting…")
        }
        return builder.build()
    }

    private fun postSummary(jobs: List<DownloadJob>) {
        val done = jobs.count { it.status is JobStatus.Done }
        val failed = jobs.count { it.status is JobStatus.Failed }
        if (done + failed == 0) return
        val text =
            buildList {
                    if (done > 0) add("$done added to your library")
                    if (failed > 0) add("$failed failed")
                }
                .joinToString(" · ")
        val n =
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_tokkie)
                .setContentTitle("Downloads finished")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(contentIntent())
                .build()
        notifyIfAllowed(SUMMARY_ID, n)
    }

    /** Android 13+ lets the user deny notifications; downloads keep working either way. */
    private fun notifyIfAllowed(id: Int, notification: Notification) {
        val granted =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
        if (granted) NotificationManagerCompat.from(this).notify(id, notification)
    }

    companion object {
        private const val CHANNEL_ID = "downloads"
        private const val NOTIFICATION_ID = 41
        private const val SUMMARY_ID = 42

        fun intent(context: Context) = Intent(context, DownloadService::class.java)

        fun createChannel(context: Context) {
            val nm = context.getSystemService<NotificationManager>() ?: return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progress of audio downloads"
                }
            )
        }
    }
}
