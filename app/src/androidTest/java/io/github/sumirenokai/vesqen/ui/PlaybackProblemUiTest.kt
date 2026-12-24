package io.github.sumirenokai.vesqen.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackInterruption
import io.github.sumirenokai.vesqen.playback.PlaybackInterruptions
import io.github.sumirenokai.vesqen.playback.PlaybackProblem
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.StrictUsbQuality
import io.github.sumirenokai.vesqen.playback.TRIAL_SYSTEM_OUTPUT
import io.github.sumirenokai.vesqen.playback.UnplayableTrackSettings
import io.github.sumirenokai.vesqen.playback.UsbOutputFailure
import io.github.sumirenokai.vesqen.playback.UsbOutputFailureOrigin
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.ui.screens.SettingsScreen
import io.github.sumirenokai.vesqen.ui.screens.strictUsbOutputBody
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #344: the dialog that explains a stop, and the auto-skip switch in Settings. */
class PlaybackProblemUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val actions = mutableListOf<String>()

    @After fun clearPreferences() {
        context.getSharedPreferences("unplayable_tracks", 0).edit().clear().commit()
        context.getSharedPreferences("strict_output_notices", 0).edit().remove("trial_system_output").commit()
    }

    private fun showDialog(kind: PlaybackProblem, canSkipNext: Boolean = true, showAutoSkipNote: Boolean = true) {
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                PlaybackProblemDialog(
                    interruption = PlaybackInterruption(1, kind, "1", "Night Voyage"),
                    canSkipNext = canSkipNext,
                    showAutoSkipNote = showAutoSkipNote,
                    onRetry = { actions += "retry" },
                    onNext = { actions += "next" },
                    onDismiss = { actions += "ok" },
                )
            }
        }
    }

    @Test fun aStrictStopExplainsAnUnreadableLicenseInsteadOfTrialExpiry() {
        val status = UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.FAILED,
            failure = UsbOutputFailure.TRIAL_ENDED,
            failureOrigin = UsbOutputFailureOrigin.USER_PLAYBACK,
        )
        val unreadable = mutableStateOf(true)
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                CompositionLocalProvider(LocalLicenseUnavailable provides unreadable.value) {
                    Text(strictUsbOutputBody(status))
                    StrictUsbFailureDialog(
                        status, canChangeOutputMode = true, onSetUsbOutputMode = {},
                        onOpenPremium = { actions += "premium" },
                    )
                }
            }
        }
        fun assertReason(id: Int) {
            val reason = context.getString(id)
            compose.onNodeWithText(context.getString(R.string.settings_strict_usb_failed, reason)).assertExists()
            compose.onNodeWithText(context.getString(R.string.player_trial_ended_body, reason)).assertIsDisplayed()
        }
        assertReason(R.string.premium_activation_local_failure)
        compose.runOnIdle { unreadable.value = false }
        assertReason(R.string.usb_failure_trial_ended)
        compose.runOnIdle { unreadable.value = true }
        assertReason(R.string.premium_activation_local_failure)
        compose.onNodeWithTag("vesqen.output.open-premium").performClick()
        compose.runOnIdle { assertEquals(listOf("premium"), actions) }
    }

    @Test fun aTrialNoticeStaysDismissedAcrossNewOutputSnapshots() {
        context.getSharedPreferences("strict_output_notices", 0).edit().remove("trial_system_output").commit()
        val status = mutableStateOf(UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.SYSTEM,
            decisionCode = TRIAL_SYSTEM_OUTPUT,
            generation = 1,
        ))
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                StrictUsbFailureDialog(status.value, canChangeOutputMode = true, onSetUsbOutputMode = {})
            }
        }
        val body = context.getString(R.string.usb_quality_trial)
        compose.onNodeWithText(body).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.close)).performClick()
        compose.onNodeWithText(body).assertDoesNotExist()
        compose.runOnIdle { status.value = status.value.copy(generation = 2) }
        compose.onNodeWithText(body).assertDoesNotExist()
    }

    /** #505 R8: by default an ended trial moves playback to System output, and so does an unreadable license. */
    @Test fun aFallbackToSystemOutputExplainsAnUnreadableLicenseAndKeepsTheTrialNotice() {
        val status = mutableStateOf(systemFallback)
        val unreadable = mutableStateOf(true)
        showFallback(status, unreadable)
        val license = context.getString(R.string.premium_activation_local_failure)
        val trial = context.getString(R.string.usb_quality_trial)
        // Once in the output status and once in the dialog.
        compose.onAllNodesWithText(license).assertCountEquals(2)
        compose.onAllNodesWithText(trial).assertCountEquals(0)
        compose.onNodeWithText(context.getString(R.string.usb_system_volume_not_restored_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.close)).performClick()
        compose.runOnIdle { status.value = status.value.copy(generation = 2) }
        compose.onAllNodesWithText(license).assertCountEquals(1)
        // Closing it is no answer to the trial notice, which is remembered for good.
        compose.runOnIdle { unreadable.value = false }
        compose.onAllNodesWithText(trial).assertCountEquals(2)
    }

    @Test fun aBuyerWhoClosedTheTrialNoticeStillLearnsThatTheLicenseIsUnreadable() {
        context.getSharedPreferences("strict_output_notices", 0).edit().putBoolean("trial_system_output", true).commit()
        showFallback(mutableStateOf(systemFallback), mutableStateOf(true))
        compose.onAllNodesWithText(context.getString(R.string.premium_activation_local_failure)).assertCountEquals(2)
        compose.onNodeWithText(context.getString(R.string.premium_open)).performClick()
        compose.runOnIdle { assertEquals(listOf("premium"), actions) }
        compose.onAllNodesWithText(context.getString(R.string.premium_activation_local_failure)).assertCountEquals(1)
    }

    private val systemFallback = UsbOutputStatus(
        mode = UsbOutputMode.STRICT_BIT_PERFECT,
        phase = UsbOutputPhase.SYSTEM,
        decisionCode = TRIAL_SYSTEM_OUTPUT,
        generation = 1,
        playbackQuality = StrictUsbQuality.TRIAL_SYSTEM,
    )

    private fun showFallback(status: State<UsbOutputStatus>, unreadable: State<Boolean>) = compose.setContent {
        VesqenTheme(darkTheme = false) {
            CompositionLocalProvider(LocalLicenseUnavailable provides unreadable.value) {
                Text(strictUsbOutputBody(status.value))
                StrictUsbFailureDialog(
                    status.value, canChangeOutputMode = true, onSetUsbOutputMode = {},
                    onOpenPremium = { actions += "premium" },
                )
            }
        }
    }

    private fun tagCount(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun anUndecodableTrackNamesTheTrackAndOffersNextTrack() {
        showDialog(PlaybackProblem.UNPLAYABLE_TRACK)

        compose.onNodeWithText(context.getString(R.string.playback_problem_unplayable_body, "Night Voyage")).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.playback-problem.note").assertIsDisplayed()
        assertEquals("retrying fails the same way", 0, tagCount("vesqen.playback-problem.retry"))
        compose.onNodeWithTag("vesqen.playback-problem.next").performClick()
        compose.runOnIdle { assertEquals(listOf("next"), actions) }
    }

    @Test fun theNoteGoesOnceAutoSkipIsOn() {
        showDialog(PlaybackProblem.UNPLAYABLE_TRACK, showAutoSkipNote = false)

        assertEquals(0, tagCount("vesqen.playback-problem.note"))
        compose.onNodeWithTag("vesqen.playback-problem.ok").performClick()
        compose.runOnIdle { assertEquals(listOf("ok"), actions) }
    }

    @Test fun aPlaybackErrorOffersRetryAndUsesItsOwnText() {
        showDialog(PlaybackProblem.SOURCE_UNAVAILABLE)

        compose.onNodeWithText(context.getString(R.string.playback_problem_source)).assertIsDisplayed()
        assertEquals("the note concerns undecodable tracks only", 0, tagCount("vesqen.playback-problem.note"))
        compose.onNodeWithTag("vesqen.playback-problem.retry").performClick()
        compose.runOnIdle { assertEquals(listOf("retry"), actions) }
    }

    @Test fun withoutANextTrackOkStandsAlone() {
        showDialog(PlaybackProblem.UNPLAYABLE_TRACK, canSkipNext = false)

        assertEquals(0, tagCount("vesqen.playback-problem.next"))
        compose.onNodeWithTag("vesqen.playback-problem.ok").assertIsDisplayed()
    }

    /** The app as MainActivity hosts it, with the service's interruptions. */
    private fun showApp(
        interruptions: PlaybackInterruptions,
        playback: () -> PlaybackSnapshot = { PlaybackSnapshot() },
        onSetUsbOutputMode: (UsbOutputMode) -> Unit = {},
    ) {
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                CompositionLocalProvider(LocalPlaybackInterruptions provides interruptions) {
                    VesqenAppContent(
                        state = VesqenUiState(playback = playback()),
                        onRequestMusicAccess = {},
                        onOpenAppSettings = {},
                        onOpenNotificationSettings = {},
                        onRescan = {},
                        onTrackSelected = {},
                        onPrevious = {},
                        onPlayPause = {},
                        onNext = {},
                        onSeek = { _, _ -> },
                        onCyclePlaybackOrder = {},
                        onSetUsbOutputMode = onSetUsbOutputMode,
                    )
                }
            }
        }
    }

    @Test fun theForegroundAppShowsEachPauseOnce() {
        val interruptions = PlaybackInterruptions()
        showApp(interruptions)

        compose.runOnIdle { interruptions.interrupted(PlaybackProblem.SOURCE_UNAVAILABLE, "entry", "Night Voyage") }
        compose.onNodeWithText(context.getString(R.string.playback_problem_source)).assertIsDisplayed()
        compose.onNodeWithTag("vesqen.playback-problem.ok").performClick()
        compose.runOnIdle { interruptions.interrupted(PlaybackProblem.SOURCE_UNAVAILABLE, "entry", "Night Voyage") }
        compose.onNodeWithTag("vesqen.playback-problem").assertDoesNotExist()
    }

    @Test fun aStrictStopStaysExplainedUntilTheServiceConfirmsSystemOutput() {
        val interruptions = PlaybackInterruptions()
        val modes = mutableListOf<UsbOutputMode>()
        fun failed(failure: UsbOutputFailure, generation: Long) = UsbOutputStatus(
            mode = UsbOutputMode.STRICT_BIT_PERFECT,
            phase = UsbOutputPhase.FAILED,
            failure = failure,
            generation = generation,
            failureOrigin = UsbOutputFailureOrigin.USER_MODE_CHANGE,
        )
        val output = mutableStateOf(failed(UsbOutputFailure.NO_USB_AUDIO_DEVICE, generation = 1))
        // As the service does: the app's state and the pause to explain come from one status.
        fun publish(status: UsbOutputStatus) = compose.runOnIdle {
            output.value = status
            interruptions.strictPaused(status, item = null)
        }
        showApp(
            interruptions,
            playback = {
                PlaybackSnapshot(isControllerReady = true, canSetUsbOutputMode = true, usbOutputStatus = output.value)
            },
            onSetUsbOutputMode = { modes += it },
        )
        publish(output.value)

        compose.onNodeWithTag("vesqen.output.use-system").performClick()
        compose.runOnIdle { assertEquals(listOf(UsbOutputMode.SYSTEM), modes) }
        compose.onNodeWithTag("vesqen.output.failure-dialog").assertIsDisplayed()

        // The switch failed: the new reason replaces the old one, and the earlier tap does not close it.
        publish(failed(UsbOutputFailure.MIXER_CLEAR_FAILED, generation = 2))
        compose.onNodeWithText(context.getString(R.string.usb_failure_clear)).assertIsDisplayed()

        compose.onNodeWithTag("vesqen.output.use-system").performClick()
        compose.onNodeWithTag("vesqen.output.failure-dialog").assertIsDisplayed()
        publish(UsbOutputStatus(generation = 3))
        compose.onNodeWithTag("vesqen.output.failure-dialog").assertDoesNotExist()
        compose.runOnIdle { assertNull("the pause is explained", interruptions.current.value) }
    }

    @Test fun theSkipSwitchIsLastInPlaybackOutputAndSavesTheChoice() {
        val settings = UnplayableTrackSettings(context)
        compose.setContent {
            VesqenTheme(darkTheme = false) {
                CompositionLocalProvider(LocalUnplayableTrackSettings provides settings) {
                    SettingsScreen(
                        outputStatus = UsbOutputStatus(mode = UsbOutputMode.SYSTEM, phase = UsbOutputPhase.SYSTEM),
                        onOpenPlaybackChain = {},
                        onImportVerificationRegistry = {},
                        onOpenAbout = {},
                        versionName = "2.0.0",
                    )
                }
            }
        }

        // Q21 (#428): on until the listener turns it off.
        assertTrue(settings.skip.value)
        compose.onNodeWithTag("vesqen.settings.skip-unplayable").performScrollTo().assertIsOn().performClick()
        compose.onNodeWithTag("vesqen.settings.skip-unplayable").assertIsOff()
        assertFalse(settings.skip.value)
        assertFalse(UnplayableTrackSettings(context).skip.value)
        // Inside the Playback output group.
        val group = compose.onNodeWithTag("vesqen.settings.section.playback-output").fetchSemanticsNode().boundsInRoot
        val row = compose.onNodeWithTag("vesqen.settings.skip-unplayable").fetchSemanticsNode().boundsInRoot
        assertTrue("$row is outside $group", row.top >= group.top && row.bottom <= group.bottom)
    }
}
