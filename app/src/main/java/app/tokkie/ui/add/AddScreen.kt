package app.tokkie.ui.add

import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.foundation.border
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.ClipboardManager
import app.tokkie.ui.theme.tokkieTopBarColors
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedCard
import app.tokkie.ui.theme.MonoMedium
import app.tokkie.ui.theme.MonoSmall
import app.tokkie.ui.theme.hairline
import app.tokkie.ui.theme.tokkieCardColors
import app.tokkie.ui.theme.tokkieFieldColors
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tokkie.AppContainer
import app.tokkie.data.AudioFormat
import app.tokkie.download.DownloadJob
import app.tokkie.download.JobStatus
import app.tokkie.download.Links

/** Text currently on the clipboard, or null. Reading it is only allowed while we are focused. */
fun readClipboard(context: Context): String? =
    runCatching {
            context.getSystemService<ClipboardManager>()?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString()
        }
        .getOrNull()

/** Shared editable state of the Add screen, hoisted so other tabs can prefill it. */
class AddDraft {
    var text by mutableStateOf("")
    var playlistOverride by mutableStateOf<Long?>(null)
}

@Composable
fun AddScreen(container: AppContainer, draft: AddDraft, contentPadding: PaddingValues, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val jobs by container.downloads.jobs.collectAsStateWithLifecycle()
    val playlists by container.library.playlistSummaries.collectAsStateWithLifecycle(emptyList())
    val target by container.prefs.targetPlaylistId.collectAsStateWithLifecycle()
    val format by container.prefs.audioFormat.collectAsStateWithLifecycle()
    var advanced by rememberSaveable { mutableStateOf(false) }
    var oneOffFormat by rememberSaveable { mutableStateOf<AudioFormat?>(null) }
    var playlistMenu by remember { mutableStateOf(false) }

    val effectiveTarget = draft.playlistOverride ?: target
    val importState by container.importer.state.collectAsStateWithLifecycle()
    val pickFiles =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) container.importer.importFiles(uris, effectiveTarget)
        }
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) container.importer.importFolder(uri, effectiveTarget)
        }
    val urls = remember(draft.text) { Links.extractUrls(draft.text) }

    fun submit() {
        val added = container.downloads.enqueue(urls, effectiveTarget, oneOffFormat ?: format)
        if (added > 0) {
            draft.text = ""
            draft.playlistOverride = null
            focus.clearFocus()
            onMessage(if (added == 1) "Downloading audio…" else "Queued $added links")
        } else {
            onMessage("Those links are already in the queue")
        }
    }

    Scaffold(
        topBar = { LargeTopAppBar(title = { Text("Add music") }, colors = tokkieTopBarColors()) },
        contentWindowInsets = WindowInsets(0),
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "input") {
                OutlinedTextField(
                    value = draft.text,
                    onValueChange = { draft.text = it },
                    placeholder = { Text("Paste links — TikTok, YouTube, SoundCloud, playlists, albums…") },
                    minLines = 3,
                    maxLines = 6,
                    shape = MaterialTheme.shapes.medium,
                    colors = tokkieFieldColors(),
                    textStyle = MonoMedium,
                    trailingIcon = {
                        if (draft.text.isEmpty()) {
                            IconButton(onClick = { readClipboard(context)?.let { draft.text = it } }) {
                                Icon(Icons.Outlined.ContentPaste, "Paste")
                            }
                        } else {
                            IconButton(onClick = { draft.text = "" }) { Icon(Icons.Outlined.Close, "Clear") }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item(key = "target") {
                Box {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable { playlistMenu = true }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Save to", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                playlists.firstOrNull { it.playlist.id == effectiveTarget }?.playlist?.name ?: "Library only",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Icon(Icons.Outlined.ExpandMore, null)
                    }
                    DropdownMenu(expanded = playlistMenu, onDismissRequest = { playlistMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Library only") },
                            onClick = {
                                playlistMenu = false
                                draft.playlistOverride = null
                                container.prefs.setTargetPlaylistId(null)
                            },
                        )
                        playlists.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.playlist.name) },
                                onClick = {
                                    playlistMenu = false
                                    draft.playlistOverride = null
                                    container.prefs.setTargetPlaylistId(p.playlist.id)
                                },
                            )
                        }
                    }
                }
            }
            item(key = "local") {
                Column(Modifier.fillMaxWidth().border(hairline(), MaterialTheme.shapes.medium).padding(16.dp)) {
                    Text("FROM YOUR PHONE", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "MP3, M4A, FLAC, OGG, Opus, WAV… Copied into Tokkie with their tags and cover art. A folder becomes a playlist.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { runCatching { pickFiles.launch(arrayOf("audio/*")) } },
                            enabled = !importState.running,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.AudioFile, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Files")
                        }
                        OutlinedButton(
                            onClick = { runCatching { pickFolder.launch(null) } },
                            enabled = !importState.running,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Folder")
                        }
                    }
                    val st = importState
                    if (st.running || st.finished) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(st.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when {
                                        st.running && st.total == 0 -> "Looking for audio…"
                                        st.running -> "Importing ${st.processed + 1} of ${st.total}…"
                                        st.total == 0 -> "No audio files found"
                                        else ->
                                            buildString {
                                                append("Added ${st.added}")
                                                if (st.skipped > 0) append(" · ${st.skipped} already here")
                                                if (st.failed > 0) append(" · ${st.failed} couldn't be read")
                                                st.playlistName?.let { append(" · playlist “$it”") }
                                            }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!st.running) IconButton(onClick = container.importer::dismiss) { Icon(Icons.Outlined.Close, "Dismiss") }
                        }
                        if (st.running) {
                            Spacer(Modifier.height(8.dp))
                            val fg = MaterialTheme.colorScheme.onSurface
                            val bg = MaterialTheme.colorScheme.outlineVariant
                            val bar = Modifier.fillMaxWidth().height(2.dp)
                            if (st.total > 0) LinearProgressIndicator(progress = { st.processed / st.total.toFloat() }, modifier = bar, color = fg, trackColor = bg, gapSize = 0.dp, drawStopIndicator = {})
                            else LinearProgressIndicator(bar, color = fg, trackColor = bg, gapSize = 0.dp)
                        }
                    }
                }
            }
            item(key = "advanced") {
                Column {
                    TextButton(onClick = { advanced = !advanced }) {
                        Text("Advanced")
                        Icon(if (advanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    }
                    AnimatedVisibility(advanced) {
                        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
                            Text("Audio format", style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(8.dp))
                            val chosen = oneOffFormat ?: format
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                                AudioFormat.entries.forEachIndexed { i, f ->
                                    SegmentedButton(
                                        selected = chosen == f,
                                        onClick = { oneOffFormat = f },
                                        shape = SegmentedButtonDefaults.itemShape(i, AudioFormat.entries.size),
                                    ) {
                                        Text(f.label)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Best available quality. Title, artist and cover are embedded in the file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            item(key = "submit") {
                Button(
                    shape = MaterialTheme.shapes.small,
                    onClick = ::submit,
                    enabled = urls.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when (urls.size) {
                            0 -> "Download audio"
                            1 -> "Download audio"
                            else -> "Download ${urls.size} links"
                        }
                    )
                }
            }
            if (jobs.isNotEmpty()) {
                item(key = "queueHeader") {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("DOWNLOADS", style = MonoSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        if (jobs.any { !it.isActive }) TextButton(onClick = container.downloads::clearFinished) { Text("Clear finished") }
                    }
                }
                items(jobs.reversed(), key = { it.id }) { job ->
                    JobCard(
                        job,
                        onCancel = { container.downloads.cancel(job.id) },
                        onRetry = { container.downloads.retry(job.id) },
                        onDismiss = { container.downloads.dismiss(job.id) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
private fun JobCard(job: DownloadJob, onCancel: () -> Unit, onRetry: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val status = job.status
    OutlinedCard(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = tokkieCardColors(),
        border = hairline(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when (status) {
                    is JobStatus.Done -> Icons.Outlined.CheckCircle
                    is JobStatus.Expanded -> Icons.AutoMirrored.Outlined.PlaylistAdd
                    is JobStatus.Failed -> Icons.Outlined.ErrorOutline
                    JobStatus.UpdatingYtDlp -> Icons.Outlined.Sync
                    JobStatus.Cancelled -> Icons.Outlined.Close
                    else -> Icons.Outlined.HourglassTop
                },
                null,
                tint =
                    when (status) {
                        is JobStatus.Done, is JobStatus.Expanded -> MaterialTheme.colorScheme.onSurface
                        is JobStatus.Failed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).heightIn(min = 40.dp), verticalArrangement = Arrangement.Center) {
                Text(
                    job.title ?: (Links.label(job.url) + " · " + job.url.substringAfter("://").substringAfter('/', "").ifEmpty { job.url }),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle =
                    when (status) {
                        JobStatus.Queued -> "Waiting…"
                        is JobStatus.Running ->
                            if (status.progress <= 0f) (if (job.retried) "Retrying…" else "Starting…")
                            else "${status.progress.toInt()}%" + if (job.retried) " · retry" else ""
                        JobStatus.UpdatingYtDlp -> "Site changed? Updating yt-dlp, then retrying once…"
                        is JobStatus.Done -> if (status.alreadyInLibrary) "Already in your library" else "Added to your library"
                        is JobStatus.Expanded ->
                            "Queued ${status.count} track${if (status.count == 1) "" else "s"}" +
                                (status.playlistName?.let { " · saved as playlist “$it”" } ?: "")
                        is JobStatus.Failed -> status.message
                        JobStatus.Cancelled -> "Cancelled"
                    }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status is JobStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (status is JobStatus.Running || status == JobStatus.UpdatingYtDlp) {
                    Spacer(Modifier.height(8.dp))
                    val p = (status as? JobStatus.Running)?.progress ?: 0f
                    val bar = Modifier.fillMaxWidth().height(2.dp)
                    val fg = MaterialTheme.colorScheme.onSurface
                    val bg = MaterialTheme.colorScheme.outlineVariant
                    if (p > 0f) LinearProgressIndicator(progress = { p / 100f }, modifier = bar, color = fg, trackColor = bg, gapSize = 0.dp, drawStopIndicator = {})
                    else LinearProgressIndicator(bar, color = fg, trackColor = bg, gapSize = 0.dp)
                }
            }
            when {
                job.isActive -> IconButton(onClick = onCancel, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Cancel") }
                status is JobStatus.Failed || status is JobStatus.Cancelled -> {
                    IconButton(onClick = onRetry, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Refresh, "Retry") }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Dismiss") }
                }
                else -> IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) { Icon(Icons.Outlined.Close, "Dismiss") }
            }
        }
    }
}
