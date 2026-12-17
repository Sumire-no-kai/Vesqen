package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.formatKilohertz
import io.github.sumirenokai.vesqen.playback.DsdConversion
import io.github.sumirenokai.vesqen.playback.DsdConversionSettings
import io.github.sumirenokai.vesqen.playback.DsdOutputRateMode
import io.github.sumirenokai.vesqen.playback.OfficialMixerApiSupport
import io.github.sumirenokai.vesqen.playback.UsbOutputFailure
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.playback.dsdOutputRate
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** #249: the Audio output page's DSD settings and the strict status it took over from Settings. */
class AudioOutputScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before @After
    fun clearSettings() {
        context.getSharedPreferences("dsd_conversion", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun show(
        status: UsbOutputStatus = UsbOutputStatus(),
        width: () -> Int? = { null },
        fontScale: () -> Float = { 1f },
        onOpenPremium: (() -> Unit)? = null,
    ): DsdConversionSettings {
        val settings = DsdConversionSettings(context)
        compose.setContent {
            // A requested width always fits, so the wide layouts run on a phone too.
            val windowWidth = LocalWindowInfo.current.containerSize.width.toFloat()
            val density = width()?.let { minOf(LocalDensity.current.density, windowWidth / it) } ?: LocalDensity.current.density
            CompositionLocalProvider(
                LocalDsdConversionSettings provides settings,
                LocalDensity provides Density(density, fontScale()),
            ) {
                VesqenTheme(darkTheme = false) {
                    Box(width()?.let { Modifier.width(it.dp) } ?: Modifier) {
                        AudioOutputScreen(outputStatus = status, onSetUsbOutputMode = {}, onBack = {}, onOpenPremium = onOpenPremium)
                    }
                }
            }
        }
        return settings
    }

    @Test fun theGainSwitchRevealsASliderThatSpeaksItsValue() {
        val settings = show()
        compose.onNodeWithTag("vesqen.audio-output.dsd-gain-level").assertDoesNotExist()
        compose.onNodeWithTag("vesqen.audio-output.dsd-gain").performScrollTo().performClick()
        compose.onNodeWithTag("vesqen.audio-output.dsd-gain").assertIsOn()
        compose.onNodeWithTag("vesqen.audio-output.dsd-gain-level")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(context.getString(R.string.settings_dsd_gain_level))))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, context.getString(R.string.usb_volume_state, dsdGainNumber(3f))))
        compose.runOnIdle { assertEquals(DsdConversion(gainDb = 3f), settings.conversion()) }
    }

    @Test fun theOutputRateIsAChoiceOfTwo() {
        val settings = show()
        compose.onNodeWithTag("vesqen.audio-output.dsd-rate.uniform").performScrollTo().assertIsSelected()
        compose.onNodeWithTag("vesqen.audio-output.dsd-rate.multiple").performScrollTo().performClick()
        compose.onNodeWithTag("vesqen.audio-output.dsd-rate.multiple").assertIsSelected()
        compose.runOnIdle { assertEquals(DsdOutputRateMode.MULTIPLE, settings.values.value.rateMode) }
    }

    /** #496: each option says, for every DSD rate and family, what the conversion rule makes of it. */
    @Test fun eachRateOptionStatesWhatTheConversionRuleDoes() {
        show()
        for ((mode, tag) in mapOf(
            DsdOutputRateMode.UNIFORM to "vesqen.audio-output.dsd-rate.uniform",
            DsdOutputRateMode.MULTIPLE to "vesqen.audio-output.dsd-rate.multiple",
        )) {
            val spoken = compose.onNodeWithTag(tag).performScrollTo().fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            for (multiple in listOf(64, 128, 256, 512)) {
                val (first, last) = dsdRateRows(mode).single { multiple in it.first..it.last }.let { it.first to it.last }
                val rates = if (first == last) "DSD$first" else context.getString(R.string.settings_dsd_rate_range_spoken, first, last)
                fun rate(hz: Int) = formatKilohertz(hz).replace(' ', '\u00A0')
                fun family(hz: Int) = context.getString(R.string.settings_dsd_rate_family, rate(hz))
                val expected = context.getString(
                    R.string.settings_dsd_rate_spoken, rates,
                    family(44_100), rate(dsdOutputRate(multiple * 44_100, mode)),
                    family(48_000), rate(dsdOutputRate(multiple * 48_000, mode)),
                )
                assertTrue("$mode DSD$multiple: $expected is not in $spoken", expected in spoken)
            }
        }
    }

    /** #496: beside the title's first line, however far the description below it grows. */
    @Test fun everyRadioMarkStaysBesideItsTitle() {
        val scale = mutableStateOf(1f)
        val width = mutableStateOf(360)
        show(width = { width.value }, fontScale = { scale.value })
        for (size in listOf(360 to 1f, 320 to 1f, 320 to 1.5f, 320 to 2f, 600 to 1f)) {
            compose.runOnIdle {
                width.value = size.first
                scale.value = size.second
            }
            for ((tag, title) in mapOf(
                "vesqen.settings.output.system" to R.string.settings_system_output,
                "vesqen.settings.output.strict-usb" to R.string.settings_strict_usb_output,
                "vesqen.audio-output.dsd-rate.uniform" to R.string.settings_dsd_rate_uniform,
                "vesqen.audio-output.dsd-rate.multiple" to R.string.settings_dsd_rate_multiple,
            )) {
                compose.onNodeWithTag("vesqen.audio-output").performScrollToNode(hasTestTag(tag))
                val inRow = hasAnyAncestor(hasTestTag(tag))
                val mark = compose.onNode(inRow and hasTestTag("vesqen.settings.radio-mark"), useUnmergedTree = true).fetchSemanticsNode()
                val text = compose.onNode(inRow and hasText(context.getString(title)), useUnmergedTree = true)
                val layouts = mutableListOf<TextLayoutResult>()
                text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val firstLine = (layouts.single().getLineTop(0) + layouts.single().getLineBottom(0)) / 2
                val offset = mark.positionInRoot.y + mark.size.height / 2f - (text.fetchSemanticsNode().positionInRoot.y + firstLine)
                val limit = 4 * mark.layoutInfo.density.density
                assertTrue("$tag at $size: the mark is $offset px from the first line", abs(offset) <= limit)
            }
        }
    }

    /** The whole row, table included, selects the option. */
    @Test fun aTapOnTheTableSelectsTheOption() {
        val settings = show()
        compose.onNodeWithTag("vesqen.audio-output.dsd-rate.multiple").performScrollTo()
            .performTouchInput { click(Offset(width * .6f, height * .9f)) }
        compose.runOnIdle { assertEquals(DsdOutputRateMode.MULTIPLE, settings.values.value.rateMode) }
    }

    /** #496: an unsupported phone is explained on the option itself, apart from what the pause switch covers. */
    @Test fun anUnsupportedPhoneIsExplainedOnTheStrictOption() {
        show(UsbOutputStatus(officialMixerApiSupport = OfficialMixerApiSupport("13", 33, mixerApiAvailable = false)))
        compose.onNodeWithTag("vesqen.settings.output.strict-usb").performScrollTo()
            .assertTextContains(context.getString(R.string.settings_strict_usb_platform_unavailable, "13", 33))
        compose.onNodeWithTag("vesqen.audio-output.pause-for-quality").performScrollTo()
            .assertTextContains(context.getString(R.string.usb_pause_for_quality_body))
    }

    /** Both modes play converted DSD, so the DSD settings stay adjustable under Strict USB too. */
    @Test fun strictOutputLeavesTheDsdSettingsAdjustable() {
        show(UsbOutputStatus(mode = UsbOutputMode.STRICT_BIT_PERFECT))
        compose.onNodeWithTag("vesqen.audio-output.dsd-gain").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("vesqen.audio-output.dsd-rate.multiple").performScrollTo().assertIsEnabled()
    }

    @Test fun anEndedTrialOffersProFeaturesInTheStrictStatus() {
        var opened = false
        show(
            UsbOutputStatus(mode = UsbOutputMode.STRICT_BIT_PERFECT, phase = UsbOutputPhase.FAILED, failure = UsbOutputFailure.TRIAL_ENDED),
            onOpenPremium = { opened = true },
        )
        compose.onNodeWithTag("vesqen.audio-output.open-premium").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
    }
}
