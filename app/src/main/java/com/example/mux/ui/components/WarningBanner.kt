package com.example.mux.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.example.mux.ui.theme.spacing

/**
 * Shared shell for the red warning banners that report a missing system permission or an
 * unsafe fallback. Owns the container, the decorative icon and the title/body spacing, so
 * each banner only supplies its copy and its call to action.
 *
 * Defaults to the compact scale: these banners stack above the dashboard status cards, and
 * matching them keeps a warning from out-shouting the card that reports actual state. Override
 * only when a banner sits in a context that establishes a larger type scale around it.
 *
 * @param content extra lines between the body and the action, e.g. a diagnostic value.
 * @param action call to action; the leading gap is added only when this is supplied.
 */
@Composable
fun WarningBanner(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    bodyStyle: TextStyle = MaterialTheme.typography.bodySmall,
    content: @Composable ColumnScope.() -> Unit = {},
    action: (@Composable () -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(spacing.contentPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            verticalAlignment = Alignment.Top,
        ) {
            if (icon != null) {
                // Decorative: the adjacent title already names the problem.
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = titleStyle)
                Spacer(modifier = Modifier.padding(top = spacing.microGap))
                Text(text = body, style = bodyStyle)
                content()
                if (action != null) {
                    Spacer(modifier = Modifier.padding(top = spacing.itemGap))
                    action()
                }
            }
        }
    }
}

/** Error-coloured call to action used inside [WarningBanner]. */
@Composable
fun WarningBannerAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
    ) {
        if (icon != null) {
            Icon(imageVector = icon, contentDescription = null)
            Spacer(modifier = Modifier.width(MaterialTheme.spacing.iconGap))
        }
        Text(text = text)
    }
}
