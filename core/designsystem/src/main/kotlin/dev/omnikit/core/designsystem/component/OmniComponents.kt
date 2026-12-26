package dev.omnikit.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.omnikit.core.designsystem.format.formatFileSize
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.core.designsystem.theme.OmniKitTheme
import dev.omnikit.core.designsystem.theme.OmniPreviews

@Composable
fun OmniCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: Dp = LocalOmniSpacing.current.md,
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val hairline = LocalOmniColors.current.hairline
    val shape = RoundedCornerShape(cornerRadius)
    val border = BorderStroke(1.dp, hairline)

    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.985f else 1f,
            animationSpec = tween(durationMillis = 120),
            label = "cardScale",
        )
        Surface(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = modifier.graphicsLayer(scaleX = scale, scaleY = scale),
            shape = shape,
            color = containerColor,
            border = border,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = border,
        ) {
            Column(modifier = Modifier.padding(contentPadding), content = content)
        }
    }
}

/**
 * Signature monospaced status and metrics pill used consistently across screens.
 */
@Composable
fun OmniMetricPill(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
) {
    val colors = LocalOmniColors.current
    val horizontalPadding = 8.dp
    val dotDiameter = 6.dp
    val dotSpacing = 6.dp
    val startPadding =
        if (dotColor != null) {
            horizontalPadding + dotDiameter + dotSpacing
        } else {
            horizontalPadding
        }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceRaised,
        border = BorderStroke(1.dp, colors.hairline),
    ) {
        Row(
            modifier =
                Modifier
                    .drawBehind {
                        if (dotColor != null) {
                            val radius = dotDiameter.toPx() / 2f
                            drawCircle(
                                color = dotColor,
                                radius = radius,
                                center = Offset(horizontalPadding.toPx() + radius, size.height / 2f),
                            )
                        }
                    }.padding(
                        start = startPadding,
                        top = 4.dp,
                        end = horizontalPadding,
                        bottom = 4.dp,
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ToolPageSubtitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * Tactile Before / After byte comparison gauge with tabular numbers.
 */
@Composable
fun BeforeAfterSizeMeter(
    beforeBytes: Long,
    afterBytes: Long,
    modifier: Modifier = Modifier,
) {
    if (beforeBytes <= 0L || afterBytes <= 0L) return
    val colors = LocalOmniColors.current
    val spacing = LocalOmniSpacing.current
    val maxBytes = maxOf(beforeBytes, afterBytes).toFloat()
    val beforeFrac = (beforeBytes / maxBytes).coerceIn(0.08f, 1f)
    val afterFrac = (afterBytes / maxBytes).coerceIn(0.08f, 1f)
    val diffPct = (((beforeBytes - afterBytes).toDouble() / beforeBytes) * 100.0).toInt()
    val isSmaller = afterBytes <= beforeBytes
    val deltaText = if (diffPct >= 0) "-$diffPct%" else "+${-diffPct}%"

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Before and after", style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
            OmniMetricPill(
                text = deltaText,
                dotColor = if (isSmaller) colors.success else colors.warning,
            )
        }

        SizeMeterBarRow(
            label = "Before",
            sizeText = formatFileSize(beforeBytes),
            fraction = beforeFrac,
            barColor = colors.textMuted.copy(alpha = 0.45f),
        )
        SizeMeterBarRow(
            label = "After",
            sizeText = formatFileSize(afterBytes),
            fraction = afterFrac,
            barColor = if (isSmaller) colors.accentHighlight else colors.warning,
        )
    }
}

@Composable
private fun SizeMeterBarRow(
    label: String,
    sizeText: String,
    fraction: Float,
    barColor: Color,
) {
    val colors = LocalOmniColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(sizeText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
        }
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(colors.surfaceRaised),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor),
            )
        }
    }
}

@OmniPreviews
@Composable
private fun OmniComponentsPreview() {
    OmniKitTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SectionLabel("Components")
                ToolPageSubtitle("Tactile workbench cards, pills, and size gauges")
                OmniCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OmniMetricPill(text = "On-device", dotColor = LocalOmniColors.current.success)
                        OmniMetricPill(text = "EXIF stripped")
                    }
                }
                OmniCard(modifier = Modifier.fillMaxWidth()) {
                    BeforeAfterSizeMeter(beforeBytes = 4_200_000L, afterBytes = 1_150_000L)
                }
            }
        }
    }
}
