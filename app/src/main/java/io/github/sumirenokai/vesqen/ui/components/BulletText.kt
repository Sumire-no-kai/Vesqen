package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing

/** Centers a mark on the first line of the [style] text beside it, however large the text and however often it wraps. */
@Composable
internal fun FirstLineBox(style: TextStyle, content: @Composable () -> Unit) {
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Box(Modifier.heightIn(min = lineHeight), contentAlignment = Alignment.Center) { content() }
}

/**
 * One item of a list in running text. Its 4 dp dot is drawn: "·" and "•" take their size and height from
 * the font, and stood above or below the line depending on the language.
 */
@Composable
internal fun BulletText(text: AnnotatedString, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.sm)) {
        FirstLineBox(style) { Box(Modifier.size(4.dp).background(LocalContentColor.current, CircleShape)) }
        Text(text, style = style)
    }
}
