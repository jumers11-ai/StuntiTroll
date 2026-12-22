package com.stuntitroll.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.stuntitroll.app.R
import com.stuntitroll.app.model.Clip

@Composable
fun ClipsScreen(
    clips: List<Clip>,
    capturePermissionGranted: Boolean,
    onRequestCapturePermission: () -> Unit,
    onImportWav: () -> Unit,
    onRenameClip: (Clip, String) -> Unit,
    onDeleteClip: (Clip) -> Unit,
    onReorder: (List<Clip>) -> Unit,
    onPlayClip: (Clip) -> Unit,
    onClipNow: () -> Unit,
    onRandom: () -> Unit,
    onStopPlayback: () -> Unit
) {
    var renameTarget by remember { mutableStateOf<Clip?>(null) }
    var deleteTarget by remember { mutableStateOf<Clip?>(null) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { if (capturePermissionGranted) onClipNow() else onRequestCapturePermission() }) {
                Text(stringResource(R.string.clip_now))
            }
            OutlinedButton(onClick = onRandom) { Text(stringResource(R.string.clip_random)) }
            OutlinedButton(onClick = onStopPlayback) { Text(stringResource(R.string.clip_stop)) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            OutlinedButton(onClick = onImportWav) { Text(stringResource(R.string.clip_import)) }
        }

        if (clips.isEmpty()) {
            Text(
                stringResource(R.string.clip_empty),
                modifier = Modifier.padding(top = 32.dp)
            )
        } else {
            LazyColumn(Modifier.padding(top = 12.dp)) {
                items(clips, key = { it.id }) { clip ->
                    val index = clips.indexOf(clip)
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onPlayClip(clip) }) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                                }
                                Text(clip.name, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    if (index > 0) onReorder(clips.toMutableList().apply {
                                        add(index - 1, removeAt(index))
                                    })
                                }) { Icon(Icons.Filled.ArrowUpward, contentDescription = null) }
                                IconButton(onClick = {
                                    if (index < clips.size - 1) onReorder(clips.toMutableList().apply {
                                        add(index + 1, removeAt(index))
                                    })
                                }) { Icon(Icons.Filled.ArrowDownward, contentDescription = null) }
                                IconButton(onClick = { renameTarget = clip }) {
                                    Icon(Icons.Filled.Edit, contentDescription = null)
                                }
                                IconButton(onClick = { deleteTarget = clip }) {
                                    Icon(Icons.Filled.Delete, contentDescription = null)
                                }
                            }
                            Waveform(clip.peaks, Modifier.padding(start = 40.dp, end = 8.dp))
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { clip ->
        var text by remember(clip) { mutableStateOf(clip.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(stringResource(R.string.clip_rename)) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }) },
            confirmButton = {
                TextButton(onClick = {
                    onRenameClip(clip, text)
                    renameTarget = null
                }) { Text(stringResource(R.string.clip_rename)) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Anuluj") } }
        )
    }

    deleteTarget?.let { clip ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.clip_delete)) },
            text = { Text(clip.name) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteClip(clip)
                    deleteTarget = null
                }) { Text(stringResource(R.string.clip_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } }
        )
    }
}
