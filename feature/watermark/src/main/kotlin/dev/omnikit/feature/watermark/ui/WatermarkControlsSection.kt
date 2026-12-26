package dev.omnikit.feature.watermark.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.OmniMetricPill
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.feature.watermark.engine.WatermarkAnchor
import dev.omnikit.feature.watermark.engine.WatermarkMode
import dev.omnikit.feature.watermark.engine.WatermarkPreset
import dev.omnikit.feature.watermark.engine.WatermarkSpec
import kotlin.math.roundToInt

private val WatermarkPalette =
    listOf(
        0xFFFFFFFFL,
        0xFF141519L,
        0xFFEF4444L,
        0xFF3B82F6L,
        0xFFF59E0BL,
    )

private val AngleSnapPresets = listOf(-45f, -30f, 0f, 30f, 45f)

@Composable
internal fun WatermarkTextCard(
    spec: WatermarkSpec,
    onAction: (WatermarkAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Presets")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            WatermarkPreset.entries.forEach { preset ->
                FilterChip(
                    selected = false,
                    onClick = { onAction(WatermarkAction.ApplyPreset(preset)) },
                    label = { Text(preset.label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))
        OutlinedTextField(
            value = spec.text,
            onValueChange = { onAction(WatermarkAction.SetText(it)) },
            label = { Text("Watermark text (multi-line supported)") },
            minLines = 2,
            maxLines = 2,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun WatermarkLayoutCard(
    spec: WatermarkSpec,
    onAction: (WatermarkAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Layout and repeat")
        Spacer(modifier = Modifier.height(spacing.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            WatermarkMode.entries.forEach { mode ->
                FilterChip(
                    selected = spec.mode == mode,
                    onClick = { onAction(WatermarkAction.SetMode(mode)) },
                    label = { Text(mode.label) },
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))
        SliderRow(
            label = "Angle",
            valueLabel = "${spec.angleDegrees.roundToInt()}°",
            value = spec.angleDegrees,
            range = -180f..180f,
            onValueChange = { onAction(WatermarkAction.SetAngle(it)) },
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            AngleSnapPresets.forEach { deg ->
                FilterChip(
                    selected = spec.angleDegrees.roundToInt() == deg.toInt(),
                    onClick = { onAction(WatermarkAction.SetAngle(deg)) },
                    label = { Text("${deg.toInt()}°") },
                )
            }
        }

        if (spec.mode == WatermarkMode.TILED) {
            Spacer(modifier = Modifier.height(spacing.sm))
            SliderRow(
                label = "Columns",
                valueLabel = "${spec.repeatColumns}×",
                value = spec.repeatColumns.toFloat(),
                range = 1f..8f,
                steps = 6,
                onValueChange = { onAction(WatermarkAction.SetRepeatColumns(it.roundToInt())) },
            )
            SliderRow(
                label = "Rows",
                valueLabel = "${spec.repeatRows}×",
                value = spec.repeatRows.toFloat(),
                range = 1f..8f,
                steps = 6,
                onValueChange = { onAction(WatermarkAction.SetRepeatRows(it.roundToInt())) },
            )
            ToggleRow(
                label = "Stagger alternating rows",
                checked = spec.staggerRows,
                onCheckedChange = { onAction(WatermarkAction.SetStaggerRows(it)) },
            )
        } else {
            Spacer(modifier = Modifier.height(spacing.sm))
            SectionLabel("Position")
            Spacer(modifier = Modifier.height(spacing.xs))
            AnchorGrid(
                selected = spec.anchor,
                onSelect = { onAction(WatermarkAction.SetAnchor(it)) },
            )
        }
    }
}

@Composable
internal fun WatermarkStyleCard(
    spec: WatermarkSpec,
    onAction: (WatermarkAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current
    OmniCard(modifier = Modifier.fillMaxWidth()) {
        SectionLabel("Style")
        Spacer(modifier = Modifier.height(spacing.sm))
        SliderRow(
            label = "Text size",
            valueLabel = "${spec.fontSizePercent.roundToInt()}%",
            value = spec.fontSizePercent,
            range = 2f..18f,
            onValueChange = { onAction(WatermarkAction.SetFontSizePercent(it)) },
        )
        SliderRow(
            label = "Opacity",
            valueLabel = "${spec.opacityPercent}%",
            value = spec.opacityPercent.toFloat(),
            range = 10f..100f,
            onValueChange = { onAction(WatermarkAction.SetOpacityPercent(it.roundToInt())) },
        )

        Spacer(modifier = Modifier.height(spacing.xs))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WatermarkPalette.forEach { argb ->
                val isSelected = argb == spec.colorArgb
                Box(
                    modifier =
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) colors.accentHighlight else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            ).clickable { onAction(WatermarkAction.SetColor(argb)) },
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.sm))
        ToggleRow(
            label = "Contrast outline",
            checked = spec.outlineEnabled,
            onCheckedChange = { onAction(WatermarkAction.SetOutlineEnabled(it)) },
        )
        ToggleRow(
            label = "Bold text",
            checked = spec.bold,
            onCheckedChange = { onAction(WatermarkAction.SetBold(it)) },
        )
    }
}

@Composable
private fun AnchorGrid(
    selected: WatermarkAnchor,
    onSelect: (WatermarkAnchor) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val rows = WatermarkAnchor.entries.chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                row.forEach { anchor ->
                    FilterChip(
                        selected = selected == anchor,
                        onClick = { onSelect(anchor) },
                        label = { Text(anchor.label) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            OmniMetricPill(text = valueLabel)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
        )
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
