package dev.omnikit.feature.watermark.engine

data class StampPlacement(
    val centerX: Float,
    val centerY: Float,
)

object WatermarkLayoutMath {
    const val MIN_REPEAT = 1
    const val MAX_REPEAT = 8
    const val MIN_FONT_PERCENT = 2f
    const val MAX_FONT_PERCENT = 18f
    const val MIN_OPACITY = 10
    const val MAX_OPACITY = 100

    fun computePlacements(
        width: Float,
        height: Float,
        spec: WatermarkSpec,
    ): List<StampPlacement> {
        if (width <= 0f || height <= 0f) return emptyList()
        if (spec.mode == WatermarkMode.SINGLE) {
            return listOf(
                StampPlacement(
                    centerX = width * spec.anchor.xFraction,
                    centerY = height * spec.anchor.yFraction,
                ),
            )
        }

        val cols = spec.repeatColumns.coerceIn(MIN_REPEAT, MAX_REPEAT)
        val rows = spec.repeatRows.coerceIn(MIN_REPEAT, MAX_REPEAT)
        val stepX = width / cols.toFloat()
        val stepY = height / rows.toFloat()
        val placements = ArrayList<StampPlacement>(cols * rows)

        for (row in 0 until rows) {
            val y = stepY * (row + 0.5f)
            val rowOffset = if (spec.staggerRows && row % 2 == 1 && cols > 1) stepX * 0.5f else 0f
            for (col in 0 until cols) {
                val rawX = stepX * (col + 0.5f) + rowOffset
                val wrappedX = if (rawX > width) rawX - width else rawX
                placements.add(StampPlacement(centerX = wrappedX, centerY = y))
            }
        }
        return placements
    }

    fun computeFontSizePx(
        width: Float,
        height: Float,
        fontSizePercent: Float,
    ): Float {
        val base = minOf(width, height).coerceAtLeast(1f)
        val pct = fontSizePercent.coerceIn(MIN_FONT_PERCENT, MAX_FONT_PERCENT)
        return (base * (pct / 100f)).coerceAtLeast(12f)
    }

    fun normalizeAngle(degrees: Float): Float = degrees.coerceIn(-180f, 180f)

    fun outlineColorFor(textColorArgb: Long): Long {
        val r = ((textColorArgb shr 16) and 0xFF).toInt()
        val g = ((textColorArgb shr 8) and 0xFF).toInt()
        val b = (textColorArgb and 0xFF).toInt()
        val luminance = (0.299 * r) + (0.587 * g) + (0.114 * b)
        return if (luminance >= 140.0) 0xFF141519L else 0xFFF8FAFCL
    }
}
