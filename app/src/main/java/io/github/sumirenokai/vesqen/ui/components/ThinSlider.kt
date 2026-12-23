package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The height of a [ThinSliderThumb], for the slider that holds it: a 48 dp touch target. */
internal val ThinSliderHeight = 48.dp
private val Knob = 10.dp

/** The 10 dp knob of Now's progress, the DAC volume and the DSD gain. */
@Composable
internal fun ThinSliderThumb(color: Color) {
    // As tall as the slider, so the knob stays centred on the line.
    Box(Modifier.size(width = Knob, height = ThinSliderHeight), contentAlignment = Alignment.Center) {
        // Drawn, not a background with a shape: that adds an accessibility node, which takes the slider's name.
        Canvas(Modifier.size(Knob)) { drawCircle(color) }
    }
}

/**
 * The 2 dp line under a [ThinSliderThumb]. Material lays the track out between the knob's centres at both
 * ends, half a knob inside the slider; the line runs on to the slider's own ends, so it starts and stops
 * where the text around it does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThinSliderTrack(state: SliderState, played: Color) {
    val rail = MaterialTheme.colorScheme.onSurface.copy(alpha = .16f)
    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
        val range = state.valueRange
        val fraction = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val beyond = Knob.toPx() / 2
        val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        val origin = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
        fun at(distance: Float) = Offset(origin + direction * distance, size.height / 2f)
        drawLine(rail, at(-beyond), at(size.width + beyond), size.height)
        if (fraction > 0f) drawLine(played, at(-beyond), at(size.width * fraction), size.height)
    }
}
