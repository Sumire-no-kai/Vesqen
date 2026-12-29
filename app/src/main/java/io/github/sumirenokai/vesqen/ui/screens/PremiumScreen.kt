package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.LicenseAccess
import io.github.sumirenokai.vesqen.premium.LicenseResult
import io.github.sumirenokai.vesqen.premium.LicenseState
import io.github.sumirenokai.vesqen.premium.PremiumAccess
import io.github.sumirenokai.vesqen.premium.PremiumState
import io.github.sumirenokai.vesqen.premium.purchaseHelpUrl
import io.github.sumirenokai.vesqen.premium.purchasePageUrl
import io.github.sumirenokai.vesqen.ui.components.PageWidth
import io.github.sumirenokai.vesqen.ui.components.PaperCard
import io.github.sumirenokai.vesqen.ui.components.PaperDialog
import io.github.sumirenokai.vesqen.ui.components.PaperDivider
import io.github.sumirenokai.vesqen.ui.components.ScrollableDialogBody
import io.github.sumirenokai.vesqen.ui.components.hangTextButton
import io.github.sumirenokai.vesqen.ui.theme.VesqenIcons
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import kotlinx.coroutines.flow.first

/**
 * #119: where the trial stands, what Pro features include, what is always free and, last, the terms
 * (#503). The GitHub build adds buying and restoring (#277, 2026-12-18): Buy opens the website, an
 * activation link asks for one confirmation at the top, and the activation code waits under Restore
 * purchase, or under Purchase once Pro features are unlocked.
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
    val activation = licenseAccess?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(premiumAccess, activation) { premiumAccess.refresh() }
    val state by premiumAccess.state.collectAsStateWithLifecycle()

    // A link's code waits here for the user's confirmation; redeeming it is the activation.
    var pendingLink by rememberSaveable { mutableStateOf<String?>(null) }
    // Where the last redemption on this page started, so its outcome shows there and nowhere else.
    var origin by rememberSaveable { mutableStateOf<RedeemOrigin?>(null) }
    val incoming = licenseAccess?.linkInput?.collectAsStateWithLifecycle()?.value
    val redeeming = licenseAccess?.redeeming?.collectAsStateWithLifecycle()?.value == true
    // The state and result flows can reach this screen in different frames.
    val result = licenseAccess?.lastResult?.collectAsStateWithLifecycle()?.value
        ?.takeUnless { it == LicenseResult.ACTIVATED && activation !is LicenseState.Active }
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    LaunchedEffect(incoming, redeeming) {
        // A link opened during a redemption waits for it to end: it would take the place of the code
        // being redeemed, and that redemption's success would then remove the new link (#536).
        if (incoming == null || redeeming) return@LaunchedEffect
        pendingLink = incoming.code
        // The card now holds another code. What was typed below keeps its own outcome.
        if (origin == RedeemOrigin.LINK) origin = null
        // The page may still be down at Restore purchase, which sent the user to the email; the card is at the top.
        // A code field left in focus would call the list back to itself when the keyboard resizes the page.
        focusManager.clearFocus()
        listState.requestScrollToItem(0)
        licenseAccess.clearLinkInput(incoming)
    }
    LaunchedEffect(result, origin) {
        if (result == LicenseResult.ACTIVATED && origin == RedeemOrigin.LINK) pendingLink = null
    }
    fun redeem(from: RedeemOrigin, code: String) {
        // One redemption runs at a time and keeps its place: a refused one must not move its outcome (#536).
        if (licenseAccess == null || licenseAccess.redeeming.value) return
        origin = from
        licenseAccess.redeem(code)
    }
    val linkResult = result.takeIf { origin == RedeemOrigin.LINK }
    val entryResult = result.takeIf { origin == RedeemOrigin.ENTRY }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = PageWidth.cards)
                .fillMaxWidth()
                .testTag("vesqen.premium"),
            state = listState,
            contentPadding = PaddingValues(bottom = VesqenSpacing.xl),
        ) {
            item { SettingsDetailHeader(stringResource(R.string.settings_premium), "vesqen.premium.back", onBack) }
            // Why Pro features are locked and nothing can be unlocked now; Vesqen reads the license again whenever it is opened.
            if (activation == LicenseState.Unavailable) item {
                LicenseNotice(stringResource(R.string.premium_activation_local_failure), "vesqen.premium.unreadable")
            }
            val link = pendingLink
            if (activation != null && link != null) item {
                LinkConfirmation(
                    code = link,
                    activation = activation,
                    busy = redeeming,
                    redeeming = redeeming && origin == RedeemOrigin.LINK,
                    result = linkResult,
                    onConfirm = { redeem(RedeemOrigin.LINK, link) },
                    onDismiss = { pendingLink = null },
                )
            }
            // Why the page is back to the trial, before anyone buys again. An open link asks for one thing, and
            // its card says why when the code is refused.
            if (activation == LicenseState.Revoked && link == null) item {
                LicenseNotice(stringResource(R.string.premium_activation_revoked), "vesqen.premium.revoked")
            }
            val awaitingLicense = state.awaits(activation)
            if (!awaitingLicense) item { PremiumStatusCard(state) }
            // The status card above already reads Unlocked where Pro features are sold, so only the
            // activations left, when one or none remain, are added; a free beta still says it here.
            if (linkResult == LicenseResult.ACTIVATED && activation is LicenseState.Active &&
                (state != PremiumState.Unlocked || activation.remaining <= 1)
            ) item {
                ActivationOutcome(
                    remaining = activation.remaining,
                    sayUnlocked = state != PremiumState.Unlocked,
                    modifier = Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.xs),
                )
            }
            // Nothing is sold that this build could not unlock (#533). Someone arriving with a purchase
            // link has bought already: one primary action, Confirm.
            val offersPurchase = licenseAccess?.canRedeem == true && state.forSale && !awaitingLicense && link == null
            if (offersPurchase) item { BuyEntry(canTryFirst = state != PremiumState.TrialEnded) }
            item {
                SettingsGroup(stringResource(R.string.premium_included_title), Modifier.testTag("vesqen.premium.included")) {
                    PremiumFeatureRow(stringResource(R.string.settings_strict_usb_output), stringResource(R.string.premium_strict_body))
                    PaperDivider()
                    PremiumFeatureRow(stringResource(R.string.premium_later_features), stringResource(R.string.premium_later_features_body))
                }
            }
            item {
                SettingsGroup(stringResource(R.string.premium_free_title), Modifier.testTag("vesqen.premium.free")) {
                    PremiumFeatureRow(stringResource(R.string.premium_free_features))
                }
            }
            // How the trial and the purchase work; with Pro features unlocked there is nothing left to say.
            if (state != PremiumState.Unlocked && !awaitingLicense) item {
                Text(
                    text = stringResource(
                        if (state == PremiumState.NotCharging) R.string.premium_terms_not_charging else R.string.premium_terms,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.md)
                        .testTag("vesqen.premium.terms"),
                )
            }
            // What happens after Buy, read before paying; it sits above Restore purchase, which takes
            // the same link and code from the purchase email.
            if (offersPurchase) item { PurchaseSteps() }
            if (licenseAccess != null && activation != null) {
                val onEntry: (String) -> Unit = { redeem(RedeemOrigin.ENTRY, it) }
                val entryRedeeming = redeeming && origin == RedeemOrigin.ENTRY
                // Keyed: cards come and go above, and an unkeyed item would lose the open field and its text.
                if (activation is LicenseState.Active) item(key = "manage") {
                    ManagePurchase(activation, licenseAccess.canRedeem, redeeming, entryRedeeming, entryResult, onEntry)
                } else if (licenseAccess.canRedeem || activation == LicenseState.OtherInstallation) item(key = "restore") {
                    RestorePurchase(activation, licenseAccess.canRedeem, redeeming, entryRedeeming, entryResult, onEntry)
                }
                // Without a way to redeem and without a purchase on this phone there is nothing to help with.
                val holdsPurchase = activation != LicenseState.None && activation != LicenseState.Checking
                if (licenseAccess.canRedeem || holdsPurchase) item { PurchaseHelp() }
            }
        }
    }
}

private enum class RedeemOrigin { LINK, ENTRY }

/** Buying is offered while the trial is the only way in: not in a free beta, not once unlocked. */
private val PremiumState.forSale: Boolean
    get() = this == PremiumState.TrialNotStarted || this is PremiumState.Trial || this == PremiumState.TrialEnded

/**
 * The trial says nothing to a buyer, so it is not shown until the phone's license has been read, nor
 * while a kept license cannot be read (#505).
 */
internal fun PremiumState.awaits(license: LicenseState?): Boolean =
    forSale && (license == LicenseState.Checking || license == LicenseState.Unavailable)

/** What is wrong with the license kept on this phone, at the top of the page. */
@Composable
private fun LicenseNotice(text: String, tag: String) {
    PaperCard(Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.md)) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(tag)
                .padding(VesqenSpacing.md),
        )
    }
}

/** #503: where the trial stands, in the words of the Settings row, and what that means now. */
@Composable
private fun PremiumStatusCard(state: PremiumState) {
    PaperCard(Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.md)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // An unlock from the link card changes this card; TalkBack reads the change.
                .semantics(mergeDescendants = true) {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                }
                .testTag("vesqen.premium.status")
                .padding(VesqenSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
        ) {
            Text(premiumSettingsValue(state), style = MaterialTheme.typography.headlineMedium)
            PremiumNote(premiumStatusSentence(state))
        }
    }
}

@Composable
private fun PremiumFeatureRow(title: String, description: String? = null) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm),
        contentAlignment = Alignment.CenterStart,
    ) { SettingsRowText(title, description) }
}

/** The short value beside "Pro features" in Settings, also the title of the page's status card. */
@Composable
internal fun premiumSettingsValue(state: PremiumState): String = when (state) {
    PremiumState.NotCharging -> stringResource(R.string.settings_premium_not_charging)
    PremiumState.TrialNotStarted -> stringResource(R.string.settings_premium_not_started)
    is PremiumState.Trial -> pluralStringResource(R.plurals.settings_premium_days_left, state.daysLeft, state.daysLeft)
    PremiumState.TrialEnded -> stringResource(R.string.settings_premium_trial_ended)
    PremiumState.Unlocked -> stringResource(R.string.settings_premium_unlocked)
}

@Composable
private fun premiumStatusSentence(state: PremiumState): String = stringResource(
    when (state) {
        PremiumState.NotCharging -> R.string.premium_status_not_charging
        PremiumState.TrialNotStarted -> R.string.premium_status_not_started
        is PremiumState.Trial -> R.string.premium_status_trial
        PremiumState.TrialEnded -> R.string.premium_status_trial_ended
        PremiumState.Unlocked -> R.string.premium_status_all_available
    },
)

/** Shown once, the first time strict USB output is turned on (#119). */
@Composable
internal fun StrictOutputIntroductionDialog(
    notCharging: Boolean,
    onDismiss: () -> Unit,
    onOpenPremium: () -> Unit,
) {
    PaperDialog(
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

/**
 * An activation link opens this card instead of redeeming at once: the confirmation is the
 * activation that the refund terms count (LICENSES.md). A phone already unlocked with the same
 * purchase has nothing to confirm. [busy] is any redemption, [redeeming] the one of this card.
 */
@Composable
private fun LinkConfirmation(
    code: String,
    activation: LicenseState,
    busy: Boolean,
    redeeming: Boolean,
    result: LicenseResult?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val active = activation as? LicenseState.Active
    PaperCard(Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.md).testTag("vesqen.premium.confirm")) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VesqenSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
        ) {
            if (active != null && sameCode(active.code, code)) {
                Text(
                    text = stringResource(R.string.premium_link_already),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag("vesqen.premium.confirm.already"),
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.hangTextButton().heightIn(min = 48.dp).testTag("vesqen.premium.confirm.done"),
                ) { Text(stringResource(R.string.premium_strict_intro_ok)) }
                return@Column
            }
            Text(
                text = stringResource(R.string.premium_link_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            PremiumNote(stringResource(if (active != null) R.string.premium_link_body_replace else R.string.premium_link_body))
            Button(
                onClick = onConfirm,
                enabled = !busy && canEnterLicenseCode(activation),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vesqen.premium.confirm.unlock"),
            ) { Text(stringResource(R.string.premium_link_confirm)) }
            TextButton(
                onClick = onDismiss,
                enabled = !redeeming,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("vesqen.premium.confirm.cancel"),
            ) { Text(stringResource(R.string.cancel)) }
            // An unreadable license is already explained above the confirmation card.
            if (activation != LicenseState.Unavailable) RedeemStatus(redeeming, result)
        }
    }
}

/** Says Pro features are unlocked before anything about the activations left (#277). */
@Composable
private fun ActivationOutcome(remaining: Int, modifier: Modifier = Modifier, sayUnlocked: Boolean = true) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .testTag("vesqen.premium.unlocked"),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
    ) {
        if (sayUnlocked) Text(stringResource(R.string.premium_status_unlocked), style = MaterialTheme.typography.bodyLarge)
        when (remaining) {
            1 -> PremiumNote(stringResource(R.string.premium_unlocked_one_left))
            0 -> PremiumNote(stringResource(R.string.premium_unlocked_none_left))
        }
    }
}

/**
 * Opens the website's purchase page in the app's language; the website returns to Vesqen. Not every
 * DAC has been tested, so while the trial can still be used the note asks to try one's own first.
 */
@Composable
private fun BuyEntry(canTryFirst: Boolean) {
    val context = LocalContext.current
    val url = purchasePageUrl(context) ?: return
    var browserUnavailable by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.md),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
    ) {
        Button(
            onClick = { browserUnavailable = !openInBrowser(context, url) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("vesqen.premium.buy"),
        ) { Text(stringResource(R.string.premium_buy)) }
        Text(
            text = stringResource(if (canTryFirst) R.string.premium_buy_note_try_first else R.string.premium_buy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("vesqen.premium.buy.note"),
        )
        if (browserUnavailable) {
            Text(
                text = stringResource(R.string.privacy_policy_no_browser),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** The purchase from paying to unlocking, so nobody pays without knowing how to unlock (#277). */
@Composable
private fun PurchaseSteps() {
    // Only builds that link to the purchase page explain it.
    purchasePageUrl(LocalContext.current) ?: return
    SettingsGroup(
        title = stringResource(R.string.premium_steps_title),
        modifier = Modifier.testTag("vesqen.premium.steps"),
        footer = {
            Text(
                text = stringResource(R.string.premium_steps_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = VesqenSpacing.xs),
            )
        },
    ) {
        PurchaseStep(1, stringResource(R.string.premium_step_pay))
        PaperDivider()
        PurchaseStep(2, stringResource(R.string.premium_step_done))
        PaperDivider()
        PurchaseStep(3, stringResource(R.string.premium_step_confirm))
    }
}

@Composable
private fun PurchaseStep(number: Int, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm)
            // A step of one line stands in the middle of its row.
            .wrapContentHeight(),
        horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
    ) {
        // The number shares the first line's baseline, and wrapped lines stay clear of it. Figures of
        // one width start every step's text on the same edge at any text size.
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline(),
        )
        Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.alignByBaseline().weight(1f))
    }
}

/** Before an unlock: the purchase email's link first, the backup code folded away under it. */
@Composable
private fun RestorePurchase(
    activation: LicenseState,
    canRedeem: Boolean,
    busy: Boolean,
    redeeming: Boolean,
    result: LicenseResult?,
    onRedeem: (String) -> Unit,
) {
    var entering by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(stringResource(R.string.premium_restore_title), Modifier.testTag("vesqen.premium.restore")) {
        if (activation == LicenseState.OtherInstallation) {
            CardText(stringResource(R.string.premium_activation_other_installation))
            PaperDivider()
        }
        CardText(stringResource(R.string.premium_restore_body))
        if (canRedeem && canEnterLicenseCode(activation)) {
            PaperDivider()
            DisclosureRow(stringResource(R.string.premium_restore_enter), entering, "vesqen.premium.restore.enter") {
                entering = !entering
            }
            if (entering) CodeEntry(busy, redeeming, result, onRedeem)
        }
    }
}

/**
 * What Vesqen cannot settle itself: a lost or shared code, used-up activations, a refund. The website's
 * form asks for the payment address, and a code goes only to the address on the order.
 */
@Composable
private fun PurchaseHelp() {
    val context = LocalContext.current
    val url = purchaseHelpUrl(context) ?: return
    var browserUnavailable by rememberSaveable { mutableStateOf(false) }
    PaperCard(Modifier.padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, top = VesqenSpacing.lg)) {
        SettingsRow(
            title = stringResource(R.string.premium_help_title),
            description = stringResource(R.string.premium_help_body),
            onClick = { browserUnavailable = !openInBrowser(context, url) },
            modifier = Modifier.testTag("vesqen.premium.help"),
        )
        if (browserUnavailable) BrowserUnavailableNote()
    }
}

/** After an unlock: where the code is kept, the code itself on request, and switching to another. */
@Composable
private fun ManagePurchase(
    active: LicenseState.Active,
    canRedeem: Boolean,
    busy: Boolean,
    redeeming: Boolean,
    result: LicenseResult?,
    onRedeem: (String) -> Unit,
) {
    var showCode by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    val activated = result == LicenseResult.ACTIVATED
    LaunchedEffect(activated) { if (activated) replacing = false }
    SettingsGroup(stringResource(R.string.premium_manage_title), Modifier.testTag("vesqen.premium.manage")) {
        if (activated) {
            ActivationOutcome(active.remaining, Modifier.padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm))
            PaperDivider()
        }
        CardText(stringResource(R.string.premium_manage_body))
        PaperDivider()
        DisclosureRow(stringResource(R.string.premium_manage_show_code), showCode, "vesqen.premium.manage.code") {
            showCode = !showCode
        }
        if (showCode) {
            SelectionContainer {
                Text(
                    text = active.code,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier
                        .padding(start = VesqenSpacing.md, end = VesqenSpacing.md, top = VesqenSpacing.xxs, bottom = VesqenSpacing.md)
                        .testTag("vesqen.premium.activation.code"),
                )
            }
        }
        if (canRedeem) {
            PaperDivider()
            DisclosureRow(stringResource(R.string.premium_activation_replace), replacing, "vesqen.premium.manage.replace") {
                replacing = !replacing
            }
            if (replacing) CodeEntry(busy, redeeming, result, onRedeem)
        }
    }
}

/** The backup code field; its errors stay beside it. [busy] is any redemption, [redeeming] the one of this field. */
@Composable
private fun CodeEntry(busy: Boolean, redeeming: Boolean, result: LicenseResult?, onRedeem: (String) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(result) {
        if (result == LicenseResult.ACTIVATED && submitted == input) input = ""
    }
    Column(
        modifier = Modifier.padding(start = VesqenSpacing.md, end = VesqenSpacing.md, bottom = VesqenSpacing.md),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text(stringResource(R.string.premium_activation_hint)) },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Ascii,
            ),
            enabled = !busy,
            isError = result == LicenseResult.MALFORMED || result == LicenseResult.NOT_GENUINE,
            maxLines = 4,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("vesqen.premium.activation.input"),
        )
        Button(
            onClick = {
                submitted = input
                onRedeem(input)
            },
            enabled = input.isNotBlank() && !busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("vesqen.premium.activation.activate"),
        ) { Text(stringResource(R.string.premium_unlock)) }
        PremiumNote(stringResource(R.string.premium_activation_connection))
        RedeemStatus(redeeming, result)
    }
}

/**
 * Progress while redeeming, then any failure; success is told by [ActivationOutcome]. Each new message
 * scrolls into view once, clear of the fade at the page's lower edge: the button above it can stand at
 * the bottom of the screen, and a wrong code then only turned the field red.
 */
@Composable
private fun RedeemStatus(redeeming: Boolean, result: LicenseResult?) {
    val message = when {
        redeeming -> R.string.premium_activation_in_progress
        result == null || result == LicenseResult.ACTIVATED -> return
        else -> result.message()
    }
    // Saved, so a message read before does not pull the page back when its card is scrolled in again.
    var shown by rememberSaveable { mutableStateOf<Int?>(null) }
    val requester = remember { BringIntoViewRequester() }
    var size by remember(message) { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { VesqenSpacing.lg.toPx() }
    LaunchedEffect(message) {
        if (shown == message) return@LaunchedEffect
        shown = message
        // Not a key of this effect: the size arrives with the first layout and would restart the scroll.
        val laidOut = snapshotFlow { size }.first { it != IntSize.Zero }
        requester.bringIntoView(Rect(0f, 0f, laidOut.width.toFloat(), laidOut.height + margin))
    }
    Text(
        text = stringResource(message),
        style = MaterialTheme.typography.bodyMedium,
        color = if (redeeming) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        onTextLayout = { size = it.size },
        modifier = Modifier
            .bringIntoViewRequester(requester)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(if (redeeming) "vesqen.premium.activation.status" else "vesqen.premium.activation.error"),
    )
}

/** A row that shows or hides what follows it, like Full information in track details. */
@Composable
private fun DisclosureRow(title: String, expanded: Boolean, tag: String, onToggle: () -> Unit) {
    val stateText = stringResource(if (expanded) R.string.now_notes_expanded else R.string.now_notes_collapsed)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { stateDescription = stateText }
            .heightIn(min = 56.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(
            imageVector = VesqenIcons.ChevronDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(if (expanded) 180f else 0f),
        )
    }
}

@Composable
private fun CardText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm),
    )
}

/** Codes from a link and from storage may differ in grouping and case only. */
private fun sameCode(a: String, b: String): Boolean =
    a.filter(Char::isLetterOrDigit).equals(b.filter(Char::isLetterOrDigit), ignoreCase = true)

private fun LicenseResult.message(): Int = when (this) {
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
private fun PremiumNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
