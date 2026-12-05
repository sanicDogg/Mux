package com.example.mux.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.ui.theme.MuxSemanticColors
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing

/** Line count shown while collapsed; the chevron reveals the rest. */
private const val CollapsedJsonMaxLines = 8

@Composable
fun RawJsonPayload(
    json: String,
    modifier: Modifier = Modifier,
    onCopied: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val muxColors = MaterialTheme.muxColors
    // LocalClipboardManager is deprecated in favour of the suspending LocalClipboard;
    // the synchronous setText path is what we need for a one-tap copy affordance.
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val clipboardLabel = stringResource(R.string.raw_json_payload)
    val displayText = json.ifBlank { stringResource(R.string.none_placeholder) }
    val highlighted = remember(displayText, muxColors) { highlightJson(displayText, muxColors) }

    var isExpanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        label = "JsonChevronRotation"
    )
    val expandLabel = stringResource(R.string.expand_json_payload)
    val collapseLabel = stringResource(R.string.collapse_json_payload)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(muxColors.terminalBackground, MaterialTheme.shapes.medium)
            .padding(spacing.itemGap),
        verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.raw_json_payload),
                style = MaterialTheme.typography.labelSmall,
                color = muxColors.terminalSystem,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(displayText))
                    onCopied?.invoke()
                },
                modifier = Modifier
                    .size(32.dp)
                    .semantics { contentDescription = clipboardLabel }
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = muxColors.terminalMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = { isExpanded = !isExpanded },
                modifier = Modifier
                    .size(32.dp)
                    .semantics {
                        contentDescription = if (isExpanded) collapseLabel else expandLabel
                        stateDescription = if (isExpanded) collapseLabel else expandLabel
                    }
            ) {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = muxColors.terminalMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
        }
        Text(
            text = highlighted,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = muxColors.terminalText,
            maxLines = if (isExpanded) Int.MAX_VALUE else CollapsedJsonMaxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize()
        )
    }
}

/**
 * Tokenizes a JSON string into a single [AnnotatedString]: keys are highlighted in
 * the terminal accent, string values in the rclone green, numbers/booleans/null in
 * the tuna blue and structural punctuation stays muted.
 *
 * Deliberately a light-weight lexer rather than a full parser — payloads are
 * already valid JSON (or a `toString()` fallback), and this avoids allocating a
 * JsonElement tree on every recomposition.
 */
private fun highlightJson(
    json: String,
    colors: MuxSemanticColors
): AnnotatedString {
    val keyStyle = SpanStyle(color = colors.terminalSystem, fontWeight = FontWeight.Medium)
    val stringStyle = SpanStyle(color = colors.terminalRclone)
    val literalStyle = SpanStyle(color = colors.terminalTuna)
    val punctuationStyle = SpanStyle(color = colors.terminalMuted)

    return buildAnnotatedString {
        var index = 0
        while (index < json.length) {
            val char = json[index]
            when {
                char == '"' -> {
                    // Scan the full string token, honouring escaped quotes.
                    var end = index + 1
                    while (end < json.length) {
                        if (json[end] == '\\') end += 2 else if (json[end] == '"') break else end++
                    }
                    val token = json.substring(index, (end + 1).coerceAtMost(json.length))
                    // A string token followed by ':' is an object key.
                    val isKey = json.getOrNull(end + 1)?.let { next -> next == ':' } == true
                    withStyle(if (isKey) keyStyle else stringStyle) { append(token) }
                    index = (end + 1).coerceAtMost(json.length)
                }

                char.isDigit() || char == '-' -> {
                    var end = index
                    while (end < json.length && (json[end].isDigit() || json[end] in "-+.eE")) end++
                    withStyle(literalStyle) { append(json.substring(index, end)) }
                    index = end
                }

                char.isLetter() -> {
                    var end = index
                    while (end < json.length && json[end].isLetter()) end++
                    withStyle(literalStyle) { append(json.substring(index, end)) }
                    index = end
                }

                char in "{}[],:" -> {
                    withStyle(punctuationStyle) { append(char) }
                    index++
                }

                else -> {
                    append(char)
                    index++
                }
            }
        }
    }
}

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun RawJsonPayloadPreview() {
    MuxTheme(dynamicColor = false) {
        Column(
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sectionGap)
        ) {
            RawJsonPayload(
                json = """{"type":"DEVICE_STATE","batteryLevel":87,"isWifiConnected":true,"wifiName":"HomeNet-5G","timestampIso":"2026-02-11T09:41:00Z"}"""
            )
            RawJsonPayload(json = "")
        }
    }
}
