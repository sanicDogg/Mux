package com.example.mux.ui.components

import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.muxColors
import com.example.mux.ui.theme.spacing
import kotlinx.coroutines.launch

/**
 * Read-only, syntax-highlighted JSON console with Copy and Share actions.
 *
 * Always dark, and always rendered in full so a payload is never truncated.
 * [onCopied] fires after the text reaches the clipboard (e.g. to show a snackbar).
 */
@Composable
fun RawJsonPayload(
    json: String,
    modifier: Modifier = Modifier,
    onCopied: (() -> Unit)? = null,
) {
    val spacing = MaterialTheme.spacing
    val muxColors = MaterialTheme.muxColors
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val headerLabel = stringResource(R.string.raw_json_payload)
    val copyLabel = stringResource(R.string.copy_json_payload)
    val shareLabel = stringResource(R.string.share_json_payload)
    val displayText = json.ifBlank { stringResource(R.string.none_placeholder) }
    val highlighted = remember(displayText) { highlightJson(displayText) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(muxColors.terminalBackground, MaterialTheme.shapes.medium)
            .padding(spacing.itemGap),
        verticalArrangement = Arrangement.spacedBy(spacing.compactPadding)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = headerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = muxColors.terminalMuted,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(headerLabel, displayText)))
                        onCopied?.invoke()
                    }
                },
                modifier = Modifier
                    .size(32.dp)
                    .semantics { contentDescription = copyLabel }
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = muxColors.terminalMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            IconButton(
                onClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, displayText)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, shareLabel))
                },
                modifier = Modifier
                    .size(32.dp)
                    .semantics { contentDescription = shareLabel }
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = null,
                    tint = muxColors.terminalMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = highlighted,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = muxColors.terminalText,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---------------------------------------------------------------------------
// JSON syntax palette (always rendered on the always-dark terminal surface).
//
// The Material role colors cannot be used here: `surfaceContainer*` stays dark in
// both themes while `onSurface` flips to near-black in light mode, so these tokens
// are deliberately theme-independent literals tuned for the #14181A console.
// ---------------------------------------------------------------------------

/** Soft sky-blue: object keys read as structure, not as payload content. */
private val JsonKeyColor = Color(0xFF7FD1F0)

/** Soft peach-green: string literals carry the actual data. */
private val JsonStringColor = Color(0xFFA8D98A)

/** Warm amber: numbers, booleans and null stand out as literals. */
private val JsonLiteralColor = Color(0xFFE8B96A)

/** Muted gray: brackets, braces, colons and commas recede. */
private val JsonPunctuationColor = Color(0xFF7A8487)

/**
 * Tokenizes a JSON string into a single [AnnotatedString].
 *
 * Deliberately a light-weight lexer rather than a full parser — payloads are
 * already valid JSON (or a `toString()` fallback), and this avoids allocating a
 * JsonElement tree on every recomposition.
 */
private fun highlightJson(json: String): AnnotatedString {
    val keyStyle = SpanStyle(color = JsonKeyColor, fontWeight = FontWeight.Medium)
    val stringStyle = SpanStyle(color = JsonStringColor)
    val literalStyle = SpanStyle(color = JsonLiteralColor)
    val punctuationStyle = SpanStyle(color = JsonPunctuationColor)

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
