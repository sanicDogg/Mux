package com.example.mux.ui.components

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

internal fun shouldShowNotificationAccessBanner(
    isNotificationListenerGranted: Boolean,
    isNotificationForwardingEnabled: Boolean
): Boolean = isNotificationForwardingEnabled && !isNotificationListenerGranted

/**
 * @param isNotificationListenerGranted whether the system notification listener access is granted.
 * @param isNotificationForwardingEnabled current "Notification Interception" toggle state.
 */
@Composable
fun NotificationAccessBanner(
    isNotificationListenerGranted: Boolean,
    isNotificationForwardingEnabled: Boolean,
    modifier: Modifier = Modifier,
    onGrantClick: (() -> Unit)? = null
) {
    if (!shouldShowNotificationAccessBanner(isNotificationListenerGranted, isNotificationForwardingEnabled)) return

    val context = LocalContext.current

    WarningBanner(
        title = stringResource(R.string.notification_access_banner_title),
        body = stringResource(R.string.notification_access_banner_body),
        modifier = modifier,
        icon = Icons.Rounded.NotificationsOff,
        action = {
            WarningBannerAction(
                text = stringResource(R.string.notification_access_banner_action),
                icon = Icons.Rounded.Settings,
                onClick = {
                    if (onGrantClick != null) {
                        onGrantClick()
                    } else {
                        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }
                },
            )
        },
    )
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun NotificationAccessBannerPreview() {
    MuxTheme(dynamicColor = false) {
        NotificationAccessBanner(
            isNotificationListenerGranted = false,
            isNotificationForwardingEnabled = true,
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            onGrantClick = {}
        )
    }
}

@Preview(name = "Interception off", showBackground = true, widthDp = 360)
@Composable
private fun NotificationAccessBannerHiddenPreview() {
    MuxTheme(dynamicColor = false) {
        NotificationAccessBanner(
            isNotificationListenerGranted = false,
            isNotificationForwardingEnabled = false,
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            onGrantClick = {}
        )
    }
}
