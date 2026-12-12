package dev.wplayer.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.wplayer.app.R
import dev.wplayer.app.data.LockState
import dev.wplayer.app.data.model.MediaEntry
import dev.wplayer.app.data.model.PinnedFolder
import dev.wplayer.app.data.model.Source
import dev.wplayer.app.data.model.SourceProtocol
import dev.wplayer.app.data.name
import dev.wplayer.app.data.parentPath
import dev.wplayer.app.data.pinned
import dev.wplayer.app.data.shownPins
import dev.wplayer.app.data.unpinned
import dev.wplayer.app.ui.browser.StoragePermissionGate
import dev.wplayer.app.ui.common.UserError
import dev.wplayer.app.ui.common.catchingFailures
import dev.wplayer.app.ui.common.message
import dev.wplayer.app.ui.common.transparentRowColors
import dev.wplayer.app.ui.sources.displayName
import dev.wplayer.app.ui.sources.icon

/** The sources a folder can be pinned from, and the locks that keep some folders out of sight. */
data class PinnedFoldersState(val sources: List<Source> = emptyList(), val locks: LockState = LockState())

/** What the folder picker asks of the app: the folders to walk. */
interface PinnedFolderActions {
    /** The subfolders of [path] in the source [sourceKey], for picking a folder to pin. */
    suspend fun listFolders(sourceKey: String, path: String): List<MediaEntry>
}

/**
 * The folders pinned to the home screen: opens a dialog that lists them, unpins
 * them and pins a folder picked from one of the sources.
 */
@Composable
internal fun PinnedFoldersRow(
    pinned: List<PinnedFolder>,
    state: PinnedFoldersState,
    actions: PinnedFolderActions,
    onChange: ((List<PinnedFolder>) -> List<PinnedFolder>) -> Unit,
) {
    val shown = shownPins(pinned, state.sources, state.locks)
    var managing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_pinned_folders)) },
        trailingContent = {
            Text(
                text = if (shown.isEmpty()) stringResource(R.string.settings_pinned_folders_none) else shown.size.toString(),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        },
        colors = transparentRowColors(),
        modifier = Modifier.clickable { managing = true },
    )
    when {
        adding -> FolderPickerDialog(
            sources = state.sources,
            locks = state.locks,
            listFolders = actions::listFolders,
            onPin = { folder ->
                onChange { it.pinned(folder) }
                adding = false
            },
            onCancel = { adding = false },
        )
        managing -> AlertDialog(
            onDismissRequest = { managing = false },
            title = { Text(stringResource(R.string.settings_pinned_folders)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    shown.forEach { pin ->
                        // The button sits beside the row, not inside it, so a remote can reach it.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ListItem(
                                headlineContent = { Text(pin.folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text("${pin.source.displayName()} · ${pin.folder.path}", maxLines = 1, overflow = TextOverflow.StartEllipsis)
                                },
                                colors = transparentRowColors(),
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onChange { it.unpinned(pin.folder) } }) {
                                // Not the trash can: that would read as deleting the folder itself.
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.pinned_folder_unpin))
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_pinned_folders_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { adding = true }) { Text(stringResource(R.string.pinned_folder_add)) } },
            dismissButton = { TextButton(onClick = { managing = false }) { Text(stringResource(R.string.action_ok)) } },
        )
    }
}

/** A folder of the picker, as it is being listed. */
private sealed interface PickedFolder {
    data object Loading : PickedFolder
    data class Listed(val folders: List<MediaEntry>) : PickedFolder
    data class Failed(val error: UserError) : PickedFolder
}

/**
 * Picks a folder: first the source, then down its folders. The folder being
 * shown is the one pinned; a source's root cannot be, since its card opens it.
 */
@Composable
private fun FolderPickerDialog(
    sources: List<Source>,
    locks: LockState,
    listFolders: suspend (String, String) -> List<MediaEntry>,
    onPin: (PinnedFolder) -> Unit,
    onCancel: () -> Unit,
) {
    var source by remember { mutableStateOf<Source?>(null) }
    var path by remember { mutableStateOf("/") }
    val parent = parentPath(path)
    val goUp = { parent?.let { path = it } ?: run { source = null } }
    val chosen = source
    // The session locks again when the app leaves the foreground, with this dialog still open:
    // a locked folder being shown goes out of sight, and the picker moves up to one that is not.
    val hidden = chosen != null && locks.isHidden(chosen.key, path)
    LaunchedEffect(hidden) {
        val key = chosen?.key ?: return@LaunchedEffect
        var visible = path
        while (locks.isHidden(key, visible)) visible = parentPath(visible) ?: break
        path = visible
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Column {
                Text(stringResource(R.string.pinned_folder_add))
                if (chosen != null) {
                    Text(
                        text = "${chosen.displayName()} · $path",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.StartEllipsis,
                    )
                }
            }
        },
        text = {
            // Inside the dialog, whose window gets the back gesture: it goes up a level before it cancels.
            BackHandler(enabled = chosen != null, onBack = goUp)
            Box(Modifier.heightIn(max = PICKER_MAX_HEIGHT)) {
                if (chosen == null) {
                    LazyColumn(Modifier.fillMaxWidth()) {
                        items(sources, key = { it.key }) { item ->
                            PickerRow(item.displayName(), item.protocol.icon) {
                                source = item
                                path = "/"
                            }
                        }
                    }
                } else if (!hidden) {
                    FolderList(chosen, path, locks, listFolders, onOpen = { path = it }, onUp = goUp)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = chosen != null && parent != null && !hidden, onClick = { chosen?.let { onPin(PinnedFolder(it.key, path)) } }) {
                Text(stringResource(R.string.pinned_folder_pin_here))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun FolderList(
    source: Source,
    path: String,
    /** Listed again when they change: the listing leaves out folders they hide. */
    locks: LockState,
    listFolders: suspend (String, String) -> List<MediaEntry>,
    onOpen: (String) -> Unit,
    onUp: () -> Unit,
) {
    var folder by remember { mutableStateOf<PickedFolder>(PickedFolder.Loading) }
    // Counts the storage permission being granted, to list the folder again.
    var granted by remember { mutableIntStateOf(0) }
    LaunchedEffect(source.key, path, granted, locks) {
        folder = PickedFolder.Loading
        folder = catchingFailures { listFolders(source.key, path) }
            .fold({ PickedFolder.Listed(it) }, { PickedFolder.Failed(UserError.from(it)) })
    }
    val list: @Composable () -> Unit = {
        // A list of its own for each folder, so one opens at its top however far the last was scrolled.
        key(path) { FolderRows(folder, onOpen, onUp) }
    }
    if (source.protocol == SourceProtocol.LOCAL) StoragePermissionGate(onGranted = { granted++ }, content = list) else list()
}

@Composable
private fun FolderRows(folder: PickedFolder, onOpen: (String) -> Unit, onUp: () -> Unit) {
    LazyColumn(Modifier.fillMaxWidth()) {
            item(key = "..") { PickerRow(stringResource(R.string.browser_parent_folder), Icons.Outlined.DriveFolderUpload, onUp) }
            when (val current = folder) {
                PickedFolder.Loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                is PickedFolder.Failed -> item(key = "error") {
                    PickerMessage(stringResource(R.string.browser_error, current.error.message()))
                }
                is PickedFolder.Listed -> {
                    if (current.folders.isEmpty()) item(key = "empty") { PickerMessage(stringResource(R.string.pinned_folder_no_subfolders)) }
                    items(current.folders, key = { it.path }) { entry ->
                        PickerRow(entry.name, Icons.Outlined.Folder) { onOpen(entry.path) }
                    }
                }
            }
    }
}

@Composable
private fun PickerRow(text: String, icon: ImageVector, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = transparentRowColors(),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun PickerMessage(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

private val PICKER_MAX_HEIGHT = 400.dp
