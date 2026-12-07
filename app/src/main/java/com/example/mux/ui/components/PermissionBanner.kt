package com.example.mux.ui.components

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

internal fun shouldShowPermissionBanner(
    isNotificationListenerGranted: Boolean,
    isNotificationForwardingEnabled: Boolean
): Boolean = isNotificationForwardingEnabled && !isNotificationListenerGranted

/**
 * @param isNotificationListenerGranted whether the system notification listener access is granted.
 * @param isNotificationForwardingEnabled current "Notification Interception" toggle state.
 */
@Composable
fun PermissionBanner(
    isNotificationListenerGranted: Boolean,
    isNotificationForwardingEnabled: Boolean,
    modifier: Modifier = Modifier,
    onGrantClick: (() -> Unit)? = null
) {
    if (!shouldShowPermissionBanner(isNotificationListenerGranted, isNotificationForwardingEnabled)) return

    val context = LocalContext.current
    val spacing = MaterialTheme.spacing

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            verticalAlignment = Alignment.Top
        ) {
            // Decorative: the adjacent title already names the problem.
            Icon(
                imageVector = Icons.Rounded.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.permission_banner_title),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.padding(top = spacing.microGap))
                Text(
                    text = stringResource(R.string.permission_banner_body),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.padding(top = spacing.itemGap))
                Button(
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
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(spacing.iconGap))
                    Text(text = stringResource(R.string.permission_banner_action))
                }
            }
        }
    }
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun PermissionBannerPreview() {
    MuxTheme(dynamicColor = false) {
        PermissionBanner(
            isNotificationListenerGranted = false,
            isNotificationForwardingEnabled = true,
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            onGrantClick = {}
        )
    }
}