package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.LicenseAccess
import io.github.sumirenokai.vesqen.premium.LicenseResult
import io.github.sumirenokai.vesqen.premium.LicenseState
import io.github.sumirenokai.vesqen.premium.PremiumAccess
import io.github.sumirenokai.vesqen.premium.PremiumState
import io.github.sumirenokai.vesqen.ui.components.PaperCard
import io.github.sumirenokai.vesqen.ui.components.ScrollableDialogBody
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing

/**
 * #119: what is free, what Pro features include, and where the trial stands. Purchase and
 * activation entries join this page with the channel work (#120, #46).
 */
@Composable
fun PremiumScreen(
    premiumAccess: PremiumAccess,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    licenseAccess: LicenseAccess? = null,
) {
    // Days left move with the date, so read the clock again whenever the page opens. A new
    // activation counts at once: Settings, kept under this page (#50), shows the same state.
    AutoBindAfterActivation(licenseAccess)
    val activation = licenseAccess?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(premiumAccess, activation) { premiumAccess.refresh() }
    val state by premiumAccess.state.collectAsStateWithLifecycle()
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("vesqen.premium"),
            contentPadding = PaddingValues(bottom = VesqenSpacing.xl),
        ) {
            item { SettingsDetailHeader(stringResource(R.string.settings_premium), "vesqen.premium.back", onBack) }
            item {
                Column(
                    modifier = Modifier.padding(horizontal = VesqenSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
                ) {
                    Text(
                        text = premiumStatusSentence(state),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.testTag("vesqen.premium.status"),
                    )
                    PremiumNote(stringResource(R.string.premium_free_features))
                    PremiumNote(stringResource(R.string.premium_paid_features))
                    PremiumNote(
                        stringResource(
                            if (state == PremiumState.NotCharging) R.string.premium_terms_not_charging else R.string.premium_terms,
                        ),
                    )
                }
            }
            if (licenseAccess != null && (licenseAccess.canRedeem || activation is LicenseState.Active ||
                    activation == LicenseState.Revoked || activation == LicenseState.OtherInstallation)
            ) item { ActivationSection(licenseAccess) }
        }
    }
}

/** The short value beside "Pro features" in Settings. */
@Composable
internal fun premiumSettingsValue(state: PremiumState): String = when (state) {
    PremiumState.NotCharging -> stringResource(R.string.settings_premium_not_charging)
    PremiumState.TrialNotStarted -> stringResource(R.string.settings_premium_not_started)
    is PremiumState.Trial -> pluralStringResource(R.plurals.settings_premium_days_left, state.daysLeft, state.daysLeft)
    PremiumState.TrialEnded -> stringResource(R.string.settings_premium_trial_ended)
    PremiumState.Unlocked -> stringResource(R.string.settings_premium_unlocked)
}

@Composable
private fun premiumStatusSentence(state: PremiumState): String = when (state) {
    PremiumState.NotCharging -> stringResource(R.string.premium_status_not_charging)
    PremiumState.TrialNotStarted -> stringResource(R.string.premium_status_not_started)
    is PremiumState.Trial -> pluralStringResource(R.plurals.premium_status_days_left, state.daysLeft, state.daysLeft)
    PremiumState.TrialEnded -> stringResource(R.string.premium_status_trial_ended)
    PremiumState.Unlocked -> stringResource(R.string.premium_status_unlocked)
}

/** Shown once, the first time strict USB output is turned on (#119). */
@Composable
internal fun StrictOutputIntroductionDialog(
    notCharging: Boolean,
    onDismiss: () -> Unit,
    onOpenPremium: () -> Unit,
) {
    AlertDialog(
        modifier = Modifier.testTag("vesqen.premium.strict-intro"),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.premium_strict_intro_title)) },
        text = {
            ScrollableDialogBody {
                Text(
                    stringResource(
                        if (notCharging) R.string.premium_strict_intro_body_not_charging else R.string.premium_strict_intro_body,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.premium.strict-intro.ok"),
            ) { Text(stringResource(R.string.premium_strict_intro_ok)) }
        },
        dismissButton = {
            TextButton(
                onClick = onOpenPremium,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.premium.strict-intro.open"),
            ) { Text(stringResource(R.string.premium_open)) }
        },
    )
}

/** #120: the GitHub build's activation code, kept visible so it can be copied for a new phone. */
@Composable
private fun ActivationSection(licenseAccess: LicenseAccess) {
    val activation by licenseAccess.state.collectAsStateWithLifecycle()
    val result by licenseAccess.lastResult.collectAsStateWithLifecycle()
    // The state and result flows can reach this screen in different frames.
    val lastResult = result.takeUnless { it == LicenseResult.ACTIVATED && activation !is LicenseState.Active }
    val redeeming by licenseAccess.redeeming.collectAsStateWithLifecycle()
    val incoming by licenseAccess.linkInput.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(incoming) {
        incoming?.let {
            input = it.code
            submitted = null
            licenseAccess.clearLinkInput(it)
        }
    }
    LaunchedEffect(lastResult) {
        if (lastResult == LicenseResult.ACTIVATED && submitted == input) input = ""
    }
    Column(
        modifier = Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
    ) {
        Text(
            text = stringResource(R.string.premium_activation_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        val current = activation
        when (current) {
            is LicenseState.Active -> {
                if (current.code.isNotEmpty()) PaperCard {
                    SelectionContainer {
                        Text(
                            text = current.code,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .padding(VesqenSpacing.md)
                                .testTag("vesqen.premium.activation.code"),
                        )
                    }
                }
                if (current.code.isNotEmpty()) PremiumNote(stringResource(R.string.premium_activation_active))
                PremiumNote(pluralStringResource(R.plurals.premium_activation_remaining, current.remaining, current.remaining))
            }
            LicenseState.Revoked -> PremiumNote(stringResource(R.string.premium_activation_revoked))
            LicenseState.OtherInstallation -> PremiumNote(stringResource(R.string.premium_activation_other_installation))
            else -> Unit
        }
        if (licenseAccess.canRedeem && canEnterLicenseCode(current)) {
            PremiumNote(stringResource(R.string.premium_activation_connection))
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.premium_activation_hint)) },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Ascii,
                ),
                enabled = !redeeming,
                isError = lastResult == LicenseResult.MALFORMED || lastResult == LicenseResult.NOT_GENUINE,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vesqen.premium.activation.input"),
            )
            val submit = googleActivationSubmitter(licenseAccess)
            Button(
                onClick = {
                    submitted = input
                    submit(input)
                },
                enabled = input.isNotBlank() && !redeeming,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("vesqen.premium.activation.activate"),
            ) {
                Text(stringResource(if (current is LicenseState.Active) R.string.premium_activation_replace else R.string.premium_activate))
            }
            val status = if (redeeming) activationProgress(licenseAccess) else lastResult?.message()
            if (status != null) {
                val error = !redeeming && lastResult != LicenseResult.ACTIVATED
                Text(
                    text = stringResource(status),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag(if (error) "vesqen.premium.activation.error" else "vesqen.premium.activation.status"),
                )
            }
            GoogleAccountOptions(licenseAccess)
        }
    }
}

internal fun LicenseResult.message(): Int = when (this) {
    LicenseResult.ACTIVATED -> R.string.premium_status_unlocked
    LicenseResult.MALFORMED -> R.string.premium_activation_malformed
    LicenseResult.NOT_GENUINE -> R.string.premium_activation_not_genuine
    LicenseResult.REVOKED -> R.string.premium_activation_revoked
    LicenseResult.ACTIVATION_LIMIT -> R.string.premium_activation_limit
    LicenseResult.RATE_LIMITED -> R.string.premium_activation_rate_limited
    LicenseResult.SERVICE_PAUSED -> R.string.premium_activation_paused
    LicenseResult.SERVICE_UNAVAILABLE -> R.string.premium_activation_service_unavailable
    LicenseResult.NETWORK -> R.string.premium_activation_network
    LicenseResult.INVALID_RESPONSE -> R.string.premium_activation_invalid_response
    LicenseResult.LOCAL_FAILURE -> R.string.premium_activation_local_failure
}

@Composable
internal fun PremiumNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
