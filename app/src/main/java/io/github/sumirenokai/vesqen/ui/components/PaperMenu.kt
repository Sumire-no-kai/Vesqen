package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenRadii

/**
 * A menu in the paper style (#502): the raised paper and hairline of a [PaperCard] with the 12 dp
 * corners of a control. The hairline draws the edge in both themes, so the shadow can stay low.
 */
@Composable
internal fun PaperMenu(expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(VesqenRadii.control),
        containerColor = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, LocalVesqenColors.current.hairline),
        content = content,
    )
}

/**
 * One action or choice of a [PaperMenu]. [selected] is null for an action; the chosen one of several
 * orders or modes is semibold with a trailing check, so it never depends on colour.
 */
@Composable
internal fun PaperMenuItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean? = null,
    enabled: Boolean = true,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected == true) FontWeight.SemiBold else null,
            )
        },
        onClick = onClick,
        modifier = if (selected == null) modifier else modifier.semantics { this.selected = selected },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, Modifier.size(MenuIconSize)) } },
        trailingIcon = if (selected == true) {
            { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(MenuIconSize)) }
        } else {
            null
        },
        enabled = enabled,
    )
}

private val MenuIconSize = 20.dp
