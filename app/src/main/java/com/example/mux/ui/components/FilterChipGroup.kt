package com.example.mux.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.example.mux.R
import com.example.mux.ui.theme.MuxTheme
import com.example.mux.ui.theme.spacing

/**
 * Single-choice filter chips for a small, bounded option set. Uses a wrapping
 * [FlowRow] (no lazy virtualization needed) so options never overflow narrow
 * screens or large font scales. Each chip is one merged semantic node with its
 * label, selected state and activation action provided by Material 3.
 */
@Composable
fun <T> FilterChipGroup(
    options: List<T>,
    selectedOption: T,
    onOptionSelected: (T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.compactPadding),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.microGap)
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == selectedOption,
                onClick = { onOptionSelected(option) },
                label = { Text(labelProvider(option)) }
            )
        }
    }
}

private enum class PreviewFilter { ALL, SUCCESS, FAILED }

@Preview(name = "Compact large font", showBackground = true, widthDp = 360, fontScale = 1.5f)
@Preview(name = "Narrow row large font", showBackground = true, widthDp = 240, fontScale = 1.5f)
@Preview(name = "Normal", showBackground = true, widthDp = 420)
@Composable
private fun FilterChipGroupPreview() {
    MuxTheme(dynamicColor = false) {
        val allLabel = stringResource(R.string.filter_all)
        val successLabel = stringResource(R.string.filter_success)
        val failedLabel = stringResource(R.string.filter_failed)
        FilterChipGroup(
            options = PreviewFilter.entries,
            selectedOption = PreviewFilter.SUCCESS,
            onOptionSelected = {},
            labelProvider = {
                when (it) {
                    PreviewFilter.ALL -> allLabel
                    PreviewFilter.SUCCESS -> successLabel
                    PreviewFilter.FAILED -> failedLabel
                }
            },
            modifier = Modifier.padding(MaterialTheme.spacing.screenMargin)
        )
    }
}