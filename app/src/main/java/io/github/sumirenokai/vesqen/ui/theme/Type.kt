package io.github.sumirenokai.vesqen.ui.theme

import android.os.Build
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.sumirenokai.vesqen.R

// Instrument Sans ships as one variable file; selecting its weight axis is still experimental in
// Compose. Without it every weight would render the default 400 instance or a synthetic bold.
@OptIn(ExperimentalTextApi::class)
private fun instrumentSans(weight: Int) = Font(
    R.font.instrument_sans,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Body, labels and data. Chinese falls back to the system sans (B spec §3). */
internal val InstrumentSans = FontFamily(
    instrumentSans(400),
    instrumentSans(500),
    instrumentSans(600),
    instrumentSans(700),
)

/** Latin-only serif, including the italic used for "Liner notes". */
internal val InstrumentSerif = FontFamily(
    Font(R.font.instrument_serif_regular),
    Font(R.font.instrument_serif_italic, style = FontStyle.Italic),
)

/** Times, counts and measured values: proportional sans with tabular figures, not monospace. */
val VesqenDataStyle = TextStyle(
    fontFamily = InstrumentSans,
    fontWeight = FontWeight.Medium,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    fontFeatureSettings = "tnum",
)

/**
 * Titles use Instrument Serif with the system serif as fallback, so Chinese titles use the
 * phone's Songti when it has one and its default CJK face otherwise. Android 8–9 cannot name a
 * fallback family for a custom font, so Chinese titles there use the system sans.
 */
@Composable
internal fun rememberTitleSerif(): FontFamily {
    val resources = LocalContext.current.resources
    return remember(resources) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val font = android.graphics.fonts.Font.Builder(resources, R.font.instrument_serif_regular).build()
            val family = android.graphics.fonts.FontFamily.Builder(font).build()
            FontFamily(
                Typeface(
                    android.graphics.Typeface.CustomFallbackBuilder(family)
                        .setSystemFallback("serif")
                        .build(),
                ),
            )
        } else {
            InstrumentSerif
        }
    }
}

/** The title serif, provided by VesqenTheme. Read it through [serif]. */
internal val LocalVesqenSerif = staticCompositionLocalOf<FontFamily> { InstrumentSerif }

/**
 * Serif is only for page titles and header-size names: the track title in Now, album, artist and
 * playlist page headers and the track details title (owner decisions, 2026-10-10 and 2026-10-16).
 * Names at list size, group headings, dialogs, buttons, status titles and numbers stay sans, so a
 * row never mixes the condensed serif, Songti and sans. Names use this regular serif; page titles
 * use [pageTitle].
 */
@Composable
fun TextStyle.serif(): TextStyle = copy(fontFamily = LocalVesqenSerif.current, fontWeight = FontWeight.Normal)

/**
 * Noto Serif SemiBold cut down to printable ASCII and the characters of the page titles listed in
 * tools/title_font_strings.txt (tools/subset_title_font.py): the SC cut in res/font, the TC cut in
 * res/font-b+zh+Hant and the JP cut in res/font-ja. Other characters fall back to the system font.
 *
 * Loaded through the current resources rather than as a Compose resource font: Compose caches
 * those for the whole process by resource id, so after the app language changes the titles would
 * keep the previous language's cut.
 */
@Composable
internal fun rememberPageTitleSerif(): FontFamily {
    val resources = LocalResources.current
    val locales = LocalConfiguration.current.locales
    return remember(resources, locales) { FontFamily(Typeface(resources.getFont(R.font.title_serif_semibold))) }
}

/** The page-title serif, provided by VesqenTheme. Read it through [pageTitle]. */
internal val LocalVesqenPageTitle = staticCompositionLocalOf<FontFamily> {
    FontFamily(Font(R.font.title_serif_semibold, FontWeight.SemiBold))
}

/**
 * Page titles (Library, Chain, Settings and the pages opened from them) are semibold serif in every
 * language, so they read as titles above the regular serif names (owner decision, 2026-10-10).
 * Keeps the caller's size.
 */
@Composable
fun TextStyle.pageTitle(): TextStyle = copy(fontFamily = LocalVesqenPageTitle.current, fontWeight = FontWeight.SemiBold)

/**
 * For one-line top-level titles at the display size (displayMedium, 32 sp): steps down to the
 * compact size (headlineSmall, 22 sp) when the word does not fit beside the actions, as Japanese
 * ライブラリ does on a 360 dp phone. Pass it only at the display size; it would enlarge a compact
 * title.
 */
val TopLevelTitleAutoSize: TextAutoSize = LargestFirstAutoSize(minFontSize = 22.sp, maxFontSize = 32.sp, stepSize = 1.sp)

/**
 * [TextAutoSize.StepBased] that tries [maxFontSize] first. The step search lays text out five or
 * six times even when it fits at the largest size, as page titles and Chain's pinned readings
 * almost always do, and opening a page runs it in the frame before the transition starts (#50).
 * Text that fits gets [maxFontSize]; other text gets the step search's size. (The step search
 * counts its steps in pixels, so above font scale 1.0 it can stop just below [maxFontSize] even
 * when that fits.)
 */
internal data class LargestFirstAutoSize(
    val minFontSize: TextUnit,
    val maxFontSize: TextUnit,
    val stepSize: TextUnit,
) : TextAutoSize {
    private val search = TextAutoSize.StepBased(minFontSize, maxFontSize, stepSize)

    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit =
        if (performLayout(constraints, text, maxFontSize).fits()) maxFontSize
        else with(search) { getFontSize(constraints, text) }
}

/** The overflow test of Compose's StepBased (foundation 1.10): clipped text, or a cut-off ellipsis. */
private fun TextLayoutResult.fits(): Boolean = when {
    layoutInput.overflow == TextOverflow.Clip || layoutInput.overflow == TextOverflow.Visible ->
        !didOverflowWidth && !didOverflowHeight
    lineCount == 0 -> true
    lineCount == 1 -> !isLineEllipsized(0)
    layoutInput.overflow == TextOverflow.Ellipsis -> !isLineEllipsized(lineCount - 1)
    // Start and middle ellipses only apply to one line; on more lines the text is clipped.
    else -> !didOverflowWidth && !didOverflowHeight
}

// The display styles are the serif big names and, through [pageTitle], page titles; headline and
// title styles are sans.
@Composable
internal fun rememberVesqenTypography(serif: FontFamily): Typography {
    return remember(serif) {
        fun title(size: Int, lineHeight: Int) = TextStyle(
            fontFamily = serif,
            fontWeight = FontWeight.Normal,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
        )
        fun sans(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
            fontFamily = InstrumentSans,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
        )
        Typography(
            displayLarge = title(34, 38),
            displayMedium = title(32, 38),
            displaySmall = title(28, 31),
            // One size for page and sheet titles; Material's dialogs take the small one of the three.
            headlineLarge = sans(22, 28, FontWeight.Medium),
            headlineMedium = sans(22, 28, FontWeight.Medium),
            headlineSmall = sans(22, 28, FontWeight.Medium),
            titleLarge = sans(19, 24, FontWeight.Medium),
            titleMedium = sans(17, 22, FontWeight.Medium),
            titleSmall = sans(15, 20, FontWeight.SemiBold),
            bodyLarge = sans(16, 24),
            bodyMedium = sans(15, 23),
            bodySmall = sans(13, 19),
            labelLarge = sans(15, 20, FontWeight.SemiBold),
            labelMedium = sans(12, 16, FontWeight.SemiBold).copy(letterSpacing = .06.em),
            // Eyebrows. Latin callers upper-case the text; Chinese keeps case and spacing only.
            labelSmall = sans(12, 16, FontWeight.Medium).copy(letterSpacing = .14.em),
        )
    }
}
