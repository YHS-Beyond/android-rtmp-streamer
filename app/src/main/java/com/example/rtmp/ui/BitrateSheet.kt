package com.example.rtmp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.rtmp.R
import com.example.rtmp.util.formatBitrate

private enum class BitrateUnit(val factor: Int, @StringRes val labelRes: Int) {
    KBPS(1_000, R.string.bitrate_unit_kbps),
    MBPS(1_000_000, R.string.bitrate_unit_mbps),
}

private fun formatBitrateValue(bps: Int, unit: BitrateUnit): String =
    if (unit == BitrateUnit.MBPS) "%.1f".format(bps / 1_000_000f).removeSuffix(".0")
    else (bps / 1_000).toString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BitrateSheet(
    bitrate: Int,
    range: IntRange,
    recommended: Int,
    onBitrate: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var unit by remember { mutableStateOf(BitrateUnit.MBPS) }
    var text by remember { mutableStateOf(formatBitrateValue(bitrate, unit)) }
    var error by remember { mutableStateOf<String?>(null) }
    val numericError = stringResource(R.string.bitrate_invalid)
    val rangeError = stringResource(R.string.bitrate_clamped)

    LaunchedEffect(bitrate, unit) {
        val parsed = text.toFloatOrNull()?.let { (it * unit.factor).toInt() }
        if (parsed != bitrate) text = formatBitrateValue(bitrate, unit)
    }

    fun apply(value: String) {
        text = value
        val number = value.toFloatOrNull()
        if (number == null) {
            error = numericError
            return
        }
        val bps = (number * unit.factor).toInt()
        if (bps !in range) {
            error = rangeError
            onBitrate(bps.coerceIn(range.first, range.last))
        } else {
            error = null
            onBitrate(bps)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Text(stringResource(R.string.bitrate_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(
                    R.string.bitrate_range_hint,
                    formatBitrate(range.first.toLong()),
                    formatBitrate(range.last.toLong()),
                    formatBitrate(recommended.toLong()),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            value = text,
                            onValueChange = ::apply,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            stringResource(unit.labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                SingleChoiceSegmentedButtonRow {
                    listOf(BitrateUnit.KBPS, BitrateUnit.MBPS).forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = unit == option,
                            onClick = {
                                unit = option
                                text = formatBitrateValue(bitrate, option)
                                error = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) {
                            Text(
                                stringResource(option.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
            error?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) { Text(stringResource(R.string.action_done)) }
            Spacer(Modifier.height(16.dp))
        }
    }
}
