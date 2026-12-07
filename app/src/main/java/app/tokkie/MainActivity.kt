package app.tokkie

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tokkie.download.Links
import app.tokkie.ui.TokkieRoot
import app.tokkie.ui.theme.TokkieTheme

/** Single activity. Also the target of the share sheet (ACTION_SEND text/plain) from any app. */
class MainActivity : ComponentActivity() {
    private val container by lazy { AppContainer.get(this) }

    /** One-shot navigation request coming from an intent (share, notification tap). */
    private var launchRequest by mutableStateOf<LaunchRequest?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        container.player.connect()
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            TokkieTheme(container.prefs) {
                TokkieRoot(
                    container = container,
                    launchRequest = launchRequest,
                    onLaunchRequestHandled = { launchRequest = null },
                )
            }
        }
        maybeAskNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        container.player.connect()
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val text =
                    listOfNotNull(
                            intent.getStringExtra(Intent.EXTRA_TEXT),
                            intent.getStringExtra(Intent.EXTRA_SUBJECT),
                        )
                        .joinToString(" ")
                enqueueShared(text)
            }
            Intent.ACTION_VIEW -> enqueueShared(intent.dataString)
            ACTION_OPEN_PLAYER -> launchRequest = LaunchRequest.OpenPlayer
            ACTION_OPEN_ADD -> launchRequest = LaunchRequest.OpenAdd
        }
    }

    private fun enqueueShared(text: String?) {
        val urls = Links.extractUrls(text)
        if (urls.isEmpty()) {
            Toast.makeText(this, "No link found in what was shared", Toast.LENGTH_SHORT).show()
            return
        }
        val added = container.downloads.enqueue(urls, container.prefs.targetPlaylistId.value)
        Toast.makeText(
                this,
                if (added > 0) "Downloading audio…" else "Already in the queue",
                Toast.LENGTH_SHORT,
            )
            .show()
        launchRequest = LaunchRequest.OpenAdd
    }

    private fun maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !container.prefs.askedNotificationPermission) {
            container.prefs.askedNotificationPermission = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "app.tokkie.OPEN_PLAYER"
        const val ACTION_OPEN_ADD = "app.tokkie.OPEN_ADD"
    }
}

sealed interface LaunchRequest {
    data object OpenPlayer : LaunchRequest

    data object OpenAdd : LaunchRequest
}
