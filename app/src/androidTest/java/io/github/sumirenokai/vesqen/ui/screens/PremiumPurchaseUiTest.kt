package io.github.sumirenokai.vesqen.ui.screens

import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.premium.LicenseAccess
import io.github.sumirenokai.vesqen.premium.LicenseLinkInput
import io.github.sumirenokai.vesqen.premium.LicenseResult
import io.github.sumirenokai.vesqen.premium.LicenseState
import io.github.sumirenokai.vesqen.premium.PremiumAccess
import io.github.sumirenokai.vesqen.premium.PremiumStore
import io.github.sumirenokai.vesqen.premium.TrialRecord
import io.github.sumirenokai.vesqen.premium.purchaseHelpUrl
import io.github.sumirenokai.vesqen.premium.purchasePageUrl
import io.github.sumirenokai.vesqen.ui.VesqenAppContent
import io.github.sumirenokai.vesqen.ui.VesqenUiState
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

/** What the Pro page offers and says while a purchase is read or redeemed (#277), after an ended trial. */
class PremiumPurchaseUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** A buyer could pay on the website and then not unlock Vesqen (#533). */
    @Test fun aBuildThatCannotRedeemSellsNothing() {
        show(Licenses(canRedeem = false))
        compose.onNodeWithTag("vesqen.premium.status").assertTextContains(string(R.string.settings_premium_trial_ended))
        compose.onAllNodesWithTag("vesqen.premium.buy").assertCountEquals(0)
        compose.onAllNodesWithTag("vesqen.premium.steps").assertCountEquals(0)
        compose.onAllNodesWithTag("vesqen.premium.help").assertCountEquals(0)
    }

    /** Not every DAC has been tested, so the note by Buy asks to try first, until the trial is over (2026-12-28). */
    @Test fun theBuyNoteAsksToTryFirstOnlyWhileTheTrialCanBeUsed() {
        if (purchasePageUrl(compose.activity) == null) return // Google Play sells nothing here.
        val started = TrialRecord(startedAtEpochMs = 0, latestSeenEpochMs = 0)
        var trial by mutableStateOf(TrialRecord())
        var now = 0L
        val licenses = Licenses()
        compose.setContent {
            val access = remember(trial) { PremiumAccess(FixedTrial(trial), enforced = true, clock = { now }) }
            VesqenTheme(darkTheme = false) {
                Box(Modifier.size(360.dp, 640.dp)) { PremiumScreen(access, onBack = {}, licenseAccess = licenses) }
            }
        }
        val tryFirst = string(R.string.premium_buy_note_try_first)
        scrollTo("buy.note").assertTextEquals(tryFirst)
        compose.runOnIdle { trial = started }
        scrollTo("buy.note").assertTextEquals(tryFirst)
        compose.runOnIdle {
            now = 8 * 24 * 60 * 60_000L
            trial = started.copy(latestSeenEpochMs = now)
        }
        scrollTo("buy.note").assertTextEquals(string(R.string.premium_buy_note))
    }

    /** With the button at the bottom of the screen, a wrong code only turned the field red: the reason stood below the edge. */
    @Test fun whyACodeWasRefusedIsInViewWithoutScrolling() {
        val licenses = Licenses()
        show(licenses)
        scrollTo("restore.enter").performClick()
        scrollTo("activation.input").performTextInput(First)
        scrollTo("activation.activate").performClick()
        for (refusal in listOf(LicenseResult.NOT_GENUINE, LicenseResult.ACTIVATION_LIMIT)) {
            compose.runOnIdle { licenses.redeeming.value = true }
            compose.runOnIdle { licenses.finish(refusal) }
            val reason = compose.onNodeWithTag("vesqen.premium.activation.error").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$refusal ends at ${reason.bottom}, in the fade of the lower edge", reason.bottom <= (640 - 24).dp)
        }
        // Read once, it does not pull the page down when a screen reader scrolls away and returns.
        scrollTo("status")
        val card = compose.onNodeWithTag("vesqen.premium.restore").assertIsNotDisplayed()
        var swipes = 0
        while (compose.onAllNodesWithTag("vesqen.premium.restore").fetchSemanticsNodes().isEmpty() || !card.isDisplayed()) {
            assertTrue("the restore card did not come back", swipes++ < 40)
            compose.onNodeWithTag("vesqen.premium").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 120f) }
        }
        compose.onNodeWithTag("vesqen.premium.activation.error").assertIsNotDisplayed()
    }

    /** The app draws behind the keyboard, so nobody saw the code they were typing (2026-12-29). */
    @Test fun theCodeIsInViewAboveTheKeyboard() {
        // Before Android 11 WindowInsetsCompat.Builder drops the keyboard's insets.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        val licenses = Licenses()
        val access = accessWith(licenses)
        var keyboard by mutableStateOf(0.dp)
        compose.setContent {
            val insets = with(LocalDensity.current) {
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 24.dp.roundToPx()))
                    .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard.roundToPx()))
                    .build()
            }
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                VesqenTheme(darkTheme = false) {
                    Box(Modifier.size(360.dp, 640.dp)) {
                        VesqenAppContent(
                            state = VesqenUiState(),
                            onRequestMusicAccess = {}, onOpenAppSettings = {}, onOpenNotificationSettings = {}, onRescan = {},
                            onTrackSelected = {}, onPrevious = {}, onPlayPause = {}, onNext = {}, onSeek = { _, _ -> },
                            onCyclePlaybackOrder = {}, motionPolicy = VesqenMotionPolicy(reduceMotion = true),
                            premiumAccess = access, licenseAccess = licenses, openPremiumRequest = 1,
                        )
                    }
                }
            }
        }
        scrollTo("restore.enter").performClick()
        scrollTo("activation.input").performClick()
        compose.runOnIdle { keyboard = 300.dp }
        compose.waitForIdle()
        val page = compose.onNodeWithTag("vesqen.premium").getUnclippedBoundsInRoot()
        assertEquals("the page ends where the keyboard starts", 340f, page.bottom.value, 1f)
        val field = compose.onNodeWithTag("vesqen.premium.activation.input").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the field ends at ${field.bottom}", field.bottom <= 340.dp)
    }

    /** A lost code or used-up activations had only an email address (2026-12-26). */
    @Test fun helpWithAPurchaseStaysInReachBeforeAndAfterUnlocking() {
        val licenses = Licenses()
        show(licenses)
        if (purchaseHelpUrl(compose.activity) == null) { // Google Play answers for its own purchases.
            compose.onAllNodesWithTag("vesqen.premium.help").assertCountEquals(0)
            return
        }
        val help = string(R.string.premium_help_title)
        scrollTo("help").assertTextContains(help).assertHasClickAction()
        for (state in listOf(LicenseState.Active(First, 0), LicenseState.Revoked, LicenseState.Unavailable)) {
            compose.runOnIdle { licenses.state.value = state }
            scrollTo("help").assertTextContains(help)
        }
    }

    /** After a cold start a buyer saw the trial end and the Buy button until the license was read (#505 N8). */
    @Test fun aLicenseStillBeingReadShowsNoTrialAndSellsNothing() {
        val licenses = Licenses(state = LicenseState.Checking)
        show(licenses)
        for (tag in listOf("status", "buy", "steps", "terms")) {
            compose.onAllNodesWithTag("vesqen.premium.$tag").assertCountEquals(0)
        }
        compose.runOnIdle { licenses.state.value = LicenseState.Active(First, 4) }
        compose.onNodeWithTag("vesqen.premium.status").assertTextContains(string(R.string.settings_premium_unlocked))
        compose.onAllNodesWithTag("vesqen.premium.buy").assertCountEquals(0)
    }

    /** The page told a buyer whose license could not be read that the trial had ended, and nothing about why (#505 N9). */
    @Test fun aLicenseThatCannotBeReadIsExplainedInPlaceOfTheTrial() {
        val licenses = Licenses(canRedeem = false, state = LicenseState.Unavailable)
        show(licenses)
        compose.onNodeWithTag("vesqen.premium.unreadable").assertTextEquals(string(R.string.premium_activation_local_failure))
        for (tag in listOf("status", "buy", "steps", "terms", "restore")) {
            compose.onAllNodesWithTag("vesqen.premium.$tag").assertCountEquals(0)
        }
        compose.runOnIdle { licenses.offerLinkCode(First) }
        scrollTo("confirm.unlock").assertIsNotEnabled()

        compose.runOnIdle { licenses.state.value = LicenseState.Active(First, 4) }
        scrollTo("confirm.already").assertExists()
        scrollTo("status").assertTextContains(string(R.string.settings_premium_unlocked))
        compose.onAllNodesWithTag("vesqen.premium.unreadable").assertCountEquals(0)
    }

    /** After a refund the page opened on the trial and Buy; the reason stood two screens further down (#555 X35). */
    @Test fun aCancelledPurchaseIsExplainedAboveTheTrialAndOnlyThere() {
        val licenses = Licenses(state = LicenseState.Revoked)
        show(licenses)
        val reason = string(R.string.premium_activation_revoked)
        val notice = compose.onNodeWithText(reason).assertIsDisplayed().getUnclippedBoundsInRoot()
        val status = compose.onNodeWithTag("vesqen.premium.status").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("the reason ends at ${notice.bottom}, the trial starts at ${status.top}", notice.bottom <= status.top)
        scrollTo("restore")
        compose.onAllNodes(hasText(reason) and hasAnyAncestor(hasTestTag("vesqen.premium.restore"))).assertCountEquals(0)

        // With another purchase's link open, the card above asks for one thing; a refusal gives its own reason there.
        compose.runOnIdle { licenses.offerLinkCode(Second) }
        compose.onNodeWithTag("vesqen.premium.confirm.unlock").assertIsDisplayed()
        compose.onAllNodesWithText(reason).assertCountEquals(0)
        compose.onNodeWithTag("vesqen.premium.confirm.cancel").performClick()
        compose.onNodeWithText(reason).assertIsDisplayed()
    }

    @Test fun onlyTheLatestLinkCanBeRedeemedAndOnlyAfterConfirmation() {
        val licenses = Licenses(state = LicenseState.Checking)
        show(licenses)
        compose.runOnIdle { licenses.offerLinkCode(First) }
        scrollTo("confirm.unlock").assertIsNotEnabled()
        compose.runOnIdle {
            licenses.state.value = LicenseState.Unavailable
            licenses.offerLinkCode(Second)
        }
        scrollTo("confirm.unlock").assertIsNotEnabled()
        for (state in listOf(LicenseState.Revoked, LicenseState.OtherInstallation)) {
            compose.runOnIdle { licenses.state.value = state }
            scrollTo("confirm.unlock").assertIsEnabled()
            compose.runOnIdle { assertEquals(emptyList<String>(), licenses.requests) }
        }
        scrollTo("confirm.unlock").performClick()
        compose.runOnIdle { assertEquals(listOf(Second), licenses.requests) }
    }

    @Test fun aFailedLocalRecheckExplainsTheProblemOnceAndKeepsTheLink() {
        val licenses = Licenses(state = LicenseState.OtherInstallation)
        show(licenses)
        compose.runOnIdle { licenses.offerLinkCode(Second) }
        scrollTo("confirm.unlock").performClick()
        compose.runOnIdle {
            licenses.state.value = LicenseState.Unavailable
            licenses.finish(LicenseResult.LOCAL_FAILURE)
        }
        scrollTo("confirm.unlock").assertIsNotEnabled()
        compose.onNodeWithTag("vesqen.premium.unreadable").assertExists()
        compose.onAllNodesWithTag("vesqen.premium.activation.error").assertCountEquals(0)
        compose.runOnIdle {
            licenses.lastResult.value = null
            licenses.state.value = LicenseState.Active(First, 4)
        }
        scrollTo("confirm.unlock").assertIsEnabled()
        compose.runOnIdle { assertEquals(listOf(Second), licenses.requests) }
    }

    @Test fun theSettingsRowSaysNothingUntilTheLicenseIsRead() {
        val licenses = Licenses(state = LicenseState.Checking)
        val access = accessWith(licenses)
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                SettingsScreen(
                    outputStatus = UsbOutputStatus(),
                    onOpenPlaybackChain = {},
                    onImportVerificationRegistry = {},
                    onOpenAbout = {},
                    versionName = "2.0.0",
                    premiumAccess = access,
                    licenseAccess = licenses,
                )
            }
        }
        compose.onNodeWithTag("vesqen.settings.premium").assertTextEquals(string(R.string.settings_premium))
        compose.runOnIdle { licenses.state.value = LicenseState.Unavailable }
        compose.onNodeWithTag("vesqen.settings.premium").assertTextEquals(string(R.string.settings_premium))
        compose.runOnIdle {
            licenses.state.value = LicenseState.Active(First, 4)
            access.refresh()
        }
        compose.onNodeWithTag("vesqen.settings.premium")
            .assertTextEquals(string(R.string.settings_premium), string(R.string.settings_premium_unlocked))
    }

    /** The refused tap moved the running redemption's progress and error to the other place (#536). */
    @Test fun oneRedemptionAtATimeKeepsItsOutcomeWhereItStarted() {
        val licenses = Licenses()
        show(licenses)
        compose.runOnIdle { licenses.offerLinkCode(Second) }
        enter(First)
        scrollTo("confirm.unlock").assertIsNotEnabled()
        compose.runOnIdle { licenses.finish(LicenseResult.NOT_GENUINE) }
        scrollTo("activation.error").assertTextEquals(string(R.string.premium_activation_not_genuine))
        compose.onNode(hasTestTag("vesqen.premium.activation.error") and hasAnyAncestor(hasTestTag("vesqen.premium.restore")))
            .assertExists()

        scrollTo("confirm.unlock").assertIsEnabled().performClick()
        scrollTo("activation.activate").assertIsNotEnabled()
        compose.runOnIdle { licenses.finish(LicenseResult.NETWORK) }
        compose.onNodeWithTag("vesqen.premium").performScrollToNode(hasTestTag("vesqen.premium.confirm"))
        compose.onNode(hasTestTag("vesqen.premium.activation.error") and hasAnyAncestor(hasTestTag("vesqen.premium.confirm")))
            .assertTextEquals(string(R.string.premium_activation_network))
        compose.runOnIdle { assertEquals(listOf(First, Second), licenses.requests) }
    }

    /** The new link took the place of the one being redeemed, and its success removed the new link too (#536). */
    @Test fun aLinkThatArrivesDuringARedemptionWaitsForItsOutcome() {
        val licenses = Licenses()
        show(licenses)
        compose.runOnIdle { licenses.offerLinkCode(First) }
        scrollTo("confirm.unlock").performClick()
        compose.runOnIdle { licenses.offerLinkCode(Second) }
        scrollTo("activation.status").assertTextEquals(string(R.string.premium_activation_in_progress))
        compose.runOnIdle {
            licenses.state.value = LicenseState.Active(First, 4)
            licenses.finish(LicenseResult.ACTIVATED)
        }
        scrollTo("confirm.unlock").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(First, Second), licenses.requests) }
    }

    @Test fun linkSuccessAfterRecreation() = recreateDuringReplacement(fromLink = true, success = true)

    @Test fun linkFailureAfterRecreation() = recreateDuringReplacement(fromLink = true, success = false)

    @Test fun manualSuccessAfterRecreation() = recreateDuringReplacement(fromLink = false, success = true)

    @Test fun manualFailureAfterRecreation() = recreateDuringReplacement(fromLink = false, success = false)

    @Test fun linkArrivesDuringManualSuccess() =
        recreateDuringReplacement(fromLink = false, success = true, lateLink = true)

    @Test fun linkArrivesDuringManualFailure() =
        recreateDuringReplacement(fromLink = false, success = false, lateLink = true)

    /** Restore purchase sends the listener to the email; its link returns to a page still scrolled down here. */
    @Test fun aLinkIsInViewOnAPageScrolledDown() {
        val licenses = Licenses()
        show(licenses)
        scrollTo("restore.enter").performClick()
        scrollTo("activation.input").performTextInput("CDEF")
        compose.onNodeWithTag("vesqen.premium.activation.input").assertIsFocused()
        compose.runOnIdle { licenses.offerLinkCode(First) }
        // The keyboard goes, or the list would move back to the field when it next resizes the page.
        compose.onAllNodes(isFocused() and hasTestTag("vesqen.premium.activation.input")).assertCountEquals(0)
        // On a short screen the closing keyboard still covers or moves the card for a moment.
        compose.waitUntil(5_000) { compose.onNodeWithTag("vesqen.premium.confirm.unlock").isDisplayed() }
        // What was typed is still there below the card.
        scrollTo("activation.input").assertTextContains("CDEF")
    }

    private fun recreateDuringReplacement(fromLink: Boolean, success: Boolean, lateLink: Boolean = false) {
        val original = LicenseState.Active("CDEFG-HJKLM", 2)
        val licenses = Licenses(state = original)
        val content = purchaseContent(licenses)
        compose.setContent(content)
        if (!lateLink) compose.runOnIdle { licenses.offerLinkCode(if (fromLink) First else Second) }
        val group = if (fromLink) "confirm" else "manage"
        if (fromLink) {
            scrollTo("confirm.unlock").performClick()
        } else {
            scrollTo("manage.replace").performClick()
            scrollTo("activation.input").performTextInput(First)
            scrollTo("activation.activate").performClick()
        }
        assertFeedback(group, "status", R.string.premium_activation_in_progress)
        if (lateLink) compose.runOnIdle { licenses.offerLinkCode(Second) }
        recreate(content)
        assertFeedback(group, "status", R.string.premium_activation_in_progress)
        scrollTo(if (fromLink) "confirm.unlock" else "activation.activate").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(listOf(First), licenses.requests)
            if (success) licenses.state.value = LicenseState.Active(First, 1)
            licenses.finish(if (success) LicenseResult.ACTIVATED else LicenseResult.NETWORK)
        }
        if (success) {
            scrollTo("unlocked").assertTextContains(string(R.string.premium_unlocked_one_left))
            val inManage = hasAnyAncestor(hasTestTag("vesqen.premium.manage"))
            compose.onNode(hasTestTag("vesqen.premium.unlocked") and (if (fromLink) !inManage else inManage))
                .assertExists()
        } else {
            assertFeedback(group, "error", R.string.premium_activation_network)
            scrollTo("manage.code").performClick()
            scrollTo("activation.code").assertTextEquals(original.code)
        }
        if (!fromLink) scrollTo("confirm.unlock").assertIsEnabled()
        compose.runOnIdle {
            assertEquals(if (success) LicenseState.Active(First, 1) else original, licenses.state.value)
            assertEquals(listOf(First), licenses.requests)
            assertEquals(1, licenses.attempts)
        }
    }

    @Test fun aSecondLinkDuringRecreationStillNeedsConfirmation() {
        val licenses = Licenses()
        val content = purchaseContent(licenses)
        compose.setContent(content)
        compose.runOnIdle { licenses.offerLinkCode(First) }
        scrollTo("confirm.unlock").performClick()
        compose.runOnIdle { licenses.offerLinkCode(Second) }
        recreate(content)
        assertFeedback("confirm", "status", R.string.premium_activation_in_progress)
        compose.runOnIdle {
            licenses.state.value = LicenseState.Active(First, 1)
            licenses.finish(LicenseResult.ACTIVATED)
        }
        val next = scrollTo("confirm.unlock").assertIsEnabled()
        compose.runOnIdle {
            assertEquals(listOf(First), licenses.requests)
            assertEquals(1, licenses.attempts)
        }
        next.performClick()
        compose.runOnIdle { assertEquals(listOf(First, Second), licenses.requests) }
    }

    private fun assertFeedback(group: String, tag: String, message: Int) {
        scrollTo("activation.$tag")
        compose.onNode(hasTestTag("vesqen.premium.activation.$tag") and hasAnyAncestor(hasTestTag("vesqen.premium.$group")))
            .assertTextEquals(string(message))
    }

    private fun recreate(content: @Composable () -> Unit) {
        compose.activityRule.scenario.recreate()
        compose.activityRule.scenario.onActivity { it.setContent(content = content) }
    }

    private fun enter(code: String) {
        scrollTo("restore.enter").performClick()
        scrollTo("activation.input").performTextInput(code)
        scrollTo("activation.activate").performClick()
    }

    private fun scrollTo(tag: String) = "vesqen.premium.$tag".let {
        compose.onNodeWithTag("vesqen.premium").performScrollToNode(hasTestTag(it))
        compose.onNodeWithTag(it)
    }

    private fun show(licenses: Licenses) = compose.setContent(purchaseContent(licenses))

    private fun purchaseContent(licenses: Licenses): @Composable () -> Unit {
        val access = accessWith(licenses)
        return {
            VesqenTheme(darkTheme = false) {
                Box(Modifier.size(360.dp, 640.dp)) { PremiumScreen(access, onBack = {}, licenseAccess = licenses) }
            }
        }
    }

    private fun accessWith(licenses: Licenses) =
        PremiumAccess(FixedTrial(TrialRecord(startedAtEpochMs = 0, latestSeenEpochMs = 0)), enforced = true, isUnlocked = { licenses.state.value is LicenseState.Active })

    private fun string(id: Int) = compose.activity.getString(id)

    /** Like the GitHub build's own: one redemption at a time, a second one ignored, until [finish]. */
    private class Licenses(override val canRedeem: Boolean = true, state: LicenseState = LicenseState.None) : LicenseAccess {
        override val state = MutableStateFlow(state)
        override val lastResult = MutableStateFlow<LicenseResult?>(null)
        override val linkInput = MutableStateFlow<LicenseLinkInput?>(null)
        override val redeeming = MutableStateFlow(false)
        val requests = mutableListOf<String>()
        var attempts = 0
            private set

        override fun offerLinkCode(text: String) { linkInput.value = LicenseLinkInput(text) }
        override fun clearLinkInput(input: LicenseLinkInput) { linkInput.compareAndSet(input, null) }
        override fun redeem(text: String) {
            attempts++
            if (!redeeming.compareAndSet(expect = false, update = true)) return
            requests += text
            lastResult.value = null
        }

        fun finish(result: LicenseResult) {
            lastResult.value = result
            redeeming.value = false
        }
    }

    private class FixedTrial(private val trial: TrialRecord) : PremiumStore {
        override fun readTrial() = trial
        override fun writeTrial(record: TrialRecord) = Unit
        override fun strictIntroductionShown() = true
        override fun markStrictIntroductionShown() = Unit
    }

    private companion object {
        const val First = "ABCDE-FGHJK"
        const val Second = "23456-789AB"
    }
}
