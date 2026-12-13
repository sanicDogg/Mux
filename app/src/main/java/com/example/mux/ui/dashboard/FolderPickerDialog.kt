package com.example.mux.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing
import java.io.File

/**
 * Browses real directories and returns one as an absolute path.
 *
 * Deliberately not the system folder picker: `ACTION_OPEN_DOCUMENT_TREE` returns a `content://`
 * tree URI backed by a `DocumentFile`, which cannot be expressed as a path. `rsyncd` takes a
 * plain `path =` in `rsyncd.conf` and does raw `chdir`/`open` calls, so it needs a real
 * filesystem path. The app already holds `MANAGE_EXTERNAL_STORAGE`, so [File] listings over
 * shared storage work directly.
 *
 * @param initialPath the folder to open at; falls back to shared storage when blank or missing.
 * @param onDismiss called on cancel or outside tap.
 * @param onSelect receives the chosen absolute path.
 */
@Composable
fun FolderPickerDialog(
    initialPath: String?,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val spacing = MaterialTheme.spacing

    var history by remember(initialPath) { mutableStateOf(initialHistory(initialPath)) }
    val current = history.last()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.microGap)) {
                Text(stringResource(R.string.rsync_folder_picker_title))
                Text(
                    text = current.absolutePath,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            FolderList(
                directory = current,
                onEnter = { child -> history = history + child },
            )
        },
        confirmButton = {
            TextButton(onClick = { onSelect(current.absolutePath) }) {
                Text(stringResource(R.string.rsync_folder_picker_use))
            }
        },
        dismissButton = {
            if (history.size > 1) {
                IconButton(onClick = { history = history.dropLast(1) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.rsync_folder_picker_up),
                    )
                }
            }
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.rsync_folder_picker_cancel))
            }
        },
    )
}

@Composable
private fun FolderList(
    directory: File,
    onEnter: (File) -> Unit,
) {
    val entries = remember(directory) { listChildDirectories(directory) }

    if (entries.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.rsync_folder_picker_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
        items(entries, key = { it.absolutePath }) { child ->
            ListItem(
                headlineContent = { Text(child.name) },
                leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEnter(child) },
            )
        }
    }
}

private fun initialHistory(initialPath: String?): List<File> {
    val configured = initialPath?.takeIf { it.isNotBlank() }?.let(::File)
    val start = configured?.takeIf { it.isDirectory } ?: DEFAULT_BROWSE_ROOT
    return listOf(start)
}

private fun listChildDirectories(directory: File): List<File> =
    runCatching {
        directory.listFiles()
            ?.filter { it.isDirectory && it.canRead() }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
    }.getOrDefault(emptyList())

private val DEFAULT_BROWSE_ROOT = File("/storage/emulated/0")

@Preview(name = "Folder picker", showBackground = true, widthDp = 420)
@Composable
private fun FolderPickerDialogPreview() {
    MuxTheme(dynamicColor = false) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.rsync_folder_picker_title)) },
            text = {
                Box(modifier = Modifier.padding(MaterialTheme.spacing.itemGap)) {
                    Text("/storage/emulated/0/DCIM", fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = {}) { Text(stringResource(R.string.rsync_folder_picker_use)) }
            },
        )
    }
}
