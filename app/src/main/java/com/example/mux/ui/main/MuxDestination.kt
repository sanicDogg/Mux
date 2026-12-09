package com.example.mux.ui.main

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.mux.R

/**
 * Top app bar actions a destination can contribute. The shell owns the single
 * [androidx.compose.material3.TopAppBar], so global-scope actions (like clearing
 * the whole notification log) must be declared here instead of living inside a
 * screen-level status card.
 */
enum class MuxHeaderAction(@StringRes val contentDescriptionRes: Int) {
    /** Wipes the notification log — global to the whole list, not to one entry. */
    CLEAR_NOTIFICATION_LOGS(R.string.acc_clear_logs),

    /**
     * Commits every endpoint field on the settings screen at once, replacing the per-field
     * save buttons. Rendered as an icon so it never crowds out the title in a compact window.
     */
    SAVE_SETTINGS(R.string.acc_save_all_settings)
}

enum class MuxDestination(
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    /** Primary destinations appear in the bottom bar / rail / drawer. */
    val isPrimary: Boolean = true,
    /** Actions rendered in the top app bar while this destination is active. */
    val headerActions: List<MuxHeaderAction> = emptyList()
) {
    DASHBOARD(R.string.title_dashboard, Icons.Rounded.Dashboard),
    NOTIFICATIONS_FAST(
        R.string.title_notifications_fast,
        Icons.Rounded.Notifications,
        headerActions = listOf(MuxHeaderAction.CLEAR_NOTIFICATION_LOGS)
    ),
    DEVICE_STATE(R.string.title_device_state, Icons.Outlined.Smartphone),
    SETTINGS(
        R.string.title_settings,
        Icons.Rounded.Settings,
        headerActions = listOf(MuxHeaderAction.SAVE_SETTINGS)
    ),

    /** Detail destination reached from the Dashboard console; never a nav item. */
    TERMINAL_INSPECTOR(R.string.title_terminal_inspector, Icons.Rounded.Terminal, isPrimary = false);

    companion object {
        val primaryEntries: List<MuxDestination> = entries.filter { it.isPrimary }
    }
}
