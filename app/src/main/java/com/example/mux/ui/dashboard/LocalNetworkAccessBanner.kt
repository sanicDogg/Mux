package com.example.mux.ui.dashboard

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.mux.R
import com.example.mux.service.LocalNetworkAccess
import com.example.mux.ui.components.WarningBanner
import com.example.mux.ui.components.WarningBannerAction
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Red banner telling the user that Android 17+ is dropping every inbound connection until the
 * "Nearby devices" permission is granted.
 *
 * The server still starts in this state, which is exactly the trap this banner defuses: the
 * dashboard shows a running server while the client silently hangs, so without an explicit,
 * actionable warning the failure looks like a broken app rather than a missing grant.
 *
 * @param isDenied `true` only on Android 17+ where [LocalNetworkAccess.isGranted] is `false`.
 * @param onGranted invoked after the user grants the permission, so the caller can drop the
 *   banner immediately instead of waiting for the next resume.
 */
@Composable
fun LocalNetworkAccessBanner(
    isDenied: Boolean,
    onGranted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isDenied) return

    val context = LocalContext.current
    val activity = LocalActivity.current

    // A permanent denial is indistinguishable from a first ask by rationale alone: both report
    // `false`. Remembering that the dialog was already shown at least once closes that gap, and
    // the flag is persisted so a cold start does not re-fire a dialog the system would suppress.
    var hasRequested by remember { mutableStateOf(LocalNetworkAccess.hasRequestedPermission(context)) }
    var shouldShowRationale by remember { mutableStateOf(activity.hasLocalNetworkRationale()) }

    // Re-read on resume so a round trip through system Settings leaves the button accurate.
    LifecycleResumeEffect(Unit) {
        hasRequested = hasRequested || LocalNetworkAccess.hasRequestedPermission(context)
        shouldShowRationale = activity.hasLocalNetworkRationale()
        onPauseOrDispose { }
    }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasRequested = true
        shouldShowRationale = activity.hasLocalNetworkRationale()
        if (granted) onGranted()
    }

    // "Don't ask again", or a second denial, leaves the platform refusing to show the dialog, so
    // the only remaining path is the app's system settings page.
    val opensSettings = LocalNetworkAccess.shouldOpenAppSettings(
        hasRequested = hasRequested,
        shouldShowRationale = shouldShowRationale,
    )

    WarningBanner(
        title = stringResource(R.string.local_network_denied_title),
        body = stringResource(R.string.local_network_denied_body),
        modifier = modifier,
        icon = Icons.Rounded.WifiOff,
        action = {
            if (opensSettings) {
                WarningBannerAction(
                    text = stringResource(R.string.local_network_denied_action_settings),
                    icon = Icons.Rounded.Settings,
                    onClick = { LocalNetworkAccess.openAppPermissionSettings(context) },
                )
            } else {
                WarningBannerAction(
                    text = stringResource(R.string.local_network_denied_action),
                    icon = Icons.Rounded.WifiOff,
                    onClick = {
                        // Recorded before the launch so a denial that never reaches the result
                        // callback still moves the banner onto the Settings path.
                        LocalNetworkAccess.markPermissionRequested(context)
                        hasRequested = true
                        launcher.launch(LocalNetworkAccess.PERMISSION)
                    },
                )
            }
        },
    )
}

/**
 * Reads `shouldShowRequestPermissionRationale` for [LocalNetworkAccess.PERMISSION].
 *
 * `false` is also the answer when no Activity is hosting the composition (a preview, for example),
 * and treating that as "no rationale" keeps the button reachable there.
 */
private fun Activity?.hasLocalNetworkRationale(): Boolean =
    this?.shouldShowRequestPermissionRationale(LocalNetworkAccess.PERMISSION) == true

@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Composable
private fun LocalNetworkAccessBannerPreview() {
    MuxTheme(dynamicColor = false) {
        LocalNetworkAccessBanner(
            isDenied = true,
            onGranted = {},
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
        )
    }
}
