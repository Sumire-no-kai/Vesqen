package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.LibraryScanState
import io.github.sumirenokai.vesqen.library.LibrarySource
import io.github.sumirenokai.vesqen.library.LibrarySourceKind
import io.github.sumirenokai.vesqen.library.StorageScan
import io.github.sumirenokai.vesqen.library.StorageScanAccess
import io.github.sumirenokai.vesqen.playback.UnplayableTrackSettings
import io.github.sumirenokai.vesqen.playback.UsbOutputFailure
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.ui.LocalStorageScan
import io.github.sumirenokai.vesqen.ui.LocalUnplayableTrackSettings
import io.github.sumirenokai.vesqen.ui.storageScanPermissionOffText
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** #495: the Settings page's groups, its switch descriptions and the states that replace them. */
class SettingsScreenUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scanPreferences = context.getSharedPreferences("settings_screen_test_scan", Context.MODE_PRIVATE)

    @After fun clearPreferences() {
        scanPreferences.edit().clear().commit()
        context.getSharedPreferences("unplayable_tracks", 0).edit().clear().commit()
    }

    private var chainOpened = 0

    private fun show(
        status: UsbOutputStatus = UsbOutputStatus(),
        scanEnabled: Boolean = false,
        scanAccess: StorageScanAccess = StorageScanAccess.GRANTED,
        source: LibrarySource? = null,
        scanning: Boolean = false,
        language: () -> String = { "en" },
        widthDp: Int? = null,
        fontScale: () -> Float = { 1f },
    ) {
        scanPreferences.edit().putBoolean("enabled", scanEnabled).commit()
        val scan = StorageScan(scanPreferences, access = { scanAccess }, volumes = { emptyList() })
        val unplayable = UnplayableTrackSettings(context)
        compose.setContent {
            val configuration = Configuration(LocalConfiguration.current).apply {
                setLocale(Locale.forLanguageTag(language()))
                this.fontScale = fontScale()
            }
            val localized = ContextThemeWrapper(compose.activity, 0).apply { applyOverrideConfiguration(configuration) }
            val density = LocalDensity.current.density
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides configuration,
                LocalDensity provides Density(density, fontScale()),
                LocalStorageScan provides scan,
                LocalUnplayableTrackSettings provides unplayable,
            ) {
                VesqenTheme(darkTheme = false) {
                    Box(if (widthDp == null) Modifier else Modifier.width(widthDp.dp).height(600.dp)) {
                        SettingsScreen(
                            outputStatus = status,
                            onOpenPlaybackChain = { chainOpened++ },
                            onImportVerificationRegistry = {},
                            onOpenAbout = {},
                            versionName = "2.0.0",
                            storageSource = source,
                            storageScanning = scanning,
                        )
                    }
                }
            }
        }
    }

    private fun row(tag: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("vesqen.settings").performScrollToNode(hasTestTag(tag))
        return compose.onNodeWithTag(tag)
    }

    private fun count(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun thePlaybackChainSitsInPlaybackOutputAboveTheSkipSwitch() {
        show()
        val group = row("vesqen.settings.section.playback-output").fetchSemanticsNode().boundsInRoot
        val chain = compose.onNodeWithTag("vesqen.settings.playback-chain").fetchSemanticsNode().boundsInRoot
        val output = compose.onNodeWithTag("vesqen.settings.audio-output").fetchSemanticsNode().boundsInRoot
        val skip = compose.onNodeWithTag("vesqen.settings.skip-unplayable").fetchSemanticsNode().boundsInRoot
        assertTrue("$chain is outside $group", chain.top >= group.top && chain.bottom <= group.bottom)
        assertTrue("order: $output, $chain, $skip", output.bottom <= chain.top && chain.bottom <= skip.top)
        assertEquals("the one-row group is gone", 0, count("vesqen.settings.section.audio-proof"))
        compose.onNodeWithTag("vesqen.settings.playback-chain").performClick()
        compose.runOnIdle { assertEquals(1, chainOpened) }
    }

    /** At 360 dp and default text: Chinese two lines, English and Japanese three. */
    @Test fun switchDescriptionsStayShortInEveryLanguage() {
        val language = mutableStateOf("en")
        show(language = { language.value }, widthDp = 360)
        for ((tag, limit) in listOf("zh-CN" to 2, "zh-Hant" to 2, "en" to 3, "ja" to 3)) {
            compose.runOnIdle { language.value = tag }
            for ((row, text) in SwitchDescriptions) {
                row(row)
                val layout = layoutOf(string(tag, text))
                assertTrue("$tag $row takes ${layout.lineCount} lines", layout.lineCount <= limit)
            }
        }
    }

    @Test fun largeTextOnANarrowPhoneWrapsTheDescriptionsWhole() {
        val language = mutableStateOf("en")
        show(language = { language.value }, widthDp = 320, fontScale = { 2f })
        for (tag in listOf("zh-CN", "zh-Hant", "en", "ja")) {
            compose.runOnIdle { language.value = tag }
            for ((row, text) in SwitchDescriptions) {
                row(row)
                assertTrue("$tag $row is cut off", !layoutOf(string(tag, text)).hasVisualOverflow)
            }
        }
    }

    @Test fun aWithdrawnPermissionReplacesTheDescriptionAndOffersTheWayBack() {
        show(scanEnabled = true, scanAccess = StorageScanAccess.NEEDS_PERMISSION)
        row("vesqen.settings.storage-scan").assertIsOn().assertTextContains(string("en", storageScanPermissionOffText()))
        row("vesqen.settings.storage-scan.permission").assertHasClickAction()
            .assertTextContains(string("en", R.string.settings_full_scan_allow_again))
    }

    @Test fun aRunningScanSaysSo() {
        show(scanEnabled = true, source = storage(LibraryScanState.PAUSED), scanning = true)
        row("vesqen.settings.storage-scan").assertIsOn().assertTextContains(string("en", R.string.settings_full_scan_scanning))
    }

    @Test fun aPausedScanSaysSo() {
        show(scanEnabled = true, source = storage(LibraryScanState.PAUSED))
        row("vesqen.settings.storage-scan").assertIsOn().assertTextContains(string("en", R.string.library_source_paused))
    }

    @Test fun aPhoneWithoutTheScanSaysWhatToUseInstead() {
        show(scanAccess = StorageScanAccess.UNAVAILABLE)
        row("vesqen.settings.storage-scan").assertIsNotEnabled().assertIsOff()
            .assertTextContains(string("en", R.string.settings_full_scan_unavailable))
        assertEquals(0, count("vesqen.settings.storage-scan.permission"))
    }

    @Test fun aStrictStopStaysVisibleOnTheAudioOutputRow() {
        show(UsbOutputStatus(mode = UsbOutputMode.STRICT_BIT_PERFECT, phase = UsbOutputPhase.FAILED, failure = UsbOutputFailure.NO_USB_AUDIO_DEVICE))
        row("vesqen.settings.audio-output").assertHasClickAction()
            .assertTextContains(string("en", R.string.chain_strict_failed_title))
    }

    private fun storage(state: LibraryScanState) =
        LibrarySource(id = "storage", kind = LibrarySourceKind.STORAGE, displayName = "", scanState = state, trackCount = 12)

    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.single()
    }

    private fun string(language: String, id: Int): String = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
    ).getString(id)

    private companion object {
        val SwitchDescriptions = listOf(
            "vesqen.settings.skip-unplayable" to R.string.settings_skip_unplayable_body,
            "vesqen.settings.storage-scan" to R.string.settings_full_scan_body,
            "vesqen.settings.artist-split" to R.string.settings_artist_split_body,
        )
    }
}
