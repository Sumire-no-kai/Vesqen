package io.github.sumirenokai.vesqen.ui.screens

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.ui.theme.VesqenMotionPolicy
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #491: a long title in Now left a third of its line blank between its end and its next start, and rested
 * for only 1.2 s at its start. This looks at the pixels of a real activity, because the Compose test rule's clock
 * does not move a marquee.
 */
class NowTitleScrollUiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun aLongTitleRestsAtItsStartAndItsLoopLeavesNoLargeBlank() = withTitle(LongTitle) { scenario, density ->
        val line = titleLine(LongTitle)
        // The title's own width: 24 dp page margins in a 360 dp window. The fades lie outside it.
        val left = (24 * density).toInt()
        val right = (336 * density).toInt()
        val atRest = settledInk(line, left, right)
        assertTrue("The first character starts at the margin", atRest.indexOf(true) < 8 * density)
        var moved = false
        var restStart: Long? = null
        var restEnd: Long? = null
        var widestBlank = 0
        // One loop is the title's 408 dp and the gap at 30 dp/s; then it rests at its start again.
        val started = SystemClock.uptimeMillis()
        while (restEnd == null && SystemClock.uptimeMillis() - started < 30_000) {
            val ink = inkColumns(line, left, right)
            val now = SystemClock.uptimeMillis()
            widestBlank = maxOf(widestBlank, widestBlank(ink))
            val resting = ink.indices.count { ink[it] != atRest[it] } <= ink.size / 20
            when {
                !resting && restStart != null -> restEnd = now
                !resting -> moved = true
                moved && restStart == null -> restStart = now
            }
        }
        assertTrue("The title did not scroll", moved)
        val rest = requireNotNull(restEnd) { "The title did not come back and start again" } - restStart!!
        assertTrue("The title rested at its start for $rest ms between two loops", rest >= 2_000)
        val blankDp = widestBlank / density
        assertTrue("$blankDp dp of the title's line were blank", blankDp in 32f..60f)
        assertEquals("The activity is still in front", Lifecycle.State.RESUMED, scenario.state)
    }

    @Test
    fun aScrollingTitleDoesNotRecompose() = withTitle(LongTitle) { scenario, density ->
        val line = titleLine(LongTitle)
        val recomposer = windowRecomposer(scenario)
        val before = settledInk(line, (24 * density).toInt(), (336 * density).toInt())
        SystemClock.sleep(4_000)
        val changes = recomposer.changeCount
        SystemClock.sleep(3_000)
        assertEquals("Compositions changed while the title scrolled", changes, recomposer.changeCount)
        val after = inkColumns(line, (24 * density).toInt(), (336 * density).toInt())
        assertTrue("The title did not scroll", before.indices.any { before[it] != after[it] })
    }

    @Test
    fun aShortTitleStaysCentredAndStill() = withTitle(ShortTitle) { _, density ->
        val line = titleLine(ShortTitle)
        val width = (360 * density).toInt()
        val first = settledInk(line, 0, width)
        val start = first.indexOf(true)
        val end = first.lastIndexOf(true)
        assertTrue("$ShortTitle is centred: $start..$end of $width", abs(start - (width - 1 - end)) <= 4 * density)
        SystemClock.sleep(4_000)
        assertTrue("$ShortTitle moved", first.contentEquals(inkColumns(line, 0, width)))
    }

    private fun withTitle(title: String, check: (ActivityScenario<ComponentActivity>, Float) -> Unit) {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            var density = 1f
            scenario.onActivity { activity ->
                density = activity.resources.displayMetrics.density
                activity.setContent {
                    VesqenTheme(darkTheme = false) {
                        Box(Modifier.width(360.dp).fillMaxHeight()) {
                            NowScreen(
                                snapshot = PlaybackSnapshot(
                                    isControllerReady = true, isPlaying = true, trackId = 7, title = title,
                                    artist = "Artist", album = "Album", durationMs = 180_000, queueSize = 1,
                                ),
                                currentTrack = null, artworkTrack = null, onBackToLibrary = {}, onOpenChain = {},
                                onCyclePlaybackOrder = {}, onPrevious = {}, onPlayPause = {}, onNext = {},
                                onSeek = { _, _ -> }, onPlayQueueIndex = {}, onRemoveQueueItem = {},
                                onMoveQueueItem = { _, _ -> }, onClearQueue = {},
                                onToggleOrientation = {}, showOrientationToggle = false, isLandscape = false,
                                motionPolicy = VesqenMotionPolicy(reduceMotion = false),
                            )
                        }
                    }
                }
            }
            check(scenario, density)
        }
    }

    /** The title's place on screen, from its accessibility node; its width may reach past the screen. */
    private fun titleLine(title: String): Rect {
        val started = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() - started < 10_000) {
            val bounds = instrumentation.uiAutomation.rootInActiveWindow?.let { find(it, title) }
                ?.let { Rect().also(it::getBoundsInScreen) }
            if (bounds != null && bounds.height() > 0) return bounds
            SystemClock.sleep(20)
        }
        error("The title is not on the screen")
    }

    /** Compose's nodes do not answer the framework's search by text. */
    private fun find(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? =
        if (node.text?.toString() == text) node
        else (0 until node.childCount).firstNotNullOfOrNull { index -> node.getChild(index)?.let { find(it, text) } }

    /** Which columns of the title's line differ from the page behind it. */
    private fun inkColumns(line: Rect, left: Int, right: Int): BooleanArray {
        val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        val band = screen.copy(Bitmap.Config.ARGB_8888, false)
        val width = right - left
        val pixels = IntArray(width * line.height())
        band.getPixels(pixels, 0, width, left, line.top, width, line.height())
        fun light(pixel: Int) = (pixel shr 16 and 0xff) + (pixel shr 8 and 0xff) + (pixel and 0xff)
        val page = light(band.getPixel(2, line.top))
        return BooleanArray(width) { x -> (0 until line.height()).any { y -> abs(light(pixels[y * width + x]) - page) > 150 } }
    }

    /** The line once the activity's opening transition is over: two looks in a row agree. */
    private fun settledInk(line: Rect, left: Int, right: Int): BooleanArray {
        var previous = inkColumns(line, left, right)
        repeat(20) {
            SystemClock.sleep(50)
            val ink = inkColumns(line, left, right)
            if (ink.any { it } && ink.contentEquals(previous)) return ink
            previous = ink
        }
        error("The title did not settle")
    }

    private fun widestBlank(ink: BooleanArray): Int {
        var widest = 0
        var run = 0
        ink.forEach { drawn ->
            run = if (drawn) 0 else run + 1
            widest = maxOf(widest, run)
        }
        return widest
    }

    /** The window recomposer is created when the ComposeView attaches, after setContent returns. */
    private fun windowRecomposer(scenario: ActivityScenario<ComponentActivity>): Recomposer {
        var found: Recomposer? = null
        scenario.onActivity {
            found = it.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                ?.findViewTreeCompositionContext() as? Recomposer
        }
        return requireNotNull(found)
    }

    private companion object {
        /** Twelve full-width characters, 408 dp at 34 sp, without spaces, so every wide blank is the loop's. */
        const val LongTitle = "夜航船驶过旧港灯塔的晚上"
        const val ShortTitle = "夜航灯"
    }
}
