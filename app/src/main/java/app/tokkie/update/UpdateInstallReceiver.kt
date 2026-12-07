package app.tokkie.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import app.tokkie.AppContainer

/** Receives PackageInstaller session results for self-updates. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = AppContainer.get(context).appUpdater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // The system's own "Update this app?" confirmation.
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirm) }
                        .onFailure { updater.onInstallResult("Couldn't open the installer: ${it.message}") }
                } else {
                    updater.onInstallResult("The installer didn't respond")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> updater.onInstallResult(null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.onInstallResult("Install cancelled")
            else ->
                updater.onInstallResult(
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { "Install failed: $it" }
                        ?: "Install failed (code $status)"
                )
        }
    }
}
