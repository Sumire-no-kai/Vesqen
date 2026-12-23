package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing

/**
 * The body of a [PaperDialog] that scrolls when it does not fit (#416 L-4). While text lies past an
 * edge, that edge shows a 1 dp hairline and a short fade, so a body cut at the end of a paragraph no
 * longer looks complete; see [scrollEdgeFade].
 */
@Composable
internal fun ScrollableDialogBody(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    // The fade draws through an offscreen layer, which cuts off whatever lies outside it. The layer
    // reaches into the dialog's margin by as much as a DialogBodyTextButton hangs there, so that
    // button's press state stays whole; the content and the hairline keep their places.
    val bleed = textButtonInset()
    Column(
        modifier = modifier
            .horizontalBleed(bleed)
            .scrollEdgeFade(scroll, Orientation.Vertical, length = VesqenSpacing.md, hairline = true, hairlineInset = bleed)
            .verticalScroll(scroll)
            .padding(horizontal = bleed),
        verticalArrangement = verticalArrangement,
        content = content,
    )
}

/**
 * A text button in a [ScrollableDialogBody] whose content, not its edge, lines up with the start of
 * the body, like the field above it (#416 L-6). It hangs its start padding into the dialog's margin,
 * on the right in a right-to-left layout, and keeps its 48 dp target and its whole press state. The
 * offset wraps [modifier], so a test tag there reports where the button is drawn.
 */
@Composable
internal fun DialogBodyTextButton(
    onClick: () -> Unit,
    colors: ButtonColors,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = onClick,
        colors = colors,
        modifier = Modifier.hangTextButton().heightIn(min = 48.dp).then(modifier),
        content = content,
    )
}

/**
 * Moves a text button out by its start padding, so its text, not its edge, stands under the text above it.
 * Its touch target keeps its size. Before any test tag that should report where the button is drawn.
 */
@Composable
internal fun Modifier.hangTextButton(): Modifier = offset(x = -textButtonInset())

/** A text button's start padding: how far one hangs out with [hangTextButton]. */
@Composable
internal fun textButtonInset(): Dp =
    ButtonDefaults.TextButtonContentPadding.calculateStartPadding(LocalLayoutDirection.current)

/**
 * Lays the content out [bleed] wider than the space given on each side, centred on that space. A container
 * that clips needs it, with as much padding inside, or it cuts the press state and the target of a button
 * hung out with [hangTextButton].
 */
internal fun Modifier.horizontalBleed(bleed: Dp): Modifier = layout { measurable, constraints ->
    val extra = bleed.roundToPx() * 2
    val placeable = measurable.measure(constraints.offset(horizontal = extra))
    layout(placeable.width - extra, placeable.height) { placeable.place(-extra / 2, 0) }
}
