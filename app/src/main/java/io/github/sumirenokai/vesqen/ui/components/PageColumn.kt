package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The widest a page's content grows, its margins included; a wider window leaves the rest beside it. */
internal object PageWidth {
    /** Songs and the other lists of the Library: the end of a row still reads with its title. */
    val list = 840.dp

    /** Settings and other pages of cards. */
    val cards = 720.dp

    /** Pages of running text: a 520 dp line, about 65 Latin characters, between two page margins. */
    val text = 568.dp
}

/** The content's column: centred and at most [max] wide, inside whatever width the page has. */
internal fun Modifier.pageColumn(max: Dp): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = max).fillMaxWidth()
