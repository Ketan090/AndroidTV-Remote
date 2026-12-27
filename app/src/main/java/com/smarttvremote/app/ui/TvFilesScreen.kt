package com.smarttvremote.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smarttvremote.app.connection.ConnectionState
import com.smarttvremote.app.connection.MessageTone
import com.smarttvremote.app.connection.TvFileOpState
import com.smarttvremote.app.connection.TvFilesState
import com.smarttvremote.app.data.TvFileEntry
import com.smarttvremote.app.data.TvFiles
import com.smarttvremote.app.data.TvTextFileState
import com.smarttvremote.app.ui.components.FeatureUnavailableCard
import com.smarttvremote.app.ui.components.GlassCard
import com.smarttvremote.app.ui.components.RemoteBackground
import com.smarttvremote.app.ui.components.ScreenTopBar
import com.smarttvremote.app.ui.components.SpacerHeight
import com.smarttvremote.app.ui.icons.Lucide

/**
 * File manager for the TV's shared storage (`/sdcard`), driven over the ADB
 * debugging bridge. Browse folders, preview/edit UTF-8 text files, upload from
 * the phone, download/share files to the phone, rename and delete. Every action
 * talks to the real TV filesystem and reports the TV's own result.
 */
@Composable
fun TvFilesScreen(viewModel: AppViewModel) {
    val device by viewModel.activeDevice.collectAsStateWithLifecycle()
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val files by viewModel.tvFiles.collectAsStateWithLifecycle()
    val op by viewModel.tvFileOp.collectAsStateWithLifecycle()
    val text by viewModel.tvTextFile.collectAsStateWithLifecycle()
    val connected = connection as? ConnectionState.Connected

    val currentPath = when (val state = files) {
        is TvFilesState.Loaded -> state.path
        is TvFilesState.Loading -> state.path
        is TvFilesState.Error -> state.path
        TvFilesState.Idle -> TvFiles.ROOT
    }

    var newFolderDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<TvFileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<TvFileEntry?>(null) }
    var moreTarget by remember { mutableStateOf<TvFileEntry?>(null) }

    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.uploadFileToTv(currentPath, uri)
    }

    DisposableEffect(device?.id) {
        if (device != null) viewModel.openTvFolder(null)
        onDispose { viewModel.stopTvFiles() }
    }

    RemoteBackground {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            ScreenTopBar(
                title = "TV files",
                subtitle = device?.let { "Files on ${it.name}" } ?: "No TV connected",
                onBack = { viewModel.back() },
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (device == null || connected == null) {
                    FeatureUnavailableCard(
                        title = "Connect to the TV first",
                        message = "The file manager uses the TV's debugging bridge. Pair and connect to your TV, then open this screen again.",
                    )
                } else {
                    // Path + Up
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Folder",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = currentPath,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (currentPath != TvFiles.ROOT) {
                                TextButton(
                                    onClick = { viewModel.openTvFolder(TvFiles.parentOf(currentPath)) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Icon(Lucide.ArrowUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Up")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FileToolButton(
                            icon = Lucide.Upload,
                            label = "Send file",
                            onClick = { uploadPicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                        )
                        FileToolButton(
                            icon = Lucide.Folder,
                            label = "New folder",
                            onClick = { newFolderDialog = true },
                            modifier = Modifier.weight(1f),
                        )
                        FileToolButton(
                            icon = Lucide.Refresh,
                            label = "Refresh",
                            onClick = { viewModel.refreshTvFolder() },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    when (val working = op) {
                        TvFileOpState.Idle -> Unit
                        is TvFileOpState.Working -> GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = working.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SpacerHeight(6.dp)
                            val progress = working.progress
                            if (progress == null) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            } else {
                                LinearProgressIndicator(
                                    progress = { progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    when (val state = files) {
                        TvFilesState.Idle, is TvFilesState.Loading -> Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(modifier = Modifier.size(30.dp), strokeWidth = 3.dp)
                                SpacerHeight(10.dp)
                                Text(
                                    text = "Reading TV files…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        is TvFilesState.Error -> GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Couldn't open this folder",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            SpacerHeight(4.dp)
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SpacerHeight(10.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { viewModel.refreshTvFolder() }) { Text("Try again") }
                                if (state.path != TvFiles.ROOT) {
                                    TextButton(onClick = {
                                        viewModel.openTvFolder(TvFiles.parentOf(state.path))
                                    }) { Text("Go up") }
                                }
                            }
                        }

                        is TvFilesState.Loaded -> {
                            if (state.entries.isEmpty()) {
                                GlassCard(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "This folder is empty",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    SpacerHeight(4.dp)
                                    Text(
                                        text = "Use Send file to copy something from the phone, or New folder to create a folder.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                state.entries.forEach { entry ->
                                    fileRow(
                                        entry = entry,
                                        onOpen = {
                                            if (entry.isDirectory) {
                                                viewModel.openTvFolder(entry.path)
                                            } else if (entry.sizeBytes > TvFiles.MAX_EDIT_BYTES) {
                                                viewModel.show(
                                                    "${entry.name} is larger than 256 KB. Use Download to save it on the phone.",
                                                    MessageTone.INFO,
                                                )
                                            } else {
                                                viewModel.openTvTextFile(entry)
                                            }
                                        },
                                        onDownload = { viewModel.downloadTvFile(entry) },
                                        onMore = { moreTarget = entry },
                                    )
                                }
                            }
                        }
                    }
                    SpacerHeight(4.dp)
                    Text(
                        text = "Showing /sdcard (shared TV storage). Editing supports UTF-8 text up to 256 KB. Other files can be sent, received and shared.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (newFolderDialog && device != null) {
        NameDialog(
            title = "New folder",
            initial = "",
            confirmLabel = "Create",
            onConfirm = { name ->
                viewModel.createTvFolder(currentPath, name)
                newFolderDialog = false
            },
            onDismiss = { newFolderDialog = false },
        )
    }

    renameTarget?.let { target ->
        NameDialog(
            title = "Rename ${target.name}",
            initial = target.name,
            confirmLabel = "Rename",
            onConfirm = { name ->
                viewModel.renameTvFile(target, name)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete ${target.name}?") },
            text = {
                Text(
                    if (target.isDirectory) {
                        "This permanently deletes the folder and everything inside it from the TV."
                    } else {
                        "This permanently deletes the file from the TV."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTvFile(target)
                    deleteTarget = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    moreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moreTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(target.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!target.isDirectory) {
                        TextActionRow(Lucide.Share, "Share…") {
                            moreTarget = null
                            viewModel.shareTvFile(target)
                        }
                        TextActionRow(Lucide.Download, "Download to phone") {
                            moreTarget = null
                            viewModel.downloadTvFile(target)
                        }
                    }
                    TextActionRow(Lucide.Pencil, "Rename") {
                        moreTarget = null
                        renameTarget = target
                    }
                    TextActionRow(Lucide.Trash, "Delete", danger = true) {
                        moreTarget = null
                        deleteTarget = target
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moreTarget = null }) { Text("Close") }
            },
        )
    }

    // Text preview/editor dialog
    val textState = text
    if (textState !is TvTextFileState.None) {
        TvTextEditorDialog(
            state = textState,
            op = op,
            onSave = { path, name, content -> viewModel.saveTvTextFile(path, name, content) },
            onClose = { viewModel.closeTvTextFile() },
        )
    }
}

@Composable
private fun fileRow(
    entry: TvFileEntry,
    onOpen: () -> Unit,
    onDownload: () -> Unit,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surface.copy(alpha = 0.84f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .clickable(onClick = onOpen)
            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (entry.isDirectory) scheme.primary.copy(alpha = 0.14f)
                    else scheme.secondary.copy(alpha = 0.14f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (entry.isDirectory) Lucide.Folder else Lucide.FileText,
                contentDescription = null,
                tint = if (entry.isDirectory) scheme.primary else scheme.secondary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    entry.isDirectory -> "Folder"
                    entry.isSymlink -> "Link · ${TvFiles.formatSize(entry.sizeBytes)}"
                    else -> TvFiles.formatSize(entry.sizeBytes)
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (!entry.isDirectory) {
            SmallFileAction(Lucide.Download, "Download ${entry.name}", onDownload)
        }
        SmallFileAction(Lucide.Menu, "More actions for ${entry.name}", onMore)
    }
}

@Composable
private fun SmallFileAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun FileToolButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.8f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp), tint = scheme.onSurface)
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TextActionRow(
    icon: ImageVector,
    label: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (danger) scheme.error else scheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    val valid = TvFiles.isValidName(value.trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text("Name") },
                singleLine = true,
                isError = value.isNotEmpty() && !valid,
                supportingText = if (value.isNotEmpty() && !valid) {
                    { Text("A name can't contain / or be . or ..") }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value.trim()) },
                enabled = valid,
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun TvTextEditorDialog(
    state: TvTextFileState,
    op: TvFileOpState,
    onSave: (String, String, String) -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val path = when (state) {
        is TvTextFileState.Loading -> state.path
        is TvTextFileState.Loaded -> state.path
        is TvTextFileState.Error -> state.path
        TvTextFileState.None -> return
    }
    val name = when (state) {
        is TvTextFileState.Loading -> state.name
        is TvTextFileState.Loaded -> state.name
        is TvTextFileState.Error -> state.name
        TvTextFileState.None -> return
    }
    val loadedContent = (state as? TvTextFileState.Loaded)?.content
    var content by remember(path) { mutableStateOf(loadedContent ?: "") }
    var editorReady by remember(path) { mutableStateOf(false) }
    var saveRequested by remember(path) { mutableStateOf(false) }

    LaunchedEffect(loadedContent) {
        if (loadedContent != null && !editorReady) {
            content = loadedContent
            editorReady = true
        }
    }
    // Close only when the save operation that we started has finished and the
    // stored file content really matches what the user typed.
    LaunchedEffect(op, loadedContent) {
        if (saveRequested && op !is TvFileOpState.Working && loadedContent == content) {
            saveRequested = false
            onClose()
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(620.dp),
            shape = RoundedCornerShape(26.dp),
            color = scheme.surface,
            contentColor = scheme.onSurface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = path,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                when (state) {
                    is TvTextFileState.Loading -> Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                            SpacerHeight(8.dp)
                            Text(
                                "Reading file…",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    is TvTextFileState.Error -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(Lucide.Info, contentDescription = null, tint = scheme.onSurfaceVariant)
                        SpacerHeight(8.dp)
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        SpacerHeight(6.dp)
                        Text(
                            text = "Binary or very large files can still be downloaded or shared from the file list.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }

                    is TvTextFileState.Loaded -> OutlinedTextField(
                        value = content,
                        onValueChange = { content = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                        enabled = op !is TvFileOpState.Working,
                    )

                    TvTextFileState.None -> Unit
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (state is TvTextFileState.Loaded) {
                        val dirty = content != loadedContent
                        TextButton(
                            onClick = onClose,
                            enabled = op !is TvFileOpState.Working,
                        ) { Text("Close") }
                        Spacer(Modifier.width(6.dp))
                        TextButton(
                            onClick = {
                                saveRequested = true
                                onSave(path, name, content)
                            },
                            enabled = dirty && op !is TvFileOpState.Working,
                        ) { Text(if (dirty) "Save" else "Saved", fontWeight = FontWeight.SemiBold) }
                    } else {
                        TextButton(onClick = onClose) { Text("Close") }
                    }
                }
            }
        }
    }
}
