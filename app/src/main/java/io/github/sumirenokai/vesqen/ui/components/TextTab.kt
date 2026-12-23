package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private const val DisabledTabAlpha = .38f

/**
 * B · Paper & Sound §5: a text tab, the selected one in ink over a 2 dp ink rule, the rest muted;
 * no pills or filled blocks. A row that scrolls sideways brings the selected tab into view itself,
 * with its margin (#416 L-7). A row may make the tab wider than its label to enlarge the touch
 * target; the label stays in the middle and the rule keeps the label's width (#498).
 */
@Composable
internal fun TextTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val alpha = if (enabled) 1f else DisabledTabAlpha
    val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
    Box(
        modifier = modifier
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .drawBehind {
                    if (selected) {
                        val rule = 2.dp.toPx()
                        drawRect(ink, topLeft = Offset(0f, size.height - rule), size = Size(size.width, rule))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = if (selected) ink else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                maxLines = 1,
            )
        }
    }
}
