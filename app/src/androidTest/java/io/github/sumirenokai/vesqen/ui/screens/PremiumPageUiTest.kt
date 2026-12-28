package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.premium.PremiumAccess
import io.github.sumirenokai.vesqen.premium.PremiumStore
import io.github.sumirenokai.vesqen.premium.TrialRecord
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #503: the Pro page says first where the trial stands, then what is included and what is free. */
class PremiumPageUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun aBetaSaysItIsFreeAndCountsNoTrial() {
        show(PremiumAccess(Store(), enforced = false))
        assertStatus(string(R.string.settings_premium_not_charging), R.string.premium_status_not_charging)
        compose.onNodeWithText(string(R.string.premium_strict_body)).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.premium.terms").assertTextEquals(string(R.string.premium_terms_not_charging))
    }

    @Test fun anUnusedTrialSaysWhenItStarts() {
        show(PremiumAccess(Store(), enforced = true))
        assertStatus(string(R.string.settings_premium_not_started), R.string.premium_status_not_started)
    }

    @Test fun aRunningTrialShowsTheDaysLeft() {
        show(PremiumAccess(Store(TrialRecord(startedAtEpochMs = 0, latestSeenEpochMs = 0)), enforced = true, clock = { 2 * Day + 1 }))
        assertStatus(compose.activity.resources.getQuantityString(R.plurals.settings_premium_days_left, 5, 5), R.string.premium_status_trial)
    }

    @Test fun anEndedTrialSaysHowToGoOn() {
        show(PremiumAccess(Store(TrialRecord(startedAtEpochMs = 0, latestSeenEpochMs = 0)), enforced = true, clock = { 8 * Day }))
        assertStatus(string(R.string.settings_premium_trial_ended), R.string.premium_status_trial_ended)
        compose.onNodeWithTag("vesqen.premium.terms").assertTextEquals(string(R.string.premium_terms))
    }

    @Test fun anUnlockedPageLeavesTheTrialTermsOut() {
        show(PremiumAccess(Store(), enforced = true, isUnlocked = { true }))
        assertStatus(string(R.string.settings_premium_unlocked), R.string.premium_status_all_available)
        compose.onAllNodesWithTag("vesqen.premium.terms").assertCountEquals(0)
    }

    @Test fun theFirstScreenShowsTheStatusBothGroupsAndTheTerms() {
        show(PremiumAccess(Store(), enforced = false), height = 660.dp)
        var above = 0.dp
        for (tag in listOf("status", "included", "free", "terms")) {
            val bounds = compose.onNodeWithTag("vesqen.premium.$tag").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag starts at ${bounds.top}, above ${above}", bounds.top >= above)
            assertTrue("$tag ends at ${bounds.bottom}", bounds.bottom <= 660.dp)
            above = bounds.bottom
        }
    }

    @Test fun everyPartIsReachableInANarrowWindowAtTwiceTheText() {
        show(PremiumAccess(Store(), enforced = false), width = 320.dp, height = 480.dp, fontScale = 2f)
        for (tag in listOf("status", "included", "free", "terms")) {
            compose.onNodeWithTag("vesqen.premium").performScrollToNode(hasTestTag("vesqen.premium.$tag"))
            val bounds = compose.onNodeWithTag("vesqen.premium.$tag").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag reaches ${bounds.right}", bounds.left >= 0.dp && bounds.right <= 320.dp)
        }
    }

    private fun assertStatus(title: String, sentence: Int) {
        compose.onNodeWithTag("vesqen.premium.status").assertIsDisplayed().assertTextEquals(title, string(sentence))
    }

    private fun show(access: PremiumAccess, width: Dp = 360.dp, height: Dp = 720.dp, fontScale: Float = 1f) {
        compose.setContent {
            val window = LocalWindowInfo.current.containerSize
            val density = minOf(LocalDensity.current.density, window.width / width.value, window.height / height.value)
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                VesqenTheme(darkTheme = false) {
                    Box(Modifier.width(width).height(height)) { PremiumScreen(access, onBack = {}) }
                }
            }
        }
    }

    private fun string(id: Int) = compose.activity.getString(id)

    private class Store(private var trial: TrialRecord = TrialRecord()) : PremiumStore {
        override fun readTrial() = trial
        override fun writeTrial(record: TrialRecord) { trial = record }
        override fun strictIntroductionShown() = true
        override fun markStrictIntroductionShown() = Unit
    }

    private companion object { const val Day = 24 * 60 * 60_000L }
}
