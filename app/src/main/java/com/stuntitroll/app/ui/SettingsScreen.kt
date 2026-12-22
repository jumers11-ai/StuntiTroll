package com.stuntitroll.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Divider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.stuntitroll.app.util.Prefs

@Composable
fun SettingsScreen(
    prefs: Prefs,
    overlayPermissionGranted: Boolean,
    capturePermissionGranted: Boolean,
    onRequestCapturePermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onOverlayToggled: (Boolean) -> Unit,
    onVaryToggled: (Boolean) -> Unit,
    onBufferSecondsChanged: (Int) -> Unit
) {
    var bufferSeconds by remember { mutableStateOf(prefs.bufferSeconds) }
    var overlayEnabled by remember { mutableStateOf(prefs.overlayEnabled) }
    var varyEnabled by remember { mutableStateOf(prefs.varyEnabled) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.setup_capture_section), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                if (capturePermissionGranted) R.string.setup_capture_permission_ok
                else R.string.setup_capture_permission_missing
            ),
            modifier = Modifier.padding(top = 4.dp)
        )
        if (!capturePermissionGranted) {
            OutlinedButton(onClick = onRequestCapturePermission, modifier = Modifier.padding(top = 4.dp)) {
                Text("Przyznaj dostęp")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.setup_capture_length, bufferSeconds), modifier = Modifier.fillMaxWidth(0.5f))
            Slider(
                value = bufferSeconds.toFloat(),
                valueRange = 2f..30f,
                steps = 27,
                onValueChange = { bufferSeconds = it.toInt() },
                onValueChangeFinished = { onBufferSecondsChanged(bufferSeconds) }
            )
        }
        Text(
            stringResource(R.string.setup_capture_note),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp)
        )

        Divider(modifier = Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.setup_overlay_section), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(
            stringResource(
                if (overlayPermissionGranted) R.string.setup_overlay_permission_ok
                else R.string.setup_overlay_permission_missing
            ),
            modifier = Modifier.padding(top = 4.dp)
        )
        if (!overlayPermissionGranted) {
            OutlinedButton(onClick = onRequestOverlayPermission, modifier = Modifier.padding(top = 4.dp)) {
                Text("Przyznaj dostęp")
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.setup_overlay_enable), modifier = Modifier.weight(1f))
            Switch(
                checked = overlayEnabled,
                enabled = overlayPermissionGranted,
                onCheckedChange = {
                    overlayEnabled = it
                    onOverlayToggled(it)
                }
            )
        }
        Text(
            stringResource(R.string.setup_overlay_hint),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp)
        )

        Divider(modifier = Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.setup_playback_section), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.setup_playback_note),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp)
        )

        Divider(modifier = Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.setup_vary_section), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.setup_vary_enable), modifier = Modifier.weight(1f))
            Switch(
                checked = varyEnabled,
                onCheckedChange = {
                    varyEnabled = it
                    onVaryToggled(it)
                }
            )
        }
    }
}
