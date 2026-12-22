package com.stuntitroll.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.stuntitroll.app.R
import com.stuntitroll.app.model.Clip
import com.stuntitroll.app.util.Prefs

@Composable
fun AppRoot(
    prefs: Prefs,
    clips: List<Clip>,
    overlayPermissionGranted: Boolean,
    capturePermissionGranted: Boolean,
    onConsentAccepted: () -> Unit,
    onRequestRecordAudio: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onImportWav: () -> Unit,
    onRenameClip: (Clip, String) -> Unit,
    onDeleteClip: (Clip) -> Unit,
    onReorder: (List<Clip>) -> Unit,
    onPlayClip: (Clip) -> Unit,
    onClipNow: () -> Unit,
    onRandom: () -> Unit,
    onStopPlayback: () -> Unit,
    onOverlayToggled: (Boolean) -> Unit,
    onVaryToggled: (Boolean) -> Unit,
    onBufferSecondsChanged: (Int) -> Unit
) {
    var consentShown by remember { mutableStateOf(!prefs.consentAccepted) }
    var tab by remember { mutableStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.GraphicEq, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_clips)) }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_setup)) }
                )
            }
        }
    ) { padding ->
        androidx.compose.foundation.layout.Box(Modifier.padding(padding)) {
            when (tab) {
                0 -> ClipsScreen(
                    clips = clips,
                    capturePermissionGranted = capturePermissionGranted,
                    onRequestCapturePermission = {
                        if (!prefs.consentAccepted) consentShown = true else onRequestRecordAudio()
                    },
                    onImportWav = onImportWav,
                    onRenameClip = onRenameClip,
                    onDeleteClip = onDeleteClip,
                    onReorder = onReorder,
                    onPlayClip = onPlayClip,
                    onClipNow = onClipNow,
                    onRandom = onRandom,
                    onStopPlayback = onStopPlayback
                )
                1 -> SettingsScreen(
                    prefs = prefs,
                    overlayPermissionGranted = overlayPermissionGranted,
                    capturePermissionGranted = capturePermissionGranted,
                    onRequestCapturePermission = {
                        if (!prefs.consentAccepted) consentShown = true else onRequestRecordAudio()
                    },
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onOverlayToggled = onOverlayToggled,
                    onVaryToggled = onVaryToggled,
                    onBufferSecondsChanged = onBufferSecondsChanged
                )
            }
        }
    }

    if (consentShown) {
        ConsentDialog(
            onAccept = {
                onConsentAccepted()
                consentShown = false
                onRequestRecordAudio()
            },
            onDecline = { consentShown = false }
        )
    }
}
