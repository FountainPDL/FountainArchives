package com.fountainpdl.archives.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fountainpdl.archives.app.AppController
import com.fountainpdl.archives.app.AppUiState
import com.fountainpdl.archives.core.archive.ArchiveFormat
import com.fountainpdl.archives.core.archive.CompressionLevel
import com.fountainpdl.archives.core.model.formatByteSize
import com.fountainpdl.archives.core.operations.ConflictChoice
import com.fountainpdl.archives.core.operations.ConflictDecision
import com.fountainpdl.archives.core.operations.JobStatus
import com.fountainpdl.archives.core.operations.OperationJob
import com.fountainpdl.archives.core.operations.OperationKind
import com.fountainpdl.archives.core.storage.FileItem
import kotlinx.coroutines.delay

@Composable
internal fun EditDialogs(state: AppUiState, host: ItemHost) {
    val controller = host.controller
    val close = { host.dialog = null }
    when (val dialog = host.dialog) {
        null -> Unit
        is EditDialog.Rename -> NameDialog(
            title = "Rename",
            confirm = "Rename",
            initial = dialog.item.name,
            isFolder = dialog.item.isDirectory,
            controller = controller,
            except = dialog.item,
            onDismiss = close,
        ) { name ->
            controller.rename(dialog.item, name)
            close()
        }
        EditDialog.NewFolder -> NameDialog("New folder", "Create", "", true, controller, null, close) { name ->
            controller.createFolder(name)
            close()
        }
        EditDialog.NewFile -> NameDialog("New file", "Create", "", false, controller, null, close) { name ->
            controller.createFile(name)
            close()
        }
        is EditDialog.Compress -> CompressDialog(dialog.items, controller, close)
        is EditDialog.ConfirmDelete -> DeleteDialog(dialog.items, controller, close)
        is EditDialog.Results -> state.jobs.firstOrNull { it.id == dialog.jobId }?.let { job ->
            ResultsDialog(job, host, controller, close)
        }
    }
    state.jobs.firstOrNull { it.conflict != null }?.let { ConflictDialog(it, host) }
    state.notice?.let { message ->
        AlertDialog(
            onDismissRequest = controller::dismissNotice,
            title = { Text("Could not finish") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = controller::dismissNotice) { Text("Close") } },
        )
    }
}

@Composable
private fun NameDialog(
    title: String,
    confirm: String,
    initial: String,
    isFolder: Boolean,
    controller: AppController,
    except: FileItem?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val stemEnd = initial.lastIndexOf('.').takeIf { !isFolder && it > 0 } ?: initial.length
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, stemEnd))) }
    val problem = if (value.text.isEmpty() || value.text.trim() == except?.name) null
    else controller.nameProblem(value.text, except)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val ready = value.text.isNotBlank() && problem == null && value.text.trim() != except?.name

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                isError = problem != null,
                supportingText = problem?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("name-field"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value.text.trim()) }, enabled = ready) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DeleteDialog(items: List<FileItem>, controller: AppController, onDismiss: () -> Unit) {
    val folders = items.count { it.isDirectory }
    val what = if (items.size == 1) "\"${items.first().name}\"" else "${items.size} items"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $what?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This deletes permanently. There is no trash yet, so it cannot be undone.")
                if (folders > 0) Text("Folders are deleted with everything inside them.")
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    controller.deleteSelection()
                    onDismiss()
                },
                modifier = Modifier.testTag("confirm-delete"),
            ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ConflictDialog(job: OperationJob, host: ItemHost) {
    val conflict = job.conflict ?: return
    var all by remember(job.id, conflict.source.ref) { mutableStateOf(false) }
    fun answer(choice: ConflictChoice) = host.controller.resolveConflict(job.id, ConflictDecision(choice, all))
    fun describe(item: FileItem) = listOfNotNull(
        if (item.isDirectory) "Folder" else item.sizeBytes?.let(::formatByteSize),
        item.modifiedMillis?.let(host.actions::formatDateTime)?.takeIf { it.isNotEmpty() },
    ).joinToString("  ·  ").ifEmpty { "No details" }

    AlertDialog(
        onDismissRequest = {}, // a choice is required
        title = { Text("\"${conflict.existing.name}\" already exists") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SupportingText("Already there")
                Text(describe(conflict.existing))
                SupportingText("Coming in")
                Text(describe(conflict.source))
                if (!conflict.canReplace) SupportingText("A file and a folder cannot replace each other.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = all, onCheckedChange = { all = it })
                    Text("Do this for all conflicts")
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (conflict.canReplace) {
                    TextButton(onClick = { answer(ConflictChoice.REPLACE) }) { Text("Replace") }
                }
                TextButton(onClick = { answer(ConflictChoice.KEEP_BOTH) }) { Text("Keep both") }
                TextButton(onClick = { answer(ConflictChoice.SKIP) }) { Text("Skip") }
                TextButton(onClick = { answer(ConflictChoice.CANCEL) }) { Text("Cancel the whole operation") }
            }
        },
    )
}

@Composable
private fun ResultsDialog(job: OperationJob, host: ItemHost, controller: AppController, onDismiss: () -> Unit) {
    val outcome = job.outcome
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(job.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (outcome != null) {
                    Text("Done: ${outcome.completed}, skipped: ${outcome.skipped}, problems: ${outcome.problems.size}")
                    outcome.problems.forEach { problem ->
                        Column {
                            Text(problem.name, style = MaterialTheme.typography.titleSmall)
                            SupportingText(problem.message)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                controller.dismissJob(job.id)
                onDismiss()
            }) { Text("Close") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep") } },
    )
}

/** Progress of the running operation, shown above the navigation bar. */
@Composable
internal fun OperationsBar(state: AppUiState, host: ItemHost) {
    val job = state.jobs.firstOrNull { it.active } ?: state.jobs.lastOrNull() ?: return
    val controller = host.controller
    LaunchedEffect(job.id, job.status) {
        if (job.status == JobStatus.DONE) {
            delay(4_000)
            controller.dismissJob(job.id)
        }
    }
    val waiting = state.jobs.count { it.active } - if (job.active) 1 else 0
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().testTag("operations-bar")) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(job.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    SupportingText(statusLine(job) + if (waiting > 0) "  ·  $waiting more waiting" else "")
                }
                when {
                    job.active -> TextButton(onClick = { controller.cancelJob(job.id) }) { Text("Cancel") }
                    job.status == JobStatus.DONE_WITH_PROBLEMS ->
                        TextButton(onClick = { host.dialog = EditDialog.Results(job.id) }) { Text("Details") }
                }
                if (!job.active) TextButton(onClick = { controller.dismissJob(job.id) }) { Text("Close") }
            }
            if (job.active) {
                val fraction = job.progress.fraction
                if (fraction == null || job.status != JobStatus.RUNNING) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(end = 8.dp))
                } else {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                }
            }
        }
    }
}

private fun statusLine(job: OperationJob): String {
    val progress = job.progress
    val outcome = job.outcome
    return when (job.status) {
        JobStatus.QUEUED -> "Waiting to start"
        JobStatus.WAITING_FOR_CHOICE -> "Waiting for your choice"
        JobStatus.RUNNING ->
            if (progress.scanning) "Preparing…"
            else "${progress.filesDone} of ${progress.filesTotal}" + (progress.current?.let { "  ·  $it" } ?: "")
        JobStatus.DONE -> "Finished: ${outcome?.completed ?: 0} done"
        JobStatus.DONE_WITH_PROBLEMS -> "Finished with ${outcome?.problems?.size ?: 0} problems"
        JobStatus.CANCELLED -> "Stopped. ${outcome?.completed ?: 0} were already done"
    }
}

/** Shown under a folder while items are waiting to be pasted. */
@Composable
internal fun PasteBar(state: AppUiState, host: ItemHost) {
    val clipboard = state.clipboard ?: return
    val verb = if (clipboard.kind == OperationKind.MOVE) "move" else "copy"
    val count = if (clipboard.items.size == 1) clipboard.items.first().name else "${clipboard.items.size} items"
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Ready to $verb $count",
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = host.controller::clearClipboard) { Text("Clear") }
            TextButton(onClick = host.controller::paste, modifier = Modifier.testTag("paste-here")) { Text("Paste here") }
        }
    }
}


@Composable
private fun CompressDialog(items: List<FileItem>, controller: AppController, onDismiss: () -> Unit) {
    val formats = controller.creatableFormats
    val single = items.singleOrNull()
    val baseName = single?.name?.let { if (single.isDirectory) it else it.substringBeforeLast('.', it) } ?: "Archive"
    var format by remember { mutableStateOf(formats.firstOrNull() ?: ArchiveFormat.ZIP) }
    var stem by remember { mutableStateOf(baseName) }
    var level by remember { mutableStateOf(CompressionLevel.NORMAL) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var formatMenu by remember { mutableStateOf(false) }
    var levelMenu by remember { mutableStateOf(false) }
    val singleOnly = format == ArchiveFormat.GZIP || format == ArchiveFormat.BZIP2 || format == ArchiveFormat.XZ
    val name = "$stem.${format.extensions.first()}"
    val problem = com.fountainpdl.archives.core.operations.NameRules.problem(name)
        ?: if (singleOnly && (items.size != 1 || items.first().isDirectory)) "${format.label} holds one file. Pick ZIP, 7z or TAR for folders or several items." else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compress ${if (items.size == 1) items.first().name else "${items.size} items"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = stem,
                    onValueChange = { stem = it },
                    label = { Text("Archive name") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = { Text(problem ?: "Will be created as $name") },
                    modifier = Modifier.fillMaxWidth().testTag("compress-name"),
                )
                Box {
                    TextButton(onClick = { formatMenu = true }, modifier = Modifier.testTag("compress-format")) { Text("Format: ${format.label}") }
                    DropdownMenu(expanded = formatMenu, onDismissRequest = { formatMenu = false }) {
                        formats.forEach { f ->
                            DropdownMenuItem(text = { Text(f.label) }, onClick = {
                                format = f
                                formatMenu = false
                            })
                        }
                    }
                }
                Box {
                    TextButton(onClick = { levelMenu = true }) { Text("Compression: ${level.label}") }
                    DropdownMenu(expanded = levelMenu, onDismissRequest = { levelMenu = false }) {
                        CompressionLevel.entries.forEach { l ->
                            DropdownMenuItem(text = { Text(l.label) }, onClick = {
                                level = l
                                levelMenu = false
                            })
                        }
                    }
                }
                if (controller.supportsPassword(format)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password (optional)") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth().testTag("compress-password"),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = showPassword, onCheckedChange = { showPassword = it })
                        Text("Show password")
                    }
                    Text(
                        if (format == ArchiveFormat.ZIP) "Encrypted with AES-256. The password is not saved anywhere; if you forget it the files cannot be recovered."
                        else "Encrypted with AES-256. The password is not saved; if you forget it the files cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = problem == null,
                modifier = Modifier.testTag("compress-confirm"),
                onClick = {
                    controller.compress(items, format, name, level, password)
                    onDismiss()
                },
            ) { Text("Compress") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
