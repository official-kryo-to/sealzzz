package app.tokkie.ui.settings

import android.os.Build
import androidx.compose.material3.OutlinedButton
import app.tokkie.ui.theme.tokkieTopBarColors
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import app.tokkie.ui.theme.MonoMedium
import app.tokkie.ui.theme.MonoSmall
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.tokkie.ui.components.ConfirmDialog
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.AudioFormat
import app.tokkie.data.ThemeMode
import app.tokkie.data.YtDlpChannel
import app.tokkie.ui.components.formatSize
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(container: AppContainer, contentPadding: PaddingValues, onBack: () -> Unit, onOpenAbout: () -> Unit) {
    val prefs = container.prefs
    val yt by container.ytDlp.state.collectAsStateWithLifecycle()
    val channel by prefs.ytDlpChannel.collectAsStateWithLifecycle()
    val format by prefs.audioFormat.collectAsStateWithLifecycle()
    val theme by prefs.themeMode.collectAsStateWithLifecycle()
    val dynamic by prefs.dynamicColor.collectAsStateWithLifecycle()
    val simulate by prefs.simulateExtractorFailure.collectAsStateWithLifecycle()
    val size by container.library.totalSize.collectAsStateWithLifecycle(0L)
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                colors = tokkieTopBarColors(),
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
        ) {
            item { Section("App updates", first = true) }
            item { AppUpdateSection(container) }

            item { Section("Playback") }
            item { PlaybackSettings(prefs) }

            item { Section("yt-dlp") }
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text("Version", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        when {
                            yt.initError != null -> "Failed to start: ${yt.initError}"
                            yt.version != null -> yt.version!!
                            else -> "Starting…"
                        },
                        style = MonoMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (yt.lastCheck > 0) "Last checked " + DateUtils.getRelativeTimeSpanString(yt.lastCheck).toString().lowercase()
                        else "Not checked yet",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    yt.lastResult?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Spacer(Modifier.size(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            shape = MaterialTheme.shapes.small,
                            onClick = { scope.launch { container.ytDlp.update(reason = "manual") } },
                            enabled = !yt.updating && yt.ready,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            if (yt.updating) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Updating…")
                            } else {
                                Text("Update now")
                            }
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text("Update channel", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.size(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        YtDlpChannel.entries.forEachIndexed { i, c ->
                            SegmentedButton(
                                selected = c == channel,
                                onClick = { prefs.setYtDlpChannel(c) },
                                shape = SegmentedButtonDefaults.itemShape(i, YtDlpChannel.entries.size),
                            ) {
                                Text(c.label)
                            }
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Tokkie updates yt-dlp on first launch, on app start when the last check is over 12 hours old, " +
                            "and every 24 hours on Wi-Fi. Nightly gets site fixes sooner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Section("Downloads") }
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text("Default audio format", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.size(8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        AudioFormat.entries.forEachIndexed { i, f ->
                            SegmentedButton(
                                selected = f == format,
                                onClick = { prefs.setAudioFormat(f) },
                                shape = SegmentedButtonDefaults.itemShape(i, AudioFormat.entries.size),
                            ) {
                                Text(f.label)
                            }
                        }
                    }
                    Spacer(Modifier.size(6.dp))
                    Text(
                        "Music is kept in Tokkie's private storage (${formatSize(size)}) and plays offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Section("Appearance") }
            ThemeMode.entries.forEach { mode ->
                item {
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = theme == mode, role = Role.RadioButton) { prefs.setThemeMode(mode) }
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = theme == mode, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            when (mode) {
                                ThemeMode.SYSTEM -> "Follow system"
                                ThemeMode.LIGHT -> "Light"
                                ThemeMode.DARK -> "Dark"
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= 31) {
                item {
                    SwitchRow("Dynamic color", "Use colors from your wallpaper", dynamic, prefs::setDynamicColor)
                }
            }

            item { Section("Wrapped & Arcade") }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable { confirmClear = true }.heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Clear listening history", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Wrapped is built from plays recorded on this phone only. This resets it and all game scores.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item { Section("Troubleshooting") }
            item {
                SwitchRow(
                    "Simulate an extractor failure",
                    "The next download fails once with a fake extractor error, so you can watch Tokkie update yt-dlp and retry.",
                    simulate,
                    prefs::setSimulateExtractorFailure,
                )
            }

            item { Section("About") }
            item {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onOpenAbout).heightIn(min = 64.dp).padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        Text("About Tokkie", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Version, license and credits (based on Seal)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            title = "Clear listening history?",
            message = "Your Wrapped stats and all Arcade scores will be deleted. Your music stays.",
            confirmLabel = "Clear",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                scope.launch { container.stats.clearAll() }
            },
        )
    }
}

@Composable
private fun Section(title: String, first: Boolean = false) {
    Column(Modifier.padding(top = if (first) 8.dp else 20.dp)) {
        if (!first) HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            title.uppercase(),
            style = MonoSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp),
        )
    }
}

@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.heightIn(min = 64.dp).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
