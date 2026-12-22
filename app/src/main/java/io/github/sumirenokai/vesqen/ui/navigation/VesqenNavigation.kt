package io.github.sumirenokai.vesqen.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.rememberVesqenMotionPolicy

/** The compact bar height before the system navigation inset is applied. */
internal val CompactNavigationBarContentHeight = 56.dp

/** The rail beside wide windows, before its side inset; destination layouts measure the width left beside it. */
internal val NavigationRailWidth = 96.dp

/** What the rail keeps clear of on its own side; a page beside the rail must not do so again. */
internal val NavigationRailSideInsets: WindowInsets
    @Composable get() = NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Start)

private val NavigationSelectionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

// The item's natural top-icon layout is taller than the 56 dp bar. Lifting the label and its mark
// keeps breathing room above the bottom edge when there is no gesture inset below the bar.
private val CompactNavigationLabelOffset = (-6).dp

// #212: the 56 dp bar holds an icon, one label line and its mark up to 120 % text. Larger settings
// keep the label at that size instead of cutting off the mark, and a larger label lifts a little more.
private const val CompactNavigationLabelMaxFontScale = 1.2f
private val CompactNavigationLabelLift = 10.dp

// The bar has room for the mark under one line of Instrument Sans: 0.97 em above the baseline, 0.25 em below.
// Chinese and Japanese labels use the phone's own font, whose lines are about a fifth taller and would push
// the mark out. By default Compose does not apply the line height to a single line; Tight holds taller fonts
// to it and leaves shorter ones as they are.
private val CompactNavigationLabelLineHeight = 1.22.em
private val CompactNavigationLabelLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
    mode = LineHeightStyle.Mode.Tight,
)

// The largest standard text size at which every label fits the rail's width on one line in all four
// languages. Owner decision, 2026-12-16; may be adjusted later.
private const val RailLabelMaxFontScale = 1.5f

// B · Paper & Sound §5: paper-nav ground with a top hairline, line icons, the selected item in
// ink at weight 600 with a 16 × 2 dp Moss mark under its label, and no pill indicator.
@Composable
fun VesqenNavigation(
    selectedDestination: VesqenDestination,
    onDestinationSelected: (VesqenDestination) -> Unit,
    useNavigationRail: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalVesqenColors.current
    if (useNavigationRail) {
        NavigationRail(
            // The side inset comes on top of the width: Material pads for it inside the rail, where a
            // cutout would take its space from the items.
            modifier = modifier
                .background(colors.navigation)
                .windowInsetsPadding(NavigationRailSideInsets)
                .width(NavigationRailWidth),
            containerColor = colors.navigation,
        ) {
            TopLevelDestinations.forEach { destination ->
                DestinationRailItem(
                    destination = destination,
                    selected = destination == selectedDestination,
                    onClick = { onDestinationSelected(destination) },
                )
            }
        }
    } else {
        ShortNavigationBar(
            modifier = modifier
                // Under the system's gesture bar or buttons too, not only as high as the items.
                .background(colors.navigation)
                .drawBehind {
                    drawLine(colors.hairline, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                }
                .navigationBarsPadding()
                .height(CompactNavigationBarContentHeight)
                .testTag("vesqen.navigation.compact"),
            containerColor = colors.navigation,
            contentColor = MaterialTheme.colorScheme.onSurface,
            windowInsets = WindowInsets(0, 0, 0, 0),
            arrangement = ShortNavigationBarArrangement.EqualWeight,
        ) {
            TopLevelDestinations.forEach { destination ->
                DestinationShortBarItem(
                    destination = destination,
                    selected = destination == selectedDestination,
                    onClick = { onDestinationSelected(destination) },
                )
            }
        }
    }
}

@Composable
private fun DestinationShortBarItem(
    destination: VesqenDestination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(destination.labelRes)
    ShortNavigationBarItem(
        modifier = Modifier.testTag(destination.testTag),
        selected = selected,
        onClick = onClick,
        icon = { DestinationIcon(destination, selected) },
        label = {
            val fontScale = LocalDensity.current.fontScale
            val labelFontScale = minOf(fontScale, CompactNavigationLabelMaxFontScale)
            Column(
                modifier = Modifier
                    .offset(y = CompactNavigationLabelOffset - CompactNavigationLabelLift * (labelFontScale - 1f))
                    // The item leaves 20 dp below its icon, a little less than a 120 % label and its mark
                    // need. The offset makes room for them, so the mark must not shrink to fit.
                    .wrapContentHeight(align = Alignment.Top, unbounded = true),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                val labelScale = labelFontScale / fontScale
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = (12 * labelScale).sp,
                        lineHeight = CompactNavigationLabelLineHeight,
                        lineHeightStyle = CompactNavigationLabelLineHeightStyle,
                        letterSpacing = 0.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                SelectionMark(destination, selected)
            }
        },
        iconPosition = NavigationItemIconPosition.Top,
        colors = ShortNavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSurface,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            selectedIndicatorColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

@Composable
private fun ColumnScope.DestinationRailItem(
    destination: VesqenDestination,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(destination.labelRes)
    NavigationRailItem(
        modifier = Modifier.testTag(destination.testTag),
        selected = selected,
        onClick = onClick,
        icon = { DestinationIcon(destination, selected) },
        label = {
            val fontScale = LocalDensity.current.fontScale
            val labelScale = minOf(fontScale, RailLabelMaxFontScale) / fontScale
            val style = LocalTextStyle.current
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = label,
                    style = style.copy(
                        fontSize = style.fontSize * labelScale,
                        lineHeight = style.lineHeight * labelScale,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    // No ellipsis: on Android 9 rounding makes the Japanese Library label up to 1 dp wider than
                    // the rail at some densities. Only its trailing letter spacing is outside; the word is whole.
                    overflow = TextOverflow.Visible,
                )
                SelectionMark(destination, selected)
            }
        },
        alwaysShowLabel = true,
        colors = NavigationRailItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSurface,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            indicatorColor = Color.Transparent,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    )
}

@Composable
private fun DestinationIcon(destination: VesqenDestination, selected: Boolean) {
    val motionPolicy = rememberVesqenMotionPolicy()
    val scale by animateFloatAsState(
        targetValue = if (selected && !motionPolicy.reduceMotion) 1.08f else 1f,
        animationSpec = tween(if (motionPolicy.reduceMotion) 0 else 180, easing = NavigationSelectionEasing),
        label = "vesqen.navigation-icon-scale",
    )
    Icon(
        imageVector = destination.icon,
        contentDescription = null,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    )
}

/** The Moss mark under the selected label. It always keeps its room, so choosing a tab moves nothing. */
@Composable
private fun SelectionMark(destination: VesqenDestination, selected: Boolean) {
    val motionPolicy = rememberVesqenMotionPolicy()
    val color by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = tween(if (motionPolicy.reduceMotion) 0 else 180, easing = NavigationSelectionEasing),
        label = "vesqen.navigation-mark",
    )
    Box(
        Modifier
            .size(width = 16.dp, height = 2.dp)
            .background(color, RoundedCornerShape(1.dp))
            .testTag("${destination.testTag}.mark"),
    )
}

private val VesqenDestination.icon: ImageVector
    get() = when (this) {
        VesqenDestination.LIBRARY -> Icons.Outlined.LibraryMusic
        VesqenDestination.NOW -> Icons.Outlined.PlayCircle
        VesqenDestination.SETTINGS -> Icons.Outlined.Settings
        VesqenDestination.CHAIN -> Icons.Outlined.AccountTree
        VesqenDestination.ABOUT -> Icons.Outlined.Info
        VesqenDestination.PRIVACY_POLICY -> Icons.Outlined.PrivacyTip
        VesqenDestination.LICENSES -> Icons.Outlined.Description
        VesqenDestination.USAGE_STATISTICS -> Icons.Outlined.BarChart
        VesqenDestination.DEVICE_REPORT -> Icons.Outlined.BugReport
        VesqenDestination.PREMIUM -> Icons.Outlined.WorkspacePremium
        VesqenDestination.AUDIO_OUTPUT -> Icons.Outlined.Tune
    }
