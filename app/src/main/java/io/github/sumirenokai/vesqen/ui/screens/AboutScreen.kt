package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.support.supportDevelopmentUrl
import io.github.sumirenokai.vesqen.ui.components.PageWidth
import io.github.sumirenokai.vesqen.ui.components.PaperCard
import io.github.sumirenokai.vesqen.ui.components.PaperDivider
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing

/**
 * B · Paper & Sound About (#35): the mark and one plain sentence, the facts in one card, then
 * what stays on this phone. #39: nothing is backed up or moved to a new phone, so the page says so.
 * Both builds link to the website's feedback form (2026-12-18). The GitHub build also adds "Support
 * development" (Buy Me a Coffee); the Play build cannot.
 */
@Composable
fun AboutScreen(
    versionName: String,
    versionCode: Int,
    onOpenPrivacyPolicy: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // The row whose link found no browser, so the note appears under that row.
    var browserUnavailableRow by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(row: String, url: String) {
        browserUnavailableRow = if (openInBrowser(context, url)) null else row
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = PageWidth.cards)
                .fillMaxWidth()
                .testTag("vesqen.about"),
            contentPadding = PaddingValues(bottom = VesqenSpacing.xl),
        ) {
            item { SettingsDetailHeader(stringResource(R.string.settings_about), "vesqen.about.back", onBack) }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.xs, bottom = VesqenSpacing.md),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // The mark leaves a quarter of its size free on every side, which is all the space it needs here.
                    Image(
                        painter = painterResource(R.drawable.ic_brand_mark),
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                    )
                    Text(text = stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
                    Text(
                        text = stringResource(R.string.about_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = VesqenSpacing.xs),
                    )
                }
            }
            item {
                PaperCard(Modifier.padding(horizontal = VesqenSpacing.lg)) {
                    SettingsRow(
                        title = stringResource(R.string.about_version),
                        value = stringResource(R.string.about_version_value, versionName, versionCode),
                    )
                    PaperDivider()
                    SettingsRow(
                        title = stringResource(R.string.about_developer),
                        value = stringResource(R.string.about_developer_value),
                    )
                    PaperDivider()
                    SettingsRow(
                        title = stringResource(R.string.about_license),
                        value = stringResource(R.string.about_license_value),
                    )
                    PaperDivider()
                    val feedbackUrl = stringResource(R.string.feedback_url)
                    SettingsRow(
                        title = stringResource(R.string.about_feedback),
                        onClick = { open(FEEDBACK_ROW, feedbackUrl) },
                        modifier = Modifier.testTag("vesqen.about.feedback"),
                    )
                    if (browserUnavailableRow == FEEDBACK_ROW) BrowserUnavailableNote()
                    supportDevelopmentUrl?.let { url ->
                        PaperDivider()
                        SettingsRow(
                            title = stringResource(R.string.about_support),
                            value = stringResource(R.string.about_support_value),
                            onClick = { open(SUPPORT_ROW, url) },
                            modifier = Modifier.testTag("vesqen.about.support"),
                        )
                        if (browserUnavailableRow == SUPPORT_ROW) BrowserUnavailableNote()
                    }
                }
            }
            item {
                SettingsGroup(
                    title = stringResource(R.string.about_data_title),
                    modifier = Modifier.testTag("vesqen.about.data"),
                ) {
                    Text(
                        text = stringResource(R.string.about_data_body),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.md),
                    )
                    PaperDivider()
                    SettingsRow(
                        title = stringResource(R.string.privacy_policy_title),
                        onClick = onOpenPrivacyPolicy,
                        modifier = Modifier.testTag("vesqen.about.privacy"),
                    )
                }
            }
        }
    }
}

private const val FEEDBACK_ROW = "feedback"
private const val SUPPORT_ROW = "support"

@Composable
internal fun BrowserUnavailableNote() {
    Text(
        text = stringResource(R.string.privacy_policy_no_browser),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.xs),
    )
}
