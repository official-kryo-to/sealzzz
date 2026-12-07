package app.tokkie.ui.settings

import android.content.ActivityNotFoundException
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.tokkie.BuildConfig
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.update.AppUpdater
import app.tokkie.ui.theme.MonoMedium
import app.tokkie.ui.theme.MonoSmall
import kotlinx.coroutines.launch

/** Settings block for updating Tokkie itself from GitHub Releases. */
@Composable
fun AppUpdateSection(container: AppContainer) {
    val updater = container.appUpdater
    val state by updater.state.collectAsStateWithLifecycle()
    val auto by container.prefs.appUpdateAutoCheck.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showNotes by rememberSaveable { mutableStateOf(false) }
    val latest = state.latest
    val install = state.install
    val busy = install is AppUpdater.Install.Downloading || install == AppUpdater.Install.Verifying

    fun startInstall() {
        if (!updater.canInstall()) {
            Toast.makeText(context, "Allow Tokkie to install updates, then tap Install again", Toast.LENGTH_LONG).show()
            try {
                context.startActivity(updater.installPermissionIntent())
            } catch (_: ActivityNotFoundException) {
            }
            return
        }
        updater.downloadAndInstall()
    }

    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tokkie", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("v${state.currentVersion}", style = MonoMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(2.dp))
        val status =
            when {
                state.checking -> "Checking for updates…"
                state.updateAvailable && latest != null -> "Version ${latest.version} is available"
                state.checkError != null -> state.checkError!!
                state.lastCheck > 0 ->
                    "Up to date · checked " + DateUtils.getRelativeTimeSpanString(state.lastCheck).toString().lowercase()
                else -> "Not checked yet"
            }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color =
                when {
                    state.updateAvailable -> MaterialTheme.colorScheme.tertiary
                    state.checkError != null -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
        )

        when (install) {
            is AppUpdater.Install.Downloading -> {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Downloading", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    if (install.progress >= 0) Text("${(install.progress * 100).toInt()}%", style = MonoSmall)
                }
                Spacer(Modifier.height(6.dp))
                val bar = Modifier.fillMaxWidth().height(2.dp)
                val fg = MaterialTheme.colorScheme.onSurface
                val bg = MaterialTheme.colorScheme.outlineVariant
                if (install.progress >= 0) {
                    LinearProgressIndicator(
                        progress = { install.progress },
                        modifier = bar,
                        color = fg,
                        trackColor = bg,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                    )
                } else {
                    LinearProgressIndicator(bar, color = fg, trackColor = bg, gapSize = 0.dp)
                }
            }
            AppUpdater.Install.Verifying -> Note("Verifying checksum and signature…")
            AppUpdater.Install.WaitingForInstaller -> Note("Confirm the update in Android's installer.")
            is AppUpdater.Install.Failed -> Note(install.message, error = true)
            AppUpdater.Install.Idle -> Unit
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.updateAvailable && latest != null) {
                Button(
                    onClick = ::startInstall,
                    enabled = !busy,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(if (install is AppUpdater.Install.Failed) "Try again" else "Download & install")
                }
            }
            OutlinedButton(
                onClick = {
                    updater.dismissInstallError()
                    scope.launch { updater.check() }
                },
                enabled = !state.checking && !busy,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                if (state.checking) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Check for updates")
            }
        }

        if (state.updateAvailable && latest != null && latest.notes.isNotBlank()) {
            TextButton(onClick = { showNotes = !showNotes }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(if (showNotes) "Hide release notes" else "What's new in ${latest.version}")
            }
            AnimatedVisibility(showNotes) {
                Text(
                    latest.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 24,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    SwitchRow(
        "Check automatically",
        "Once a day when you open Tokkie. Updates are only installed when you tap Install.",
        auto,
        container.prefs::setAppUpdateAutoCheck,
    )
    GithubTokenRow(container)
}

/** For a private update repository: a read-only token so the update check can see its releases. */
@Composable
private fun GithubTokenRow(container: AppContainer) {
    val token by container.prefs.githubToken.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().clickable { editing = true }.heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Text("GitHub token", style = MaterialTheme.typography.bodyLarge)
        Text(
            if (token != null) "Set (…${token!!.takeLast(4)}). Used only to read ${BuildConfig.UPDATE_REPO} releases."
            else "Only needed if ${BuildConfig.UPDATE_REPO} is private.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (editing) {
        var value by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("GitHub token") },
            text = {
                Column {
                    Text(
                        "On github.com: Settings → Developer settings → Fine-grained tokens → Generate. " +
                            "Repository access: only ${BuildConfig.UPDATE_REPO}. Permissions: Contents → Read-only. " +
                            "It's stored on this phone only.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it.trim() },
                        placeholder = { Text("github_pat_…") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = value.isNotBlank(),
                    onClick = {
                        container.prefs.setGithubToken(value)
                        editing = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (token != null) {
                        TextButton(onClick = {
                            container.prefs.setGithubToken(null)
                            editing = false
                        }) { Text("Remove") }
                    }
                    TextButton(onClick = { editing = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun Note(text: String, error: Boolean = false) {
    Spacer(Modifier.height(10.dp))
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
