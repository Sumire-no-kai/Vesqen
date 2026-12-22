package io.github.sumirenokai.vesqen.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.formatKilohertz
import io.github.sumirenokai.vesqen.library.isSupportedDsdRate
import io.github.sumirenokai.vesqen.playback.DSD_MAX_GAIN_DB
import io.github.sumirenokai.vesqen.playback.DSD_MIN_GAIN_DB
import io.github.sumirenokai.vesqen.playback.DSD_GAIN_STEP_DB
import io.github.sumirenokai.vesqen.playback.DsdConversionSettings
import io.github.sumirenokai.vesqen.playback.DsdOutputRateMode
import io.github.sumirenokai.vesqen.playback.UsbOutputFailure
import io.github.sumirenokai.vesqen.playback.UsbOutputMode
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.playback.dsdGainStep
import io.github.sumirenokai.vesqen.playback.dsdOutputRate
import io.github.sumirenokai.vesqen.ui.LocalScreenOffKeepAlive
import io.github.sumirenokai.vesqen.ui.components.OutputStatusChip
import io.github.sumirenokai.vesqen.ui.components.PaperDialog
import io.github.sumirenokai.vesqen.ui.components.PaperDivider
import io.github.sumirenokai.vesqen.ui.components.ScrollableDialogBody
import io.github.sumirenokai.vesqen.ui.openBackgroundPowerSettings
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenDataStyle
import io.github.sumirenokai.vesqen.ui.theme.VesqenRadii
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import io.github.sumirenokai.vesqen.ui.theme.rememberVesqenMotionPolicy
import java.util.Locale
import kotlin.math.roundToInt

/** The DSD settings, provided by the activity; null where nothing provides them (tests, previews). */
internal val LocalDsdConversionSettings = staticCompositionLocalOf<DsdConversionSettings?> { null }

/**
 * Every output setting on one page (#249, owner 2026-11-26), opened from the Settings row and from
 * Now's output-mode dialog. The output modes, the strict status and the direct USB rows moved here
 * from Settings. The selected DSD conversion settings apply to both playback modes.
 */
@Composable
fun AudioOutputScreen(
    outputStatus: UsbOutputStatus,
    onSetUsbOutputMode: (UsbOutputMode) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    outputModeSelectionEnabled: Boolean = true,
    onExplainStrictUsbUnavailable: () -> Unit = {},
    onOpenPremium: (() -> Unit)? = null,
) {
    val preferences = LocalContext.current.getSharedPreferences(
        io.github.sumirenokai.vesqen.playback.USB_OUTPUT_PREFERENCES_NAME, android.content.Context.MODE_PRIVATE,
    )
    val key = io.github.sumirenokai.vesqen.playback.PAUSE_WHEN_NOT_STRICT
    var pauseWhenNotStrict by androidx.compose.runtime.remember(preferences) {
        androidx.compose.runtime.mutableStateOf(preferences.getBoolean(key, false))
    }
    val unsupportedPlatform = outputStatus.strictUnavailablePlatform
    val strictSelected = outputStatus.mode == UsbOutputMode.STRICT_BIT_PERFECT
    val motionMillis = rememberVesqenMotionPolicy().stateChangeMillis
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("vesqen.audio-output"),
            contentPadding = PaddingValues(bottom = VesqenSpacing.xl),
        ) {
            item {
                SettingsDetailHeader(stringResource(R.string.settings_audio_output), "vesqen.audio-output.back", onBack)
            }
            item {
                SettingsGroup(
                    title = stringResource(R.string.player_output_mode),
                    modifier = Modifier.testTag("vesqen.audio-output.section.output-mode"),
                    footer = {
                        if (!outputModeSelectionEnabled) SettingsNote(stringResource(R.string.playback_controls_connecting))
                        AnimatedVisibility(
                            visible = strictSelected || outputStatus.systemOutputBlocked,
                            enter = fadeIn(tween(motionMillis)) + expandVertically(tween(motionMillis)),
                            exit = fadeOut(tween(motionMillis)) + shrinkVertically(tween(motionMillis)),
                        ) {
                            OutputModeStatusBox(outputStatus, onOpenPremium, outputModeSelectionEnabled) {
                                onSetUsbOutputMode(UsbOutputMode.SYSTEM)
                            }
                        }
                    },
                ) {
                    Column(Modifier.selectableGroup().testTag("vesqen.settings.output-modes")) {
                        SettingsRadioRow(
                            title = stringResource(R.string.settings_system_output),
                            description = stringResource(R.string.settings_system_output_body),
                            selected = outputStatus.mode == UsbOutputMode.SYSTEM,
                            enabled = outputModeSelectionEnabled,
                            onClick = { onSetUsbOutputMode(UsbOutputMode.SYSTEM) },
                            modifier = Modifier.testTag("vesqen.settings.output.system"),
                        )
                        PaperDivider()
                        SettingsRadioRow(
                            title = stringResource(R.string.settings_strict_usb_output),
                            description = unsupportedPlatform?.let {
                                stringResource(R.string.settings_strict_usb_platform_unavailable, it.androidRelease, it.apiLevel)
                            } ?: stringResource(R.string.settings_strict_usb_output_summary),
                            selected = strictSelected,
                            enabled = outputModeSelectionEnabled && unsupportedPlatform == null,
                            onClick = { onSetUsbOutputMode(UsbOutputMode.STRICT_BIT_PERFECT) },
                            onUnavailableClick = onExplainStrictUsbUnavailable.takeIf {
                                outputModeSelectionEnabled && unsupportedPlatform != null
                            },
                            modifier = Modifier.testTag("vesqen.settings.output.strict-usb"),
                        )
                    }
                    PaperDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.usb_pause_for_quality),
                        description = stringResource(R.string.usb_pause_for_quality_body),
                        checked = pauseWhenNotStrict,
                        onCheckedChange = { enabled ->
                            preferences.edit().putBoolean(key, enabled).apply()
                            pauseWhenNotStrict = enabled
                        },
                        modifier = Modifier.testTag("vesqen.audio-output.pause-for-quality"),
                    )
                    if (outputStatus.directUsbAvailable) {
                        PaperDivider()
                        DirectUsbInformationRow()
                    }
                    if (strictSelected && outputStatus.directUsbAvailable) ScreenOffRows()
                }
            }
            item { DsdGainGroup() }
            item { DsdRateGroup() }
        }
    }
}

/** Off by default: DSD plays at its recorded level. On, a slider sets the gain. */
@Composable
private fun DsdGainGroup() {
    val settings = LocalDsdConversionSettings.current ?: return
    val values by settings.values.collectAsStateWithLifecycle()
    val motionMillis = rememberVesqenMotionPolicy().stateChangeMillis
    SettingsGroup(
        title = stringResource(R.string.settings_dsd_gain_group),
        modifier = Modifier.testTag("vesqen.audio-output.section.dsd-gain"),
    ) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_dsd_gain),
            description = stringResource(R.string.settings_dsd_gain_body),
            checked = values.gainEnabled,
            onCheckedChange = settings::setGainEnabled,
            modifier = Modifier.testTag("vesqen.audio-output.dsd-gain"),
        )
        AnimatedVisibility(
            visible = values.gainEnabled,
            enter = fadeIn(tween(motionMillis)) + expandVertically(tween(motionMillis)),
            exit = fadeOut(tween(motionMillis)) + shrinkVertically(tween(motionMillis)),
        ) {
            Column {
                PaperDivider()
                DsdGainSlider(values.gainDb, settings::setGainDb)
                Text(
                    text = stringResource(R.string.settings_dsd_gain_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = VesqenSpacing.md, end = VesqenSpacing.md, bottom = VesqenSpacing.sm),
                )
            }
        }
    }
}

@Composable
private fun DsdRateGroup() {
    val settings = LocalDsdConversionSettings.current ?: return
    val values by settings.values.collectAsStateWithLifecycle()
    SettingsGroup(
        title = stringResource(R.string.settings_dsd_rate_group),
        modifier = Modifier.testTag("vesqen.audio-output.section.dsd-rate"),
        footer = { SettingsNote(stringResource(R.string.settings_dsd_note)) },
    ) {
        Column(Modifier.selectableGroup()) {
            SettingsRadioRow(
                title = stringResource(R.string.settings_dsd_rate_uniform),
                details = { DsdRateTable(DsdOutputRateMode.UNIFORM) },
                selected = values.rateMode == DsdOutputRateMode.UNIFORM,
                enabled = true,
                onClick = { settings.setRateMode(DsdOutputRateMode.UNIFORM) },
                modifier = Modifier.testTag("vesqen.audio-output.dsd-rate.uniform"),
            )
            PaperDivider()
            SettingsRadioRow(
                title = stringResource(R.string.settings_dsd_rate_multiple),
                details = { DsdRateTable(DsdOutputRateMode.MULTIPLE) },
                selected = values.rateMode == DsdOutputRateMode.MULTIPLE,
                enabled = true,
                onClick = { settings.setRateMode(DsdOutputRateMode.MULTIPLE) },
                modifier = Modifier.testTag("vesqen.audio-output.dsd-rate.multiple"),
            )
        }
    }
}

/** What files of DSD[first] to DSD[last] convert to, by sample rate family. */
internal data class DsdRateRow(val first: Int, val last: Int, val family44Hz: Int, val family48Hz: Int) {
    /** "DSD64" or "DSD128–512". */
    val label: String get() = if (first == last) "DSD$first" else "DSD$first–$last"
}

/**
 * The lines of one option's table, read from the conversion rule itself ([dsdOutputRate]) for every
 * rate Vesqen plays, so the page cannot state another rate than playback uses (#496). Neighbouring
 * rates with the same results share a line.
 */
internal fun dsdRateRows(mode: DsdOutputRateMode): List<DsdRateRow> =
    generateSequence(64) { it * 2 }
        .takeWhile { isSupportedDsdRate(it * FAMILY_44_HZ) }
        .map { DsdRateRow(it, it, dsdOutputRate(it * FAMILY_44_HZ, mode), dsdOutputRate(it * FAMILY_48_HZ, mode)) }
        .fold(emptyList()) { rows, row ->
            val above = rows.lastOrNull()
            if (above != null && above.family44Hz == row.family44Hz && above.family48Hz == row.family48Hz) {
                rows.dropLast(1) + above.copy(last = row.last)
            } else {
                rows + row
            }
        }

private const val FAMILY_44_HZ = 44_100
private const val FAMILY_48_HZ = 48_000

/** A rate whose number and unit stay on one line. */
private fun rateText(rateHz: Int): String = formatKilohertz(rateHz).replace(' ', '\u00A0')

/**
 * The conversions of [mode] as a table: DSD rates down, sample rate families across. Both options
 * measure the widest entry of either, so their columns line up. Where a family name does not fit on
 * one line it breaks before its last word; where three columns do not fit at all (large text), each
 * DSD rate lists its families below it. TalkBack reads one sentence per DSD rate, not loose cells.
 */
@Composable
private fun DsdRateTable(mode: DsdOutputRateMode) {
    val family44 = stringResource(R.string.settings_dsd_rate_family, rateText(FAMILY_44_HZ))
    val family48 = stringResource(R.string.settings_dsd_rate_family, rateText(FAMILY_48_HZ))
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
    val nameStyle = style.copy(fontSize = 12.sp, lineHeight = 16.sp)
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val density = LocalDensity.current
    fun widest(texts: List<String>, textStyle: TextStyle = style): Dp =
        with(density) { texts.maxOf { measurer.measure(it, textStyle, softWrap = false).size.width }.toDp() }
    fun column(name: List<String>, values: List<String>): Dp = maxOf(widest(name, nameStyle), widest(values))

    val bothModes = DsdOutputRateMode.entries.flatMap(::dsdRateRows)
    val labelWidth = widest(bothModes.map(DsdRateRow::label))
    val values44 = bothModes.map { rateText(it.family44Hz) }
    val values48 = bothModes.map { rateText(it.family48Hz) }
    BoxWithConstraints(Modifier.padding(top = VesqenSpacing.xxs)) {
        val room = maxWidth - labelWidth - VesqenSpacing.xs * 2
        val oneLine = column(listOf(family44), values44) to column(listOf(family48), values48)
        val twoLines = column(family44.split(' '), values44) to column(family48.split(' '), values48)
        val columns = listOf(oneLine, twoLines).firstOrNull { it.first + it.second <= room }
        val nameWidth = widest(listOf(family44, family48), nameStyle)
        val valueBeside = nameWidth + VesqenSpacing.sm + widest(values44 + values48) <= maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(if (columns != null) 2.dp else VesqenSpacing.xs)) {
            if (columns != null) {
                Row(
                    Modifier.clearAndSetSemantics {},
                    horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Spacer(Modifier.width(labelWidth))
                    for ((name, width) in listOf(family44 to columns.first, family48 to columns.second)) {
                        Text(if (columns == oneLine) name else name.replace(' ', '\n'), Modifier.width(width), muted, style = nameStyle)
                    }
                }
            }
            for (row in dsdRateRows(mode)) {
                val results = listOf(family44 to rateText(row.family44Hz), family48 to rateText(row.family48Hz))
                val rates = if (row.first == row.last) {
                    row.label
                } else {
                    stringResource(R.string.settings_dsd_rate_range_spoken, row.first, row.last)
                }
                val spoken = stringResource(
                    R.string.settings_dsd_rate_spoken, rates, results[0].first, results[0].second, results[1].first, results[1].second,
                )
                val oneSentence = Modifier.clearAndSetSemantics { text = AnnotatedString(spoken) }
                if (columns != null) {
                    Row(oneSentence, horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
                        Text(row.label, Modifier.width(labelWidth), muted, style = style)
                        Text(results[0].second, Modifier.width(columns.first), style = style)
                        Text(results[1].second, Modifier.width(columns.second), style = style)
                    }
                } else {
                    Column(oneSentence) {
                        Text(row.label, style = style)
                        for ((name, value) in results) {
                            if (valueBeside) {
                                Row(horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.sm)) {
                                    Text(name, Modifier.width(nameWidth).alignByBaseline(), muted, style = nameStyle)
                                    Text(value, Modifier.alignByBaseline(), style = style)
                                }
                            } else {
                                Text(name, color = muted, style = nameStyle)
                                Text(value, Modifier.padding(start = VesqenSpacing.sm), style = style)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Drawn like the DAC volume bar. It moves in 0.5 dB steps and saves only when a drag or a TalkBack
 * adjustment ends, because each save opens the next DSD track again. Above 130 % text the value
 * moves above the slider so the slider keeps room for its steps.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DsdGainSlider(gainDb: Float, onSet: (Float) -> Unit) {
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: gainDb
    val label = stringResource(R.string.settings_dsd_gain_level)
    val state = stringResource(R.string.usb_volume_state, dsdGainNumber(shown))
    val played = MaterialTheme.colorScheme.primary
    val rail = MaterialTheme.colorScheme.onSurface.copy(alpha = .16f)
    val readoutAbove = LocalDensity.current.fontScale > 1.3f
    val readoutStyle = VesqenDataStyle.copy(fontSize = 12.sp)
    Column(Modifier.padding(horizontal = VesqenSpacing.md)) {
        if (readoutAbove) {
            Text(
                text = stringResource(R.string.chain_unit_decibels, dsdGainNumber(shown)),
                style = readoutStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = VesqenSpacing.xs).clearAndSetSemantics {},
            )
        }
        Row(Modifier.fillMaxWidth().height(DirectUsbVolumeBarHeight), verticalAlignment = Alignment.CenterVertically) {
            Slider(
                modifier = Modifier
                    .weight(1f)
                    .height(DirectUsbVolumeBarHeight)
                    .testTag("vesqen.audio-output.dsd-gain-level")
                    .semantics {
                        contentDescription = label
                        stateDescription = state
                    },
                value = shown,
                onValueChange = { dragged = dsdGainStep(it) },
                onValueChangeFinished = {
                    dragged?.let(onSet)
                    dragged = null
                },
                valueRange = DSD_MIN_GAIN_DB..DSD_MAX_GAIN_DB,
                steps = ((DSD_MAX_GAIN_DB - DSD_MIN_GAIN_DB) / DSD_GAIN_STEP_DB).toInt() - 1,
                thumb = {
                    Box(Modifier.size(width = 10.dp, height = DirectUsbVolumeBarHeight), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(10.dp).background(played, CircleShape))
                    }
                },
                track = { sliderState ->
                    Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                        val fraction = ((sliderState.value - sliderState.valueRange.start) /
                            (sliderState.valueRange.endInclusive - sliderState.valueRange.start)).coerceIn(0f, 1f)
                        val rtl = layoutDirection == LayoutDirection.Rtl
                        val start = Offset(if (rtl) size.width else 0f, size.height / 2f)
                        val end = Offset(if (rtl) 0f else size.width, size.height / 2f)
                        drawLine(rail, start, end, size.height)
                        drawLine(played, start, start + (end - start) * fraction, size.height)
                    }
                },
            )
            if (!readoutAbove) {
                // Sized for the longest value, so the slider keeps its width while the number changes.
                Box(Modifier.padding(start = VesqenSpacing.sm).clearAndSetSemantics {}, contentAlignment = Alignment.CenterEnd) {
                    Text(stringResource(R.string.chain_unit_decibels, dsdGainNumber(DSD_MAX_GAIN_DB)), style = readoutStyle, maxLines = 1, modifier = Modifier.alpha(0f))
                    Text(
                        text = stringResource(R.string.chain_unit_decibels, dsdGainNumber(shown)),
                        style = readoutStyle,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("vesqen.audio-output.dsd-gain-value"),
                    )
                }
            }
        }
    }
}

/** "+3.0": the gain is always added, so it carries its sign. */
internal fun dsdGainNumber(gainDb: Float): String = String.format(Locale.getDefault(), "%+.1f", gainDb)

/**
 * One option; the whole row selects it. The radio mark is centred on the title's first line, so it
 * stays beside the title however long [description] and [details] grow (#496).
 */
@Composable
private fun SettingsRadioRow(
    title: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    onUnavailableClick: (() -> Unit)? = null,
    details: @Composable () -> Unit = {},
) {
    val titleSize = with(LocalDensity.current) { MaterialTheme.typography.bodyLarge.fontSize.roundToPx() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                when {
                    enabled -> Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
                    onUnavailableClick != null -> Modifier.clickable(onClick = onUnavailableClick, role = Role.Button)
                    else -> Modifier.selectable(selected = selected, enabled = false, onClick = onClick, role = Role.RadioButton)
                },
            )
            .heightIn(min = 64.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.sm)
            .alpha(if (enabled) 1f else .56f),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            // Letters and ideographs are centred about 0.36 em above the baseline.
            modifier = Modifier.alignBy { it.measuredHeight / 2 + (titleSize * .36f).roundToInt() }.testTag("vesqen.settings.radio-mark"),
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = LocalVesqenColors.current.radioIdle,
            ),
        )
        Spacer(Modifier.width(VesqenSpacing.sm))
        Column(Modifier.weight(1f).alignBy(FirstBaseline)) {
            SettingsRowText(title, description)
            details()
        }
    }
}

/** D13 (#333): the keep-alive switch and, on vivo-family phones, the system setting that avoids it. */
@Composable
private fun ScreenOffRows() {
    val keepAlive = LocalScreenOffKeepAlive.current ?: return
    val enabled by keepAlive.enabled.collectAsStateWithLifecycle()
    PaperDivider()
    SettingsSwitchRow(
        title = stringResource(R.string.screen_off_keep_alive_title),
        description = stringResource(R.string.screen_off_keep_alive_body),
        checked = enabled,
        onCheckedChange = keepAlive::setEnabled,
        modifier = Modifier.testTag("vesqen.settings.screen-off-keep-alive"),
    )
    if (keepAlive.vivoFamily) {
        val context = LocalContext.current
        PaperDivider()
        SettingsRow(
            title = stringResource(R.string.background_power_title),
            description = stringResource(R.string.background_power_body),
            onClick = { openBackgroundPowerSettings(context) },
            modifier = Modifier.testTag("vesqen.settings.background-power"),
        )
    }
}

@Composable
private fun SettingsNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = VesqenSpacing.xxs, top = 10.dp),
    )
}

/**
 * B §5: appears under the output choices while strict USB is selected. After a trial ends it offers
 * Pro features, which open above this page so Back returns here.
 */
@Composable
private fun OutputModeStatusBox(
    status: UsbOutputStatus,
    onOpenPremium: (() -> Unit)?,
    canChangeMode: Boolean,
    onRetrySystem: () -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .border(1.dp, LocalVesqenColors.current.hairline, RoundedCornerShape(VesqenRadii.control))
            .padding(14.dp)
            .testTag("vesqen.settings.output.strict-status"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        status.declaration?.let { OutputStatusChip(declaration = it) }
        Text(text = strictUsbOutputBody(status), style = MaterialTheme.typography.bodySmall)
        if (status.systemOutputBlocked && status.phase == UsbOutputPhase.FAILED) {
            TextButton(onClick = onRetrySystem, enabled = canChangeMode) { Text(stringResource(R.string.retry)) }
        }
        if (onOpenPremium != null && status.failure == UsbOutputFailure.TRIAL_ENDED) {
            TextButton(
                onClick = onOpenPremium,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.audio-output.open-premium"),
            ) { Text(stringResource(R.string.premium_open)) }
        }
    }
}

/**
 * Which path strict output takes (#496), then the first-use facts, which remain available after the
 * service has remembered the decision.
 */
@Composable
private fun DirectUsbInformationRow() {
    var show by rememberSaveable { mutableStateOf(false) }
    SettingsRow(
        title = stringResource(R.string.usb_direct_intro_title),
        description = stringResource(R.string.usb_direct_info_summary),
        onClick = { show = true },
        modifier = Modifier.testTag("vesqen.settings.direct-usb-info"),
    )
    if (show) {
        PaperDialog(
            onDismissRequest = { show = false },
            title = { Text(stringResource(R.string.usb_direct_intro_title)) },
            text = {
                // Apart as far as the blank lines inside the second text.
                ScrollableDialogBody(verticalArrangement = Arrangement.spacedBy(VesqenSpacing.lg)) {
                    Text(stringResource(R.string.usb_direct_info_path))
                    Text(stringResource(R.string.usb_direct_intro_body))
                }
            },
            confirmButton = {
                TextButton(onClick = { show = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}
