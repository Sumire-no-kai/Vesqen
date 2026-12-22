package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.SleepTimerMode
import io.github.sumirenokai.vesqen.playback.SleepTimerState
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** #326: the sheet says and does only what the playback service has carried out. */
class SleepTimerSheetUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var snapshot by mutableStateOf(playing())
    private var accepts = true
    private val sent = mutableListOf<String>()
    private val applied = mutableListOf<String>()

    @Before fun forgetPreferences() {
        compose.activity.getSharedPreferences("sleep-timer", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun a_time_is_sent_and_then_said() {
        show()
        node("30").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("start ${30 * 60_000L} false"), sent)
            assertEquals(listOf(minutes(R.plurals.sleep_timer_status_minutes, 30)), applied)
        }
    }

    @Test fun a_refusal_keeps_the_sheet_open_and_says_so() {
        accepts = false
        show()
        node("after-track").performClick()
        node("failed").assertExists()
        node("30").assertIsEnabled()
        compose.runOnIdle {
            assertEquals(listOf("after entry"), sent)
            assertTrue(applied.isEmpty())
        }
    }

    @Test fun finishing_the_track_is_kept_for_the_next_timer() {
        show()
        node("finish-track").performScrollTo().assertIsOff().performClick()
        node("finish-track").assertIsOn()
        compose.runOnIdle { assertTrue("no timer runs yet", sent.isEmpty()) }
        node("15").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(listOf("start ${15 * 60_000L} true"), sent)
            assertEquals(listOf(minutes(R.plurals.sleep_timer_status_minutes_finish, 15)), applied)
        }
    }

    @Test fun a_running_countdown_keeps_its_time_when_only_its_ending_changes() {
        snapshot = playing(countdown(minutes = 20))
        show()
        node("status").assertTextEquals(minutes(R.plurals.sleep_timer_status_minutes, 20))
        node("finish-track").performScrollTo().performClick()
        compose.runOnIdle {
            val (_, duration, finish) = sent.single().split(" ")
            assertTrue(duration, duration.toLong() in 19 * 60_000L..20 * 60_000L)
            assertEquals("true", finish)
            assertTrue("the sheet stays open", applied.isEmpty())
        }
    }

    @Test fun a_countdown_past_its_time_only_waits_for_the_track() {
        snapshot = playing(countdown(minutes = 0).copy(finishCurrentTrack = true, waitingForTrackEnd = true))
        show()
        node("status").assertTextEquals(string(R.string.sleep_timer_status_waiting))
        node("finish-track").performScrollTo().assertIsNotEnabled()
        node("off").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("cancel"), sent) }
    }

    @Test fun without_a_timer_there_is_nothing_to_turn_off() {
        show()
        compose.onAllNodesWithTag("vesqen.sleep-timer.off").assertCountEquals(0)
        compose.onAllNodesWithTag("vesqen.sleep-timer.status").assertCountEquals(0)
    }

    @Test fun a_custom_time_outside_the_range_cannot_be_started() {
        show()
        node("custom").performScrollTo().performClick()
        node("custom.minutes").performTextReplacement("0")
        node("custom.start").assertIsNotEnabled()
        node("custom.minutes").performTextReplacement("100")
        node("custom.start").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("start ${100 * 60_000L} false"), sent) }
    }

    @Test fun a_custom_time_can_be_typed_over_at_once() {
        show()
        node("custom").performScrollTo().performClick()
        node("custom.minutes").assertIsFocused().performTextInput("25")
        node("custom.start").performClick()
        compose.runOnIdle { assertEquals(listOf("start ${25 * 60_000L} false"), sent) }
    }

    @Test fun while_playback_connects_nothing_can_be_chosen() {
        snapshot = playing().copy(canSetSleepTimer = false)
        show()
        node("connecting").assertExists()
        node("30").assertIsNotEnabled()
    }

    @Test fun a_queue_that_has_not_started_says_so_instead_of_failing() {
        snapshot = playing().copy(sleepTimerNeedsPlayback = true)
        show()
        node("needs-playback").assertExists()
        node("30").assertIsNotEnabled()
        // A stored preference; it does not wait for the service.
        node("finish-track").assertIsEnabled()
        compose.runOnIdle { snapshot = playing() }
        node("30").assertIsEnabled()
        compose.onAllNodesWithTag("vesqen.sleep-timer.needs-playback").assertCountEquals(0)
    }

    @Test fun every_row_can_be_reached_and_touched_at_200_percent_text() {
        snapshot = playing(countdown(minutes = 20))
        show(fontScale = 2f)
        (listOf("off", "after-track", "15", "30", "45", "60", "custom", "finish-track")).forEach { tag ->
            node(tag).performScrollTo().assertHeightIsAtLeast(48.dp)
        }
    }

    private fun show(fontScale: Float = 1f) = compose.setContent {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            VesqenTheme {
                SleepTimerSheet(
                    snapshot = snapshot,
                    actions = SleepTimerActions(
                        start = { duration, finish -> sent += "start $duration $finish"; accepts },
                        pauseAfterTrack = { entry -> sent += "after $entry"; accepts },
                        cancel = { sent += "cancel"; accepts },
                    ),
                    onApplied = { applied += it },
                    onDismiss = {},
                )
            }
        }
    }

    private fun node(tag: String) = compose.onNodeWithTag("vesqen.sleep-timer.$tag")
    private fun string(id: Int) = compose.activity.getString(id)
    private fun minutes(id: Int, count: Int) = compose.activity.resources.getQuantityString(id, count, count)

    private fun countdown(minutes: Int) = SleepTimerState(
        mode = SleepTimerMode.COUNTDOWN,
        deadlineElapsedRealtimeMs = SystemClock.elapsedRealtime() + minutes * 60_000L,
        revision = 1,
    )

    private fun playing(timer: SleepTimerState = SleepTimerState()) = PlaybackSnapshot(
        isControllerReady = true,
        canSetSleepTimer = true,
        isPlaying = true,
        trackId = 1,
        queueEntryId = "entry",
        sleepTimer = timer,
    )
}
