package io.github.sumirenokai.vesqen.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.sumirenokai.vesqen.library.LibraryBrowseMode
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotion
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** B §7: only a newly chosen tab brings its list in; a refresh or another transition does not. */
class LibraryTabEntranceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var mode by mutableStateOf(LibraryBrowseMode.SONGS)
    private var animated by mutableStateOf(true)
    private var refresh by mutableIntStateOf(0)
    private lateinit var entrance: Animatable<Float, AnimationVector1D>

    @Test fun the_first_list_is_there_at_once() {
        show()
        assertEquals(1f, entrance.value, 0f)
    }

    @Test fun a_new_tab_brings_its_list_in_over_450_ms() {
        show()
        choose(LibraryBrowseMode.ALBUMS)
        assertEquals("start", 0f, entrance.value, 0f)
        compose.mainClock.advanceTimeBy(VesqenMotion.TabChangeMillis / 3L)
        assertTrue("on its way: ${entrance.value}", entrance.value > 0f && entrance.value < 1f)
        compose.mainClock.advanceTimeBy(VesqenMotion.TabChangeMillis.toLong())
        assertEquals("end", 1f, entrance.value, 0f)
    }

    @Test fun a_refresh_moves_nothing() {
        show()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { refresh++ }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(1f, entrance.value, 0f)
    }

    @Test fun another_transition_brings_the_list_in_alone() {
        animated = false
        show()
        choose(LibraryBrowseMode.ALBUMS)
        assertEquals(1f, entrance.value, 0f)
    }

    @Test fun reduced_motion_switches_directly() {
        show(reduceMotion = true)
        choose(LibraryBrowseMode.ALBUMS)
        assertEquals(1f, entrance.value, 0f)
    }

    private fun show(reduceMotion: Boolean = false) {
        compose.setContent {
            refresh
            entrance = rememberTabEntrance(mode, animated, VesqenMotionPolicy(reduceMotion))
        }
        compose.waitForIdle()
    }

    private fun choose(next: LibraryBrowseMode) {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { mode = next }
        compose.mainClock.advanceTimeByFrame()
    }
}
