package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val CoverShadowOffset = 26.dp
private val CoverShadowBlur = 50.dp

/** Android turns a shadow layer's radius into this many standard deviations; the plan's blur is two of them. */
private const val SIGMA_PER_RADIUS = .57735f

/**
 * The shadow the cover in Now casts (B §4.3): 26 dp down, blurred over 50 dp. An elevation shadow cannot
 * draw it, since the system fades its colour and places it by a light of its own.
 *
 * It is left out under the cover, which would otherwise look darker while it fades in. Android draws a
 * shadow layer in hardware from API 28 on, so a cover that changes size needs no new bitmap.
 */
internal fun Modifier.coverShadow(color: Color, cornerRadius: Dp): Modifier = drawWithCache {
    val corner = CornerRadius(cornerRadius.toPx())
    val cover = Path().apply { addRoundRect(RoundRect(size.toRect(), corner)) }
    val paint = Paint().apply {
        this.color = Color.Transparent
        asFrameworkPaint().setShadowLayer(CoverShadowBlur.toPx() / 2 / SIGMA_PER_RADIUS, 0f, CoverShadowOffset.toPx(), color.toArgb())
    }
    onDrawBehind {
        clipPath(cover, ClipOp.Difference) {
            drawIntoCanvas { it.drawRoundRect(0f, 0f, size.width, size.height, corner.x, corner.y, paint) }
        }
    }
}
