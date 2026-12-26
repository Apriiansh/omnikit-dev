package dev.omnikit.feature.image.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Flip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import dev.omnikit.core.designsystem.component.OmniCard
import dev.omnikit.core.designsystem.component.SectionLabel
import dev.omnikit.core.designsystem.theme.LocalOmniColors
import dev.omnikit.core.designsystem.theme.LocalOmniSpacing
import dev.omnikit.core.designsystem.theme.OmniKitTheme
import dev.omnikit.core.designsystem.theme.OmniPreviews
import dev.omnikit.feature.image.engine.AspectRatioPreset
import dev.omnikit.feature.image.engine.BackgroundFill
import dev.omnikit.feature.image.engine.BoxAnnotation
import dev.omnikit.feature.image.engine.DrawStroke
import dev.omnikit.feature.image.engine.EditToolMode
import dev.omnikit.feature.image.engine.ImageEditSpec
import dev.omnikit.feature.image.engine.NormalizedPoint
import kotlin.math.abs

private val DrawPalette =
    listOf(
        0xFFEF4444L,
        0xFFF59E0BL,
        0xFF3B82F6L,
        0xFFF8FAFCL,
        0xFF141519L,
    )

@Composable
internal fun ImageEditorSection(
    edit: ImageEditSpec,
    editor: EditorUiState,
    onAction: (ImageEditAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val colors = LocalOmniColors.current

    OmniCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("Edit before export")
            if (edit.hasEdits) {
                TextButton(onClick = { onAction(ImageEditAction.ResetEdits) }) {
                    Text("Reset")
                }
            }
        }

        if (editor.isRenderingPreview) {
            LinearProgressIndicator(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
            )
        }

        editor.previewBitmap?.let { bitmap ->
            Spacer(modifier = Modifier.height(spacing.xs))
            ImageEditCanvas(
                bitmap = bitmap,
                edit = edit,
                editor = editor,
                onAction = onAction,
            )
        }

        editor.previewError?.let { error ->
            Spacer(modifier = Modifier.height(spacing.xs))
            Text(text = error, style = MaterialTheme.typography.bodySmall, color = colors.error)
        }

        if (editor.toolMode != EditToolMode.NONE) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Drag on the image to ${editor.toolMode.label.lowercase()}. Tap View to scroll.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )
        }

        Spacer(modifier = Modifier.height(spacing.sm))
        AnnotateControlsRow(edit = edit, editor = editor, onAction = onAction)

        if (editor.toolMode == EditToolMode.DRAW) {
            Spacer(modifier = Modifier.height(spacing.xs))
            DrawColorRow(
                selectedArgb = editor.drawColorArgb,
                onSelect = { onAction(ImageEditAction.SetDrawColor(it)) },
            )
        }

        Spacer(modifier = Modifier.height(spacing.sm))
        SectionLabel("Crop and transform")
        Spacer(modifier = Modifier.height(spacing.xs))
        TransformAndAspectRow(edit = edit, onAction = onAction)

        Spacer(modifier = Modifier.height(spacing.sm))
        SectionLabel("Background")
        Spacer(modifier = Modifier.height(spacing.xs))
        BackgroundFillRow(
            selected = edit.backgroundFill,
            onSelect = { onAction(ImageEditAction.SetBackgroundFill(it)) },
        )
    }
}

@Composable
private fun ImageEditCanvas(
    bitmap: Bitmap,
    edit: ImageEditSpec,
    editor: EditorUiState,
    onAction: (ImageEditAction) -> Unit,
) {
    val aspect = (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceIn(0.25f, 4f)
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }
    val activeStroke = remember { mutableStateListOf<NormalizedPoint>() }

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp, max = 340.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)
                    .pointerInput(editor.toolMode, editor.drawColorArgb) {
                        if (editor.toolMode == EditToolMode.NONE) return@pointerInput
                        detectDragGestures(
                            onDragStart = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                if (editor.toolMode == EditToolMode.DRAW) {
                                    activeStroke.clear()
                                    activeStroke.add(
                                        NormalizedPoint(
                                            (offset.x / w).coerceIn(0f, 1f),
                                            (offset.y / h).coerceIn(0f, 1f),
                                        ),
                                    )
                                } else {
                                    dragStart = offset
                                    dragEnd = offset
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val pos = change.position
                                if (editor.toolMode == EditToolMode.DRAW) {
                                    activeStroke.add(
                                        NormalizedPoint(
                                            (pos.x / w).coerceIn(0f, 1f),
                                            (pos.y / h).coerceIn(0f, 1f),
                                        ),
                                    )
                                } else {
                                    dragEnd = pos
                                }
                            },
                            onDragEnd = {
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                if (editor.toolMode == EditToolMode.DRAW) {
                                    if (activeStroke.isNotEmpty()) {
                                        onAction(
                                            ImageEditAction.AddStroke(
                                                DrawStroke(
                                                    points = activeStroke.toList(),
                                                    colorArgb = editor.drawColorArgb,
                                                ),
                                            ),
                                        )
                                    }
                                    activeStroke.clear()
                                } else {
                                    val start = dragStart
                                    val end = dragEnd
                                    if (start != null && end != null) {
                                        val left = (minOf(start.x, end.x) / w).coerceIn(0f, 1f)
                                        val top = (minOf(start.y, end.y) / h).coerceIn(0f, 1f)
                                        val right = (maxOf(start.x, end.x) / w).coerceIn(0f, 1f)
                                        val bottom = (maxOf(start.y, end.y) / h).coerceIn(0f, 1f)
                                        if (abs(right - left) > 0.015f && abs(bottom - top) > 0.015f) {
                                            onAction(
                                                ImageEditAction.AddBox(
                                                    BoxAnnotation(
                                                        left = left,
                                                        top = top,
                                                        right = right,
                                                        bottom = bottom,
                                                        isBlur = editor.toolMode == EditToolMode.BLUR_BOX,
                                                    ),
                                                ),
                                            )
                                        }
                                    }
                                    dragStart = null
                                    dragEnd = null
                                }
                            },
                            onDragCancel = {
                                activeStroke.clear()
                                dragStart = null
                                dragEnd = null
                            },
                        )
                    },
        ) {
            if (edit.backgroundFill == BackgroundFill.TRANSPARENT) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCheckerboard()
                }
            }

            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Edited preview",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                edit.boxes.forEach { box -> drawAnnotationBox(box) }
                edit.strokes.forEach { stroke -> drawFreehandStroke(stroke) }

                val start = dragStart
                val end = dragEnd
                if (start != null && end != null) {
                    val tempBox =
                        BoxAnnotation(
                            left = (minOf(start.x, end.x) / size.width).coerceIn(0f, 1f),
                            top = (minOf(start.y, end.y) / size.height).coerceIn(0f, 1f),
                            right = (maxOf(start.x, end.x) / size.width).coerceIn(0f, 1f),
                            bottom = (maxOf(start.y, end.y) / size.height).coerceIn(0f, 1f),
                            isBlur = editor.toolMode == EditToolMode.BLUR_BOX,
                        )
                    drawAnnotationBox(tempBox)
                }

                if (activeStroke.isNotEmpty()) {
                    drawFreehandStroke(
                        DrawStroke(
                            points = activeStroke.toList(),
                            colorArgb = editor.drawColorArgb,
                        ),
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawCheckerboard() {
    val cell = 12.dp.toPx()
    val light = Color(0xFF2B2E35)
    val dark = Color(0xFF1C1E23)
    var y = 0f
    var row = 0
    while (y < size.height) {
        var x = 0f
        var col = row % 2
        while (x < size.width) {
            drawRect(
                color = if (col % 2 == 0) light else dark,
                topLeft = Offset(x, y),
                size = Size(cell, cell),
            )
            x += cell
            col++
        }
        y += cell
        row++
    }
}

private fun DrawScope.drawAnnotationBox(box: BoxAnnotation) {
    val left = minOf(box.left, box.right) * size.width
    val top = minOf(box.top, box.bottom) * size.height
    val width = (maxOf(box.left, box.right) - minOf(box.left, box.right)) * size.width
    val height = (maxOf(box.top, box.bottom) - minOf(box.top, box.bottom)) * size.height
    if (width <= 1f || height <= 1f) return

    if (box.isBlur) {
        drawRect(
            color = Color(0xCC262A33),
            topLeft = Offset(left, top),
            size = Size(width, height),
        )
        drawRect(
            color = Color(0xFF8EA8C3),
            topLeft = Offset(left, top),
            size = Size(width, height),
            style = Stroke(width = 1.5.dp.toPx()),
        )
    } else {
        drawRect(
            color = Color(0xFF141519),
            topLeft = Offset(left, top),
            size = Size(width, height),
        )
    }
}

private fun DrawScope.drawFreehandStroke(stroke: DrawStroke) {
    if (stroke.points.isEmpty()) return
    val minDim = minOf(size.width, size.height)
    val widthPx = (stroke.widthFraction * minDim).coerceAtLeast(4f)
    val color = Color(stroke.colorArgb)
    if (stroke.points.size == 1) {
        val pt = stroke.points.first()
        drawCircle(
            color = color,
            radius = widthPx / 2f,
            center = Offset(pt.x * size.width, pt.y * size.height),
        )
        return
    }
    val path = Path()
    val first = stroke.points.first()
    path.moveTo(first.x * size.width, first.y * size.height)
    stroke.points.drop(1).forEach { pt ->
        path.lineTo(pt.x * size.width, pt.y * size.height)
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

@Composable
private fun AnnotateControlsRow(
    edit: ImageEditSpec,
    editor: EditorUiState,
    onAction: (ImageEditAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    val hasAnnotations = edit.boxes.isNotEmpty() || edit.strokes.isNotEmpty()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier =
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            EditToolMode.entries.forEach { mode ->
                FilterChip(
                    selected = editor.toolMode == mode,
                    onClick = { onAction(ImageEditAction.SetToolMode(mode)) },
                    label = { Text(mode.label) },
                )
            }
        }
        if (hasAnnotations) {
            Row {
                IconButton(onClick = { onAction(ImageEditAction.UndoAnnotation) }) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo")
                }
                IconButton(onClick = { onAction(ImageEditAction.ClearAnnotations) }) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = "Clear annotations")
                }
            }
        }
    }
}

@Composable
private fun DrawColorRow(
    selectedArgb: Long,
    onSelect: (Long) -> Unit,
) {
    val colors = LocalOmniColors.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrawPalette.forEach { argb ->
            val isSelected = argb == selectedArgb
            Box(
                modifier =
                    Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) colors.accentHighlight else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        ).clickable { onSelect(argb) },
            )
        }
    }
}

@Composable
private fun TransformAndAspectRow(
    edit: ImageEditSpec,
    onAction: (ImageEditAction) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = edit.rotationDegrees % 360 != 0,
            onClick = { onAction(ImageEditAction.Rotate90) },
            leadingIcon = {
                Icon(
                    Icons.AutoMirrored.Outlined.RotateRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text(if (edit.rotationDegrees == 0) "Rotate" else "${edit.rotationDegrees}°") },
        )
        FilterChip(
            selected = edit.flipHorizontal,
            onClick = { onAction(ImageEditAction.ToggleFlipHorizontal) },
            leadingIcon = {
                Icon(
                    Icons.Outlined.Flip,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            },
            label = { Text("Flip") },
        )
        AspectRatioPreset.entries.forEach { preset ->
            FilterChip(
                selected = edit.aspectRatio == preset,
                onClick = { onAction(ImageEditAction.SetAspectRatio(preset)) },
                label = { Text(preset.label) },
            )
        }
    }
}

@Composable
private fun BackgroundFillRow(
    selected: BackgroundFill,
    onSelect: (BackgroundFill) -> Unit,
) {
    val spacing = LocalOmniSpacing.current
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        BackgroundFill.entries.forEach { fill ->
            FilterChip(
                selected = selected == fill,
                onClick = { onSelect(fill) },
                label = { Text(fill.label) },
            )
        }
    }
}

@OmniPreviews
@Composable
private fun ImageEditorSectionPreview() {
    val sampleBitmap =
        remember {
            Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).apply {
                eraseColor(0xFF334155.toInt())
            }
        }
    OmniKitTheme {
        Surface(color = MaterialTheme.colorScheme.background) {
            Box(modifier = Modifier.padding(16.dp)) {
                ImageEditorSection(
                    edit =
                        ImageEditSpec(
                            aspectRatio = AspectRatioPreset.PORTRAIT_3_4,
                            backgroundFill = BackgroundFill.BLUE,
                            boxes =
                                listOf(
                                    BoxAnnotation(0.15f, 0.2f, 0.45f, 0.4f, isBlur = true),
                                    BoxAnnotation(0.55f, 0.6f, 0.85f, 0.78f, isBlur = false),
                                ),
                        ),
                    editor =
                        EditorUiState(
                            toolMode = EditToolMode.DRAW,
                            previewBitmap = sampleBitmap,
                        ),
                    onAction = {},
                )
            }
        }
    }
}
