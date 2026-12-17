package io.github.sumirenokai.vesqen.ui.components

import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.LocaleList as PlatformLocaleList
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.StrictUsbQuality
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The title and the line under it are whole in every script up to 150 % text; above that only the title
 * shows. Chinese and Japanese characters come from the phone's own font, whose lines are taller than
 * those of Instrument Sans.
 *
 * Positions are read before clipping, and the ink is measured with the typeface the line uses: a line
 * cut off by the capsule would otherwise report only the part that is still visible.
 */
class MiniPlayerTextUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private data class Sample(val language: String, val title: String, val artist: String, val notStrict: Boolean = false)

    private var sample by mutableStateOf(Samples.first())
    private var width by mutableStateOf(380.dp)
    private var fontScale by mutableStateOf(1f)

    @Test fun bothLinesAreWholeAtDefaultText() = assertLinesAreWhole(fontScale = 1f)

    @Test fun bothLinesAreWholeAt120PercentText() = assertLinesAreWhole(fontScale = 1.2f)

    @Test fun bothLinesAreWholeAt130PercentText() = assertLinesAreWhole(fontScale = 1.3f)

    @Test fun bothLinesAreWholeAt150PercentText() = assertLinesAreWhole(fontScale = 1.5f)

    @Test fun onlyTheTitleShowsAt200PercentText() = assertLinesAreWhole(fontScale = 2f, titleOnly = true)

    /**
     * The notice says the track is not bit-perfect. Cut off before its negation it would say the opposite, so
     * the negation shows on the narrowest window too, and the whole notice from 360 dp up.
     */
    @Test
    fun theOutputNoticeNeverLosesItsNegation() {
        showMiniPlayer()
        for (notice in Samples.filter { it.notStrict }) for (window in listOf(320, 360, 411)) for (scale in listOf(1f, 1.3f, 1.5f)) {
            // The capsule keeps 16 dp to each side of the window.
            compose.runOnIdle { sample = notice; width = window.dp - 32.dp; fontScale = scale }
            val layout = lines().last().second
            val shown = layout.layoutInput.text.substring(0, layout.getLineEnd(0, visibleEnd = true))
            val what = "${notice.language} at $window dp and ${(scale * 100).toInt()} % shows only \"$shown\""
            assertTrue(what, Negations.getValue(notice.language).containsMatchIn(shown))
            if (window >= 360) assertFalse(what, layout.isLineEllipsized(0))
        }
    }

    private fun assertLinesAreWhole(fontScale: Float, titleOnly: Boolean = false) {
        this.fontScale = fontScale
        showMiniPlayer()
        Samples.forEach { current ->
            compose.runOnIdle { sample = current }
            compose.onNodeWithTag("vesqen.mini-player").assertHeightIsEqualTo(64.dp)
            val lines = lines()
            val secondLine = if (current.notStrict) notStrictText(current.language) else current.artist
            assertEquals(
                "The lines shown",
                if (titleOnly) listOf(current.title) else listOf(current.title, secondLine),
                lines.map { (_, layout) -> layout.layoutInput.text.text },
            )
            lines.forEach { (node, layout) -> assertLineIsWhole(current.language, node, layout) }
            lines.zipWithNext { (title, _), (below, _) ->
                assertTrue("$secondLine starts ${title.bottom - below.top} px above the end of the title", title.bottom <= below.top)
            }
        }
    }

    private fun showMiniPlayer() {
        compose.setContent {
            key(sample, width, fontScale) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.Locales(LocaleList(sample.language)) then
                        DeviceConfigurationOverride.FontScale(fontScale),
                ) {
                    VesqenTheme(darkTheme = false) {
                        Box(Modifier.width(width)) {
                            MiniPlayer(
                                snapshot = PlaybackSnapshot(
                                    isControllerReady = true,
                                    trackId = 1,
                                    title = sample.title,
                                    artist = sample.artist,
                                    usbOutputStatus = UsbOutputStatus(
                                        playbackQuality = StrictUsbQuality.entries.first().takeIf { sample.notStrict },
                                    ),
                                ),
                                currentTrack = null, onOpenNow = {}, onPrevious = {}, onPlayPause = {}, onNext = {},
                            )
                        }
                    }
                }
            }
        }
    }

    private fun assertLineIsWhole(language: String, node: SemanticsNode, layout: TextLayoutResult) {
        val what = "$language ${layout.layoutInput.text}"
        val area = compose.onNodeWithTag("vesqen.mini-player.open-now").fetchSemanticsNode()
        assertTrue("$what starts ${area.top - node.top} px above its area", node.top >= area.top)
        assertTrue("$what ends ${node.bottom - area.bottom} px below its area", node.bottom <= area.bottom)
        val ink = layout.ink(language)
        val top = layout.firstBaseline + ink.top
        val bottom = layout.firstBaseline + ink.bottom
        assertTrue("$what starts ${-top} px above its line", top >= 0)
        assertTrue("$what ends ${bottom - node.size.height} px below its line", bottom <= node.size.height)
    }

    /** The drawn part of the text, measured from its baseline. */
    private fun TextLayoutResult.ink(language: String): Rect {
        val style = layoutInput.style
        val paint = Paint().apply {
            typeface = layoutInput.fontFamilyResolver.resolve(
                style.fontFamily,
                style.fontWeight ?: FontWeight.Normal,
                style.fontStyle ?: FontStyle.Normal,
                style.fontSynthesis ?: FontSynthesis.All,
            ).value as Typeface
            textSize = with(layoutInput.density) { style.fontSize.toPx() }
            textLocales = PlatformLocaleList.forLanguageTags(language)
        }
        val text = layoutInput.text.text
        return Rect().also { paint.getTextBounds(text, 0, text.length, it) }
    }

    private fun lines(): List<Pair<SemanticsNode, TextLayoutResult>> {
        val found = compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                hasAnyAncestor(hasTestTag("vesqen.mini-player")),
            useUnmergedTree = true,
        )
        return found.fetchSemanticsNodes().mapIndexed { index, node ->
            val layouts = mutableListOf<TextLayoutResult>()
            found[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            node to layouts.single()
        }
    }

    private fun notStrictText(language: String): String {
        val configuration = Configuration(compose.activity.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(language))
        return compose.activity.createConfigurationContext(configuration).getString(R.string.mini_player_track_not_strict)
    }

    private val SemanticsNode.top: Float get() = positionInRoot.y
    private val SemanticsNode.bottom: Float get() = positionInRoot.y + size.height

    private companion object {
        val Negations = mapOf(
            "en" to Regex("\\bnot\\b", RegexOption.IGNORE_CASE),
            "zh-CN" to Regex("未"),
            "zh-Hant" to Regex("未"),
            "ja" to Regex("非"),
        )
        val Samples = listOf(
            Sample("en", "Dawn Signal", "Mori"),
            Sample("zh-CN", "黎明的信号", "森林乐队"),
            Sample("zh-Hant", "黎明的訊號", "森林樂團"),
            Sample("ja", "夜明けの信号", "森のバンド"),
            // Descenders beside Chinese and Japanese characters, short and too long for the capsule: a line
            // that ends in an ellipsis is clipped to its own height.
            Sample("zh-CN", "黎明 Gypsy", "森林 Jpgq"),
            Sample("zh-CN", "Gypsy 黎明的信号与漫长的夜晚以及远方", "Jpgq 森林乐队与漫长的夜晚以及远方的朋友们合作演出"),
            Sample("ja", "Gypsy 夜明けの信号と長い夜と遠い街", "Jpgq 森のバンドと長い夜と遠い街の友人たちによる演奏"),
            // The output notice takes the artist's place.
            Sample("en", "Dawn Signal", "Mori", notStrict = true),
            Sample("zh-CN", "黎明的信号", "森林乐队", notStrict = true),
            Sample("zh-Hant", "黎明的訊號", "森林樂團", notStrict = true),
            Sample("ja", "夜明けの信号", "森のバンド", notStrict = true),
        )
    }
}
