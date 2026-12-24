package io.github.sumirenokai.vesqen.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.ui.theme.VesqenIcons
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing

/**
 * The first row of a sheet: its title, in the one size sheets use, and the close button. The title starts
 * and the close icon ends on the page margins; only the button's 48 dp target reaches past them.
 */
@Composable
internal fun SheetHeading(title: String, onClose: () -> Unit, modifier: Modifier = Modifier, closeTag: String = "vesqen.sheet.close") {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = VesqenSpacing.lg, end = SheetCloseEnd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        SheetCloseButton(onClose, Modifier.testTag(closeTag))
    }
}

@Composable
internal fun SheetCloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClose, modifier = modifier.size(48.dp)) {
        Icon(VesqenIcons.Close, stringResource(R.string.close))
    }
}

/** What a sheet leaves beside its close button, so the 24 dp icon in the 48 dp button ends on the page margin. */
internal val SheetCloseEnd = VesqenSpacing.sm
