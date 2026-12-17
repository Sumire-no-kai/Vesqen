package io.github.sumirenokai.vesqen.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Functions
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.diagnostics.DiagnosticRecorder
import io.github.sumirenokai.vesqen.diagnostics.DiagnosticRecordingState
import io.github.sumirenokai.vesqen.diagnostics.DiagnosticRecordingTermination
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.telemetry.PlaybackTelemetry
import io.github.sumirenokai.vesqen.telemetry.TelemetryConfidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvent
import io.github.sumirenokai.vesqen.telemetry.TelemetryEventKind
import io.github.sumirenokai.vesqen.telemetry.TelemetryEventSeverity
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricSelection
import io.github.sumirenokai.vesqen.telemetry.TelemetryObservation
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.telemetry.UsbInventoryReading
import io.github.sumirenokai.vesqen.ui.chain.ChainDashboardPreferences
import io.github.sumirenokai.vesqen.ui.chain.ChainDashboardPreferencesRepository
import io.github.sumirenokai.vesqen.ui.chain.ChainDerivedWindow
import io.github.sumirenokai.vesqen.ui.chain.ChainHistoryLength
import io.github.sumirenokai.vesqen.ui.chain.ChainHistoryPoint
import io.github.sumirenokai.vesqen.ui.chain.ChainMetricHistoryBuffer
import io.github.sumirenokai.vesqen.ui.chain.ChainMetricViewMode
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.ChainUnitDisplayMode
import io.github.sumirenokai.vesqen.ui.chain.DiagnosticExportFeedback
import io.github.sumirenokai.vesqen.ui.chain.chainMetricDisplayValue
import io.github.sumirenokai.vesqen.ui.chain.chartSummary
import io.github.sumirenokai.vesqen.ui.chain.effectiveTelemetryIntervalMs
import io.github.sumirenokai.vesqen.ui.chain.elapsedChartFraction
import io.github.sumirenokai.vesqen.ui.chain.formatTelemetryReading
import io.github.sumirenokai.vesqen.ui.chain.formatSeconds
import io.github.sumirenokai.vesqen.ui.chain.localizedTelemetryText
import io.github.sumirenokai.vesqen.ui.chain.telemetryAgeLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetryConfidenceLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceMethod
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceSource
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceWindow
import io.github.sumirenokai.vesqen.ui.chain.telemetryHistorySpan
import io.github.sumirenokai.vesqen.ui.chain.telemetryMetricLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetrySectionLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetrySourceLabelResource
import io.github.sumirenokai.vesqen.ui.chain.segmentChartHistory
import io.github.sumirenokai.vesqen.ui.components.VesqenEmptyState
import io.github.sumirenokai.vesqen.ui.components.PaperMenu
import io.github.sumirenokai.vesqen.ui.components.PaperMenuItem
import io.github.sumirenokai.vesqen.ui.theme.VesqenDataStyle
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenRadii
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import io.github.sumirenokai.vesqen.ui.theme.TopLevelTitleAutoSize
import io.github.sumirenokai.vesqen.ui.theme.pageTitle
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private fun ChainDashboardPreferences.observedMetricIds(): Set<TelemetryMetricId> =
    selectedMetricIds.toSet() + ChainSummaryMetricIds

// Leave margin below Android's 1.3 preset because OEM/non-linear scaling can report it just under 1.3.
internal const val ChainLargeTextFontScale = 1.25f

@Composable
fun ChainScreen(
    snapshot: PlaybackSnapshot,
    playbackTelemetry: PlaybackTelemetry?,
    preferencesRepository: ChainDashboardPreferencesRepository,
    diagnosticRecorder: DiagnosticRecorder?,
    diagnosticExportFeedback: DiagnosticExportFeedback,
    onRequestDiagnosticExport: () -> Unit,
    onClearDiagnosticExportFeedback: () -> Unit,
    /** Null when Chain was opened from its tab: it is a top-level surface without a back arrow. */
    onBack: (() -> Unit)?,
    onBrowseLibrary: () -> Unit,
    modifier: Modifier = Modifier,
    /** Offered on a strict failure, as the claim's explicit fallback (B §2.5). */
    onUseSystemOutput: (() -> Unit)? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var preferences by remember(preferencesRepository) {
        mutableStateOf(preferencesRepository.load())
    }
    val history = remember {
        ChainMetricHistoryBuffer(maximumDurationMs = preferences.historyLength.milliseconds)
    }
    var observationState by remember { mutableStateOf<ChainObservationState>(ChainObservationState.Waiting) }
    var retryEpoch by remember { mutableLongStateOf(0) }
    var nowElapsedRealtimeMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showCustomizer by rememberSaveable { mutableStateOf(false) }
    val diagnosticActionScope = rememberCoroutineScope()
    val diagnosticState = if (diagnosticRecorder != null) {
        val observedState by diagnosticRecorder.state.collectAsStateWithLifecycle()
        observedState
    } else DiagnosticRecordingState.Idle

    val observation = remember(
        showAdvanced,
        preferences.refreshInterval,
        preferences.powerMode,
        preferences.derivedWindow,
        preferences.selectedMetricIds,
    ) {
        TelemetryObservation(
            refreshInterval = preferences.refreshInterval,
            derivedWindowMs = preferences.derivedWindow.milliseconds,
            powerMode = preferences.powerMode,
            selection = if (showAdvanced) {
                TelemetryMetricSelection.Explicit(preferences.observedMetricIds())
            } else {
                TelemetryMetricSelection.Explicit(ChainSummaryMetricIds)
            },
        )
    }

    fun persist(updated: ChainDashboardPreferences) {
        val normalized = updated.normalized()
        preferences = normalized
        preferencesRepository.save(normalized)
    }

    // A track change clears nothing here: the last sample says it is of another track
    // (ChainPageState.CHANGING), and the chart history starts over with the first sample of the new one.
    LaunchedEffect(preferences.historyLength) {
        history.updateRetentionDuration(preferences.historyLength.milliseconds)
    }

    LaunchedEffect(snapshot.hasActiveTrack, playbackTelemetry, observation, lifecycleOwner, retryEpoch) {
        if (!snapshot.hasActiveTrack) {
            return@LaunchedEffect
        }
        val telemetry = playbackTelemetry ?: return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            telemetry.observe(observation)
                .catch {
                    val previous = when (val current = observationState) {
                        is ChainObservationState.Content -> current.snapshot
                        is ChainObservationState.Failed -> current.lastSnapshot
                        ChainObservationState.Waiting -> null
                    }
                    observationState = ChainObservationState.Failed(previous)
                }
                .collect { telemetrySnapshot ->
                    history.add(telemetrySnapshot)
                    observationState = ChainObservationState.Content(telemetrySnapshot)
                    nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                }
        }
    }
    LaunchedEffect(
        snapshot.hasActiveTrack,
        lifecycleOwner,
        preferences.refreshInterval,
        preferences.powerMode,
    ) {
        if (!snapshot.hasActiveTrack) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val tickMs = effectiveTelemetryIntervalMs(
                preferences.refreshInterval,
                preferences.powerMode,
            ).coerceIn(500L, 2_000L)
            while (isActive) {
                nowElapsedRealtimeMs = SystemClock.elapsedRealtime()
                delay(tickMs)
            }
        }
    }

    BackHandler(enabled = showCustomizer || showAdvanced) {
        if (showCustomizer) showCustomizer = false else showAdvanced = false
    }

    val startDiagnosticRecording: () -> Unit = {
        if (diagnosticRecorder?.start() == true) onClearDiagnosticExportFeedback()
    }
    val stopDiagnosticRecording: () -> Unit = {
        onClearDiagnosticExportFeedback()
        diagnosticActionScope.launch { diagnosticRecorder?.stop() }
    }
    val clearDiagnosticRecording: () -> Unit = {
        if (diagnosticRecorder?.clear() == true) onClearDiagnosticExportFeedback()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("vesqen.chain"),
    ) {
        ChainHeader(
            showAdvanced = showAdvanced,
            onBack = if (showAdvanced) ({ showAdvanced = false }) else onBack,
            onShowSummary = { showAdvanced = false },
        )
        when {
            !snapshot.hasActiveTrack -> ChainEmptyScreen(
                onBrowseLibrary = onBrowseLibrary,
                diagnosticState = diagnosticState,
                diagnosticExportFeedback = diagnosticExportFeedback,
                onStartDiagnosticRecording = startDiagnosticRecording,
                onStopDiagnosticRecording = stopDiagnosticRecording,
                onClearDiagnosticRecording = clearDiagnosticRecording,
                onRequestDiagnosticExport = onRequestDiagnosticExport,
                modifier = Modifier.weight(1f),
            )
            showAdvanced -> ChainAdvancedLayout(
                playback = snapshot,
                observationState = observationState,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                history = history,
                preferences = preferences,
                onPreferencesChanged = ::persist,
                onCustomize = { showCustomizer = true },
                diagnosticState = diagnosticState,
                diagnosticAvailable = diagnosticRecorder != null,
                diagnosticExportFeedback = diagnosticExportFeedback,
                onStartDiagnosticRecording = startDiagnosticRecording,
                onStopDiagnosticRecording = stopDiagnosticRecording,
                onClearDiagnosticRecording = clearDiagnosticRecording,
                onRequestDiagnosticExport = onRequestDiagnosticExport,
                onRetry = { retryEpoch++ },
                modifier = Modifier.weight(1f),
            )
            else -> ChainSummaryScreen(
                playback = snapshot,
                observationState = observationState,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                refreshInterval = preferences.refreshInterval,
                powerMode = preferences.powerMode,
                unitDisplayMode = preferences.unitDisplayMode,
                onUseSystemOutput = onUseSystemOutput,
                onOpenAdvanced = { showAdvanced = true },
                onRetry = { retryEpoch++ },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showCustomizer) {
        ChainCustomizerSheet(
            preferences = preferences,
            onPreferencesChanged = ::persist,
            onReset = { persist(preferencesRepository.reset()) },
            onDismiss = { showCustomizer = false },
        )
    }
}

@Composable
private fun ChainHeader(
    showAdvanced: Boolean,
    onBack: (() -> Unit)?,
    onShowSummary: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compactTitle = showAdvanced || maxWidth < 360.dp || LocalDensity.current.fontScale >= ChainLargeTextFontScale
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = if (onBack != null) VesqenSpacing.xxs else VesqenSpacing.lg, end = VesqenSpacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(48.dp).testTag("vesqen.chain.back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }
            }
            Text(
                text = stringResource(if (showAdvanced) R.string.chain_advanced_title else R.string.destination_chain),
                style = (if (compactTitle) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displayMedium).pageTitle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TopLevelTitleAutoSize.takeUnless { compactTitle },
                modifier = Modifier
                    .weight(1f)
                    .testTag("vesqen.chain.title")
                    .semantics { heading() },
            )
            if (showAdvanced) {
                TextButton(
                    onClick = onShowSummary,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.show-summary"),
                ) {
                    Text(stringResource(R.string.chain_summary_action))
                }
            }
        }
    }
}

@Composable
private fun ChainEmptyScreen(
    onBrowseLibrary: () -> Unit,
    diagnosticState: DiagnosticRecordingState,
    diagnosticExportFeedback: DiagnosticExportFeedback,
    onStartDiagnosticRecording: () -> Unit,
    onStopDiagnosticRecording: () -> Unit,
    onClearDiagnosticRecording: () -> Unit,
    onRequestDiagnosticExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (diagnosticState == DiagnosticRecordingState.Idle) {
        VesqenEmptyState(
            title = stringResource(R.string.chain_empty_title),
            body = stringResource(R.string.chain_empty_body),
            actionLabel = stringResource(R.string.browse_library),
            onAction = onBrowseLibrary,
            modifier = modifier.padding(horizontal = VesqenSpacing.lg),
            primaryAction = false,
        )
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("vesqen.chain.empty-retained-diagnostic"),
        contentPadding = PaddingValues(
            start = VesqenSpacing.lg,
            top = VesqenSpacing.sm,
            end = VesqenSpacing.lg,
            bottom = VesqenSpacing.xl,
        ),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.md),
    ) {
        item(key = "empty-playback") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = VesqenSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
            ) {
                Text(
                    text = stringResource(R.string.chain_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.chain_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = onBrowseLibrary,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.browse_library))
                }
            }
        }
        item(key = "retained-diagnostic") {
            ChainDiagnosticPanel(
                state = diagnosticState,
                exportFeedback = diagnosticExportFeedback,
                onStart = onStartDiagnosticRecording,
                onStop = onStopDiagnosticRecording,
                onClear = onClearDiagnosticRecording,
                onExport = onRequestDiagnosticExport,
            )
        }
    }
}

/** The listener-facing claim title shared by Chain and the Now liner notes. */
@Composable
internal fun outputClaimTitle(playback: PlaybackSnapshot): String {
    val status = playback.usbOutputStatus
    if (status.systemOutputBlocked) return stringResource(R.string.settings_system_output)
    val verification = playback.outputVerification
    if (status.decisionCode == "direct_usb.configured_not_playing") return stringResource(R.string.usb_output_waiting_title)
    if (status.decisionCode == "direct_usb.interrupted") return stringResource(R.string.usb_output_interrupted)
    if (status.decisionCode == "direct_usb.recovering") return stringResource(R.string.usb_recovery_in_progress)
    return if (verification != null) {
        stringResource(R.string.chain_verified_title)
    } else when (status.phase) {
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.SYSTEM ->
            stringResource(R.string.chain_system_mixed_title)
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.AVAILABLE ->
            stringResource(R.string.chain_strict_available_title)
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.APPLYING ->
            stringResource(R.string.chain_strict_applying_title)
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.ACTIVE ->
            stringResource(R.string.chain_strict_active_title)
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.FAILED ->
            stringResource(R.string.chain_strict_failed_title)
    }
}

/** The claim explanation shared by Chain and the Now liner notes. */
@Composable
internal fun outputClaimBody(playback: PlaybackSnapshot): String {
    val status = playback.usbOutputStatus
    if (status.systemOutputBlocked) return status.systemOutputHoldMessage()
    status.playbackQualityDescription()?.let { return it }
    directUsbStateSpec(status)?.let { return stringResource(it.id, *it.args.toTypedArray()) }
    val verification = playback.outputVerification
    if (status.decisionCode == "direct_usb.recovering") return stringResource(R.string.usb_recovery_in_progress)
    return if (verification != null) {
        stringResource(
            R.string.chain_verified_body,
            verification.record.recordId,
            verification.record.methodId,
        )
    } else when (status.phase) {
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.SYSTEM ->
            stringResource(R.string.chain_system_mixed_body)
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.AVAILABLE ->
            stringResource(
                R.string.chain_strict_available_body,
                status.deviceName ?: stringResource(R.string.settings_usb_device_unknown),
            )
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.APPLYING -> if (status.usesDirectUsb) {
            stringResource(
                R.string.chain_strict_applying_body_direct,
                status.deviceName ?: stringResource(R.string.settings_usb_device_unknown),
            )
        } else {
            stringResource(R.string.chain_strict_applying_body)
        }
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.ACTIVE ->
            stringResource(
                if (status.usesDirectUsb) R.string.chain_strict_active_body_direct else R.string.chain_strict_active_body,
                status.deviceName ?: stringResource(R.string.settings_usb_device_unknown),
                (if (status.usesDirectUsb) directUsbWireFormat(status) else status.sinkFormat?.displayName)
                    ?: stringResource(R.string.settings_format_unknown),
            )
        io.github.sumirenokai.vesqen.playback.UsbOutputPhase.FAILED ->
            stringResource(R.string.chain_strict_failed_body, strictUsbFailureReason(status))
    }
}

@Composable
internal fun rememberedTelemetryReading(reading: TelemetryReading?, unitDisplayMode: ChainUnitDisplayMode): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // Evidence timestamps still update each sample; an unchanged reading needs no new formatter.
    return remember(context, configuration, reading, unitDisplayMode) {
        formatTelemetryReading(context, reading, unitDisplayMode)
    }
}

/**
 * A broken-off observation and out-of-date readings get a notice, as they offer a retry. Every other
 * state fits the line above the track, so nothing is pushed down or pulled up when it comes and goes.
 */
internal fun chainNeedsNotice(observation: ChainObservationState, state: ChainPageState): Boolean =
    observation is ChainObservationState.Failed || state == ChainPageState.OUT_OF_DATE

/** What is wrong with the readings; see [chainNeedsNotice]. */
@Composable
internal fun ChainObservationNotice(observation: ChainObservationState, state: ChainPageState, onRetry: () -> Unit) {
    val failed = observation is ChainObservationState.Failed
    val content = when {
        failed -> ChainNoticeContent(
            icon = Icons.Filled.ErrorOutline,
            title = stringResource(R.string.chain_sampling_failed),
            body = stringResource(
                // The readings of another track are not shown, so nothing is there to call preserved.
                if (observation.lastSnapshot() == null || state.otherTrack) {
                    R.string.chain_sampling_failed_body
                } else {
                    R.string.chain_sampling_failed_preserved
                },
            ),
            tag = "vesqen.chain.failure",
        )
        else -> ChainNoticeContent(
            icon = Icons.Filled.Schedule,
            title = stringResource(R.string.chain_snapshot_stale),
            body = stringResource(R.string.chain_snapshot_stale_body),
            tag = "vesqen.chain.stale",
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag(content.tag),
        shape = RoundedCornerShape(VesqenRadii.control),
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
        border = if (failed) null else BorderStroke(1.dp, LocalVesqenColors.current.hairline),
        contentColor = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(VesqenSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(content.icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(VesqenSpacing.xs))
                Column(modifier = Modifier.weight(1f)) {
                    Text(content.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        content.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onRetry,
                    modifier = Modifier.size(48.dp).testTag("vesqen.chain.retry"),
                ) {
                    Icon(Icons.Filled.Refresh, stringResource(R.string.retry))
                }
            }
        }
    }
}

private data class ChainNoticeContent(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val body: String,
    val tag: String,
)

@Composable
private fun ChainAdvancedLayout(
    playback: PlaybackSnapshot,
    observationState: ChainObservationState,
    nowElapsedRealtimeMs: Long,
    history: ChainMetricHistoryBuffer,
    preferences: ChainDashboardPreferences,
    onPreferencesChanged: (ChainDashboardPreferences) -> Unit,
    onCustomize: () -> Unit,
    diagnosticState: DiagnosticRecordingState,
    diagnosticAvailable: Boolean,
    diagnosticExportFeedback: DiagnosticExportFeedback,
    onStartDiagnosticRecording: () -> Unit,
    onStopDiagnosticRecording: () -> Unit,
    onClearDiagnosticRecording: () -> Unit,
    onRequestDiagnosticExport: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = chainPageState(
        observationState, playback, nowElapsedRealtimeMs, preferences.refreshInterval, preferences.powerMode,
    )
    BoxWithConstraints(modifier = modifier.fillMaxSize().testTag("vesqen.chain.advanced")) {
        if (maxWidth >= 840.dp) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = VesqenSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.lg),
            ) {
                LazyColumn(
                    modifier = Modifier.width(320.dp).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = VesqenSpacing.xl),
                    verticalArrangement = Arrangement.spacedBy(VesqenSpacing.md),
                ) {
                    item { ChainDeclarationCard(playback, onUseSystemOutput = null) }
                    if (chainNeedsNotice(observationState, state)) {
                        item { ChainObservationNotice(observationState, state, onRetry) }
                    }
                }
                // The pane beside the fixed column, less the list's own margins.
                val paneWidth = this@BoxWithConstraints.maxWidth - 320.dp - VesqenSpacing.lg * 5
                ChainMetricsList(
                    playback = playback,
                    state = state,
                    observationState = observationState,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                    history = history,
                    preferences = preferences,
                    columns = (paneWidth / 240.dp).toInt().coerceAtLeast(1),
                    showObservationNotice = false,
                    onPreferencesChanged = onPreferencesChanged,
                    onCustomize = onCustomize,
                    diagnosticState = diagnosticState,
                    diagnosticAvailable = diagnosticAvailable,
                    diagnosticExportFeedback = diagnosticExportFeedback,
                    onStartDiagnosticRecording = onStartDiagnosticRecording,
                    onStopDiagnosticRecording = onStopDiagnosticRecording,
                    onClearDiagnosticRecording = onClearDiagnosticRecording,
                    onRequestDiagnosticExport = onRequestDiagnosticExport,
                    onRetry = onRetry,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            ChainMetricsList(
                playback = playback,
                state = state,
                observationState = observationState,
                nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                history = history,
                preferences = preferences,
                columns = if (maxWidth >= 600.dp) 2 else 1,
                showObservationNotice = true,
                onPreferencesChanged = onPreferencesChanged,
                onCustomize = onCustomize,
                diagnosticState = diagnosticState,
                diagnosticAvailable = diagnosticAvailable,
                diagnosticExportFeedback = diagnosticExportFeedback,
                onStartDiagnosticRecording = onStartDiagnosticRecording,
                onStopDiagnosticRecording = onStopDiagnosticRecording,
                onClearDiagnosticRecording = onClearDiagnosticRecording,
                onRequestDiagnosticExport = onRequestDiagnosticExport,
                onRetry = onRetry,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The dashboard's metrics. Each group is one paper card ruled by hairlines (#499), drawn slice by
 * slice so the list still composes only the rows in view; a wide window puts [columns] in a row.
 */
@Composable
private fun ChainMetricsList(
    playback: PlaybackSnapshot,
    state: ChainPageState,
    observationState: ChainObservationState,
    nowElapsedRealtimeMs: Long,
    history: ChainMetricHistoryBuffer,
    preferences: ChainDashboardPreferences,
    columns: Int,
    showObservationNotice: Boolean,
    onPreferencesChanged: (ChainDashboardPreferences) -> Unit,
    onCustomize: () -> Unit,
    diagnosticState: DiagnosticRecordingState,
    diagnosticAvailable: Boolean,
    diagnosticExportFeedback: DiagnosticExportFeedback,
    onStartDiagnosticRecording: () -> Unit,
    onStopDiagnosticRecording: () -> Unit,
    onClearDiagnosticRecording: () -> Unit,
    onRequestDiagnosticExport: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snapshot = observationState.lastSnapshot()
    val metricMap = remember(snapshot?.metrics) { snapshot?.metrics.orEmpty().associateBy { it.id } }
    val expectedCadenceMs = effectiveTelemetryIntervalMs(
        preferences.refreshInterval,
        preferences.powerMode,
    )
    // The customizer's Layout tab lists these same groups.
    val groups = remember(
        preferences.selectedMetricIds, preferences.metricOrder, preferences.pinnedMetricIds, preferences.groupOrder,
    ) { preferences.dashboardGroups() }
    // Held above the rows: a row that scrolls away, is pinned or changes place stays as it was left.
    var openMetricIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LazyColumn(
        modifier = modifier.testTag("vesqen.chain.metrics"),
        // #416 L-8: the summary page's 24 dp margin, so switching pages does not shift the content.
        contentPadding = PaddingValues(
            start = VesqenSpacing.lg,
            top = VesqenSpacing.xs,
            end = VesqenSpacing.lg,
            bottom = VesqenSpacing.xl,
        ),
    ) {
        item(key = "current-source") {
            Column(Modifier.padding(bottom = VesqenSpacing.sm), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm)) {
                val notice = chainNeedsNotice(observationState, state)
                ChainNowPlaying(playback, state, notice, snapshot, preferences.selectedMetricIds.toSet())
                if (showObservationNotice && notice) ChainObservationNotice(observationState, state, onRetry)
            }
        }
        item(key = "controls") {
            ChainDashboardControls(
                preferences = preferences,
                onPreferencesChanged = onPreferencesChanged,
                onCustomize = onCustomize,
            )
        }
        groups.forEach { group ->
            val section = group.section
            item(key = "heading:${section?.name}", contentType = "heading") {
                if (section == null) {
                    ChainSectionHeading(stringResource(R.string.chain_pinned_metrics), pinned = true)
                } else {
                    ChainSectionHeading(telemetrySectionLabel(LocalContext.current, section), pinned = false)
                }
            }
            val rows = group.metricIds.chunked(columns)
            itemsIndexed(rows, key = { _, row -> "metrics:${row.first().value}" }, contentType = { _, _ -> "metrics" }) { index, row ->
                val last = index == rows.lastIndex
                Row(Modifier.fillMaxWidth().paperCardPart(cardPart(index == 0, last), if (last) RowRule.None else RowRule.Inset)) {
                    row.forEach { id ->
                        ChainMetricRow(
                            metricId = id,
                            evidence = metricMap[id]?.evidence,
                            kept = state.kept,
                            ofOtherTrack = state.otherTrack,
                            viewMode = preferences.viewMode,
                            unitDisplayMode = preferences.unitDisplayMode,
                            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                            history = if (preferences.viewMode == ChainMetricViewMode.CHART) history.points(id) else emptyList(),
                            expectedCadenceMs = expectedCadenceMs,
                            expanded = id.value in openMetricIds,
                            onToggle = {
                                openMetricIds = if (id.value in openMetricIds) openMetricIds - id.value else openMetricIds + id.value
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        if (diagnosticAvailable) {
            item(key = "diagnostic-recorder") {
                Column(Modifier.padding(top = VesqenSpacing.md)) {
                    ChainDiagnosticPanel(
                        state = diagnosticState,
                        exportFeedback = diagnosticExportFeedback,
                        onStart = onStartDiagnosticRecording,
                        onStop = onStopDiagnosticRecording,
                        onClear = onClearDiagnosticRecording,
                        onExport = onRequestDiagnosticExport,
                    )
                }
            }
        }
        item(key = "recent-events") {
            Column(Modifier.padding(top = VesqenSpacing.md)) {
                ChainRecentEventsPanel(
                    events = snapshot?.recentEvents.orEmpty(),
                    // While the track changes, the last sample's session is already the one before.
                    currentPlaybackSessionId = snapshot?.playbackSessionId?.takeUnless { state.otherTrack },
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                )
            }
        }
    }
}

/**
 * The latest events in one dashboard card. #35: rows are ruled by hairlines like the rest of the
 * page; severity is the label's color, never a near-white block per row.
 */
@Composable
private fun ChainRecentEventsPanel(
    events: List<TelemetryEvent>,
    currentPlaybackSessionId: String?,
    nowElapsedRealtimeMs: Long,
) {
    val context = LocalContext.current
    val visibleEvents = events.asReversed().take(8)
    val hairline = LocalVesqenColors.current.hairline
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vesqen.chain.recent-events"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(
                text = stringResource(R.string.chain_recent_events_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.chain_recent_events_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = VesqenSpacing.xxs, bottom = VesqenSpacing.xs),
            )
            if (visibleEvents.isEmpty()) {
                Text(
                    text = stringResource(R.string.chain_recent_events_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = VesqenSpacing.xs).testTag("vesqen.chain.recent-events.empty"),
                )
            } else {
                visibleEvents.forEach { event ->
                    HorizontalDivider(thickness = 1.dp, color = hairline)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                            .testTag("vesqen.chain.event.${event.sequence}"),
                        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = telemetryEventKindLabel(event.kind),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = telemetryEventSeverityLabel(event.severity),
                                style = MaterialTheme.typography.labelMedium,
                                color = when (event.severity) {
                                    TelemetryEventSeverity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                                    TelemetryEventSeverity.WARNING -> LocalVesqenColors.current.warning
                                    TelemetryEventSeverity.ERROR -> MaterialTheme.colorScheme.error
                                },
                            )
                        }
                        val description = when (event.code) {
                            "usb.duck_ignored" -> stringResource(R.string.usb_event_duck_ignored)
                            "usb.output_interrupted" -> event.interruptionDurationMs?.let {
                                stringResource(R.string.usb_event_interrupted, it / 1000.0)
                            } ?: event.code
                            "usb.lossy_source" -> stringResource(R.string.compression_lossy)
                            else -> io.github.sumirenokai.vesqen.playback.StrictUsbQuality.entries
                                .firstOrNull { it.eventCode == event.code }
                                ?.let { stringResource(it.labelResource) } ?: event.code
                        }
                        Text(text = description, style = VesqenDataStyle)
                        Text(
                            text = stringResource(
                                R.string.chain_event_metadata,
                                telemetryEventAge(context, event, nowElapsedRealtimeMs),
                                telemetryEventScopeLabel(event, currentPlaybackSessionId),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun telemetryEventKindLabel(kind: TelemetryEventKind): String = stringResource(
    when (kind) {
        TelemetryEventKind.MEDIA_ITEM_CHANGED -> R.string.chain_event_kind_media_item_changed
        TelemetryEventKind.PLAYBACK_STATE_CHANGED -> R.string.chain_event_kind_playback_state_changed
        TelemetryEventKind.FORMAT_CHANGED -> R.string.chain_event_kind_format_changed
        TelemetryEventKind.ROUTE_CHANGED -> R.string.chain_event_kind_route_changed
        TelemetryEventKind.UNDERRUN -> R.string.chain_event_kind_underrun
        TelemetryEventKind.SEEK_COMPLETED -> R.string.chain_event_kind_seek_completed
        TelemetryEventKind.DECODER_INITIALIZED -> R.string.chain_event_kind_decoder_initialized
        TelemetryEventKind.OUTPUT_INITIALIZED -> R.string.chain_event_kind_output_initialized
        TelemetryEventKind.USB_ATTACHED -> R.string.chain_event_kind_usb_attached
        TelemetryEventKind.USB_OUTPUT -> R.string.settings_strict_usb_output
        TelemetryEventKind.USB_DETACHED -> R.string.chain_event_kind_usb_detached
        TelemetryEventKind.DIAGNOSTIC_RECORDING_STARTED -> R.string.chain_event_kind_diagnostic_started
        TelemetryEventKind.DIAGNOSTIC_RECORDING_STOPPED -> R.string.chain_event_kind_diagnostic_stopped
        TelemetryEventKind.ERROR -> R.string.chain_event_kind_error
    },
)

@Composable
private fun telemetryEventSeverityLabel(severity: TelemetryEventSeverity): String = stringResource(
    when (severity) {
        TelemetryEventSeverity.INFO -> R.string.chain_event_severity_info
        TelemetryEventSeverity.WARNING -> R.string.chain_event_severity_warning
        TelemetryEventSeverity.ERROR -> R.string.chain_event_severity_error
    },
)

@Composable
private fun telemetryEventScopeLabel(
    event: TelemetryEvent,
    currentPlaybackSessionId: String?,
): String = stringResource(
    when {
        event.playbackSessionId == null -> R.string.chain_event_scope_system
        event.playbackSessionId == currentPlaybackSessionId -> R.string.chain_event_scope_current
        else -> R.string.chain_event_scope_earlier
    },
)

private fun telemetryEventAge(
    context: android.content.Context,
    event: TelemetryEvent,
    nowElapsedRealtimeMs: Long,
): String = telemetryAgeLabel(context, nowElapsedRealtimeMs - event.occurredAtElapsedRealtimeMs)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChainDiagnosticPanel(
    state: DiagnosticRecordingState,
    exportFeedback: DiagnosticExportFeedback,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onExport: () -> Unit,
) {
    val progress = when (state) {
        DiagnosticRecordingState.Idle -> null
        DiagnosticRecordingState.Restoring -> null
        is DiagnosticRecordingState.Active -> state.progress
        is DiagnosticRecordingState.Stopping -> state.progress
        is DiagnosticRecordingState.Stopped -> null
        is DiagnosticRecordingState.Recovered -> null
    }
    val recording = (state as? DiagnosticRecordingState.Stopped)?.recording
    val recovered = (state as? DiagnosticRecordingState.Recovered)?.summary
    val snapshotCount = progress?.snapshotCount ?: recording?.snapshots?.size ?: recovered?.snapshotCount
    val eventCount = progress?.eventCount ?: recording?.events?.size ?: recovered?.eventCount
    val droppedSnapshotCount = progress?.droppedSnapshotCount
        ?: recording?.droppedSnapshotCount
        ?: recovered?.droppedSnapshotCount
        ?: 0
    val droppedEventCount = progress?.droppedEventCount
        ?: recording?.droppedEventCount
        ?: recovered?.droppedEventCount
        ?: 0
    val sequenceGapCount = progress?.observedEventSequenceGapCount
        ?: recording?.observedEventSequenceGapCount
        ?: recovered?.observedEventSequenceGapCount
        ?: 0
    val isExporting = exportFeedback == DiagnosticExportFeedback.EXPORTING
    var showClearConfirmation by rememberSaveable { mutableStateOf(false) }
    val hasRetainedRecording = state is DiagnosticRecordingState.Stopped ||
        state is DiagnosticRecordingState.Recovered
    LaunchedEffect(hasRetainedRecording) {
        if (!hasRetainedRecording) showClearConfirmation = false
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vesqen.chain.diagnostics"),
        shape = RoundedCornerShape(VesqenRadii.surface),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(VesqenSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    tint = if (state is DiagnosticRecordingState.Active) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(VesqenSpacing.xs))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.chain_diagnostic_title),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = stringResource(
                            when (state) {
                                DiagnosticRecordingState.Idle -> R.string.chain_diagnostic_idle
                                DiagnosticRecordingState.Restoring -> R.string.chain_diagnostic_restoring
                                is DiagnosticRecordingState.Active -> R.string.chain_diagnostic_active
                                is DiagnosticRecordingState.Stopping -> R.string.chain_diagnostic_stopping
                                is DiagnosticRecordingState.Stopped -> R.string.chain_diagnostic_stopped
                                is DiagnosticRecordingState.Recovered -> R.string.chain_diagnostic_recovered
                            },
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("vesqen.chain.diagnostics.status"),
                    )
                }
            }
            Text(
                text = stringResource(R.string.chain_diagnostic_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (snapshotCount != null && eventCount != null) {
                Text(
                    text = stringResource(
                        R.string.chain_diagnostic_counts,
                        pluralStringResource(
                            R.plurals.chain_diagnostic_snapshot_count,
                            snapshotCount,
                            snapshotCount,
                        ),
                        pluralStringResource(
                            R.plurals.chain_diagnostic_event_count,
                            eventCount,
                            eventCount,
                        ),
                    ),
                    style = VesqenDataStyle,
                    modifier = Modifier.testTag("vesqen.chain.diagnostics.counts"),
                )
            }
            if (droppedSnapshotCount > 0 || droppedEventCount > 0 || sequenceGapCount > 0) {
                Surface(
                    shape = RoundedCornerShape(VesqenRadii.control),
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().testTag("vesqen.chain.diagnostics.warning"),
                ) {
                    Row(
                        modifier = Modifier.padding(VesqenSpacing.sm),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(VesqenSpacing.xs))
                        Column(modifier = Modifier.weight(1f)) {
                            if (droppedSnapshotCount > 0 || droppedEventCount > 0) {
                                Text(
                                    stringResource(
                                        R.string.chain_diagnostic_dropped_warning,
                                        pluralStringResource(
                                            R.plurals.chain_diagnostic_dropped_snapshot_count,
                                            droppedSnapshotCount.pluralQuantity(),
                                            droppedSnapshotCount,
                                        ),
                                        pluralStringResource(
                                            R.plurals.chain_diagnostic_dropped_event_count,
                                            droppedEventCount.pluralQuantity(),
                                            droppedEventCount,
                                        ),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (sequenceGapCount > 0) {
                                Text(
                                    pluralStringResource(
                                        R.plurals.chain_diagnostic_sequence_warning,
                                        sequenceGapCount.pluralQuantity(),
                                        sequenceGapCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            (recording?.termination ?: recovered?.termination)?.let { termination ->
                if (termination != DiagnosticRecordingTermination.USER_STOPPED) {
                    Text(
                        text = diagnosticTerminationLabel(termination),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (termination == DiagnosticRecordingTermination.SOURCE_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.testTag("vesqen.chain.diagnostics.termination"),
                    )
                }
            }
            diagnosticExportFeedback(exportFeedback)?.let { feedback ->
                Text(
                    text = feedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (
                        exportFeedback == DiagnosticExportFeedback.WRITE_FAILED ||
                        exportFeedback == DiagnosticExportFeedback.DESTINATION_UNAVAILABLE ||
                        exportFeedback == DiagnosticExportFeedback.NO_STOPPED_RECORDING
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.testTag("vesqen.chain.diagnostics.export-status"),
                )
            }
            if (state is DiagnosticRecordingState.Stopping || isExporting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
            ) {
                when (state) {
                    DiagnosticRecordingState.Idle -> Button(
                        onClick = onStart,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.start"),
                    ) {
                        Icon(Icons.Filled.FiberManualRecord, contentDescription = null)
                        Spacer(Modifier.width(VesqenSpacing.xs))
                        Text(stringResource(R.string.chain_diagnostic_start))
                    }
                    DiagnosticRecordingState.Restoring -> Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.chain_diagnostic_restoring_action))
                    }
                    is DiagnosticRecordingState.Active -> Button(
                        onClick = onStop,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.stop"),
                    ) {
                        Icon(Icons.Filled.StopCircle, contentDescription = null)
                        Spacer(Modifier.width(VesqenSpacing.xs))
                        Text(stringResource(R.string.chain_diagnostic_stop))
                    }
                    is DiagnosticRecordingState.Stopping -> Button(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.stop"),
                    ) {
                        Icon(Icons.Filled.StopCircle, contentDescription = null)
                        Spacer(Modifier.width(VesqenSpacing.xs))
                        Text(stringResource(R.string.chain_diagnostic_stopping_action))
                    }
                    is DiagnosticRecordingState.Stopped,
                    is DiagnosticRecordingState.Recovered -> {
                        Button(
                            onClick = onExport,
                            enabled = !isExporting,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.export"),
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(Modifier.width(VesqenSpacing.xs))
                            Text(stringResource(R.string.chain_diagnostic_export))
                        }
                        OutlinedButton(
                            onClick = { showClearConfirmation = true },
                            enabled = !isExporting,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.clear"),
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null)
                            Spacer(Modifier.width(VesqenSpacing.xs))
                            Text(stringResource(R.string.chain_diagnostic_clear))
                        }
                    }
                }
            }
        }
    }
    if (showClearConfirmation && hasRetainedRecording) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text(stringResource(R.string.chain_diagnostic_clear_confirm_title)) },
            text = { Text(stringResource(R.string.chain_diagnostic_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirmation = false
                        onClear()
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.clear-confirm"),
                ) {
                    Text(
                        text = stringResource(R.string.chain_diagnostic_clear_confirm_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirmation = false },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.chain.diagnostics.clear-cancel"),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

private fun Long.pluralQuantity(): Int = coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

@Composable
private fun diagnosticTerminationLabel(termination: DiagnosticRecordingTermination): String = stringResource(
    when (termination) {
        DiagnosticRecordingTermination.USER_STOPPED -> R.string.chain_diagnostic_termination_user
        DiagnosticRecordingTermination.PLAYBACK_STOPPED -> R.string.chain_diagnostic_termination_playback_stopped
        DiagnosticRecordingTermination.SOURCE_COMPLETED -> R.string.chain_diagnostic_termination_completed
        DiagnosticRecordingTermination.SOURCE_FAILED -> R.string.chain_diagnostic_termination_failed
        DiagnosticRecordingTermination.STORAGE_FAILED -> R.string.chain_diagnostic_termination_storage_failed
        DiagnosticRecordingTermination.OWNER_CANCELLED -> R.string.chain_diagnostic_termination_cancelled
        DiagnosticRecordingTermination.PROCESS_TERMINATED -> R.string.chain_diagnostic_termination_process_terminated
    },
)

@Composable
private fun diagnosticExportFeedback(feedback: DiagnosticExportFeedback): String? = when (feedback) {
    DiagnosticExportFeedback.NONE -> null
    DiagnosticExportFeedback.EXPORTING -> stringResource(R.string.chain_diagnostic_exporting)
    DiagnosticExportFeedback.SUCCESS -> stringResource(R.string.chain_diagnostic_export_success)
    DiagnosticExportFeedback.CANCELLED -> stringResource(R.string.chain_diagnostic_export_cancelled)
    DiagnosticExportFeedback.NO_STOPPED_RECORDING ->
        stringResource(R.string.chain_diagnostic_export_no_recording)
    DiagnosticExportFeedback.DESTINATION_UNAVAILABLE ->
        stringResource(R.string.chain_diagnostic_export_destination_failed)
    DiagnosticExportFeedback.WRITE_FAILED -> stringResource(R.string.chain_diagnostic_export_write_failed)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChainDashboardControls(
    preferences: ChainDashboardPreferences,
    onPreferencesChanged: (ChainDashboardPreferences) -> Unit,
    onCustomize: () -> Unit,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("vesqen.chain.dashboard-controls"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val perRow = when {
                maxWidth < 260.dp || LocalDensity.current.fontScale >= ChainLargeTextFontScale -> 1
                maxWidth < 560.dp -> 2
                else -> 4
            }
            val controls = listOf<@Composable (Modifier) -> Unit>(
                { control ->
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_view_mode), viewModeLabel(preferences.viewMode),
                        ChainMetricViewMode.entries.map { it to viewModeLabel(it) },
                        { onPreferencesChanged(preferences.copy(viewMode = it)) }, "vesqen.chain.control.view", control,
                    )
                },
                { control ->
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_refresh_interval), refreshIntervalLabel(preferences.refreshInterval),
                        TelemetryRefreshInterval.entries.map { it to refreshIntervalLabel(it) },
                        { onPreferencesChanged(preferences.copy(refreshInterval = it)) }, "vesqen.chain.control.refresh", control,
                    )
                },
                { control ->
                    // Opens the four controls below it, so it carries the same marker as a metric.
                    val toggleState = evidenceToggleState(showSettings)
                    ChainControlButton(
                        label = stringResource(R.string.chain_control_sampling),
                        onClick = { showSettings = !showSettings },
                        modifier = control.testTag("vesqen.chain.control.settings").semantics { stateDescription = toggleState },
                    ) { ExpandMarker(showSettings) }
                },
                { control ->
                    ChainControlButton(
                        label = stringResource(R.string.chain_control_layout),
                        onClick = onCustomize,
                        modifier = control.testTag("vesqen.chain.customize"),
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, Modifier.size(20.dp)) }
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                controls.chunked(perRow).forEach { row ->
                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { it(Modifier.weight(1f).fillMaxHeight()) }
                    }
                }
            }
        }
        if (showSettings) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val controlModifier = if (
                    maxWidth < 300.dp || LocalDensity.current.fontScale >= ChainLargeTextFontScale
                ) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier.width((maxWidth - 8.dp) / 2)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_unit_display), unitDisplayModeLabel(preferences.unitDisplayMode),
                        ChainUnitDisplayMode.entries.map { it to unitDisplayModeLabel(it) },
                        { onPreferencesChanged(preferences.copy(unitDisplayMode = it)) }, "vesqen.chain.control.units", controlModifier,
                    )
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_power_mode), powerModeLabel(preferences.powerMode),
                        TelemetryPowerMode.entries.map { it to powerModeLabel(it) },
                        { onPreferencesChanged(preferences.copy(powerMode = it)) }, "vesqen.chain.control.power", controlModifier,
                    )
                    val minimumWindowMs = effectiveTelemetryIntervalMs(preferences.refreshInterval, preferences.powerMode)
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_derived_window), derivedWindowLabel(preferences.derivedWindow),
                        ChainDerivedWindow.entries.filter { it.milliseconds >= minimumWindowMs }.map { it to derivedWindowLabel(it) },
                        { onPreferencesChanged(preferences.copy(derivedWindow = it)) }, "vesqen.chain.control.window", controlModifier,
                    )
                    ChainOptionMenuButton(
                        stringResource(R.string.chain_history_length), historyLengthLabel(preferences.historyLength),
                        ChainHistoryLength.entries.map { it to historyLengthLabel(it) },
                        { onPreferencesChanged(preferences.copy(historyLength = it)) }, "vesqen.chain.control.history", controlModifier,
                    )
                }
            }
        }
    }
}

/** A named entry of the dashboard's controls; [marker] shows what it does, opening in place or a sheet. */
@Composable
private fun ChainControlButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, marker: @Composable () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(VesqenRadii.control),
        contentPadding = PaddingValues(horizontal = VesqenSpacing.sm, vertical = VesqenSpacing.xs),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(VesqenSpacing.xs))
        marker()
    }
}

@Composable
private fun <T> ChainOptionMenuButton(
    label: String,
    value: String,
    options: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxSize()
                .heightIn(min = 48.dp)
                .testTag(testTag)
                .semantics { stateDescription = value },
            shape = RoundedCornerShape(VesqenRadii.control),
            contentPadding = PaddingValues(
                horizontal = VesqenSpacing.sm,
                vertical = VesqenSpacing.xs,
            ),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Spacer(Modifier.width(VesqenSpacing.xs))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        PaperMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (option, optionLabel) ->
                PaperMenuItem(
                    label = optionLabel,
                    onClick = {
                        expanded = false
                        onSelected(option)
                    },
                    selected = optionLabel == value,
                )
            }
        }
    }
}

@Composable
private fun viewModeLabel(mode: ChainMetricViewMode): String = stringResource(
    when (mode) {
        ChainMetricViewMode.COMPACT -> R.string.chain_view_compact
        ChainMetricViewMode.DETAILED -> R.string.chain_view_detailed
        ChainMetricViewMode.CHART -> R.string.chain_view_chart
    },
)

@Composable
private fun unitDisplayModeLabel(mode: ChainUnitDisplayMode): String = stringResource(
    when (mode) {
        ChainUnitDisplayMode.AUTO -> R.string.chain_unit_display_auto
        ChainUnitDisplayMode.SI -> R.string.chain_unit_display_si
        ChainUnitDisplayMode.RAW -> R.string.chain_unit_display_raw
    },
)

@Composable
internal fun refreshIntervalLabel(interval: TelemetryRefreshInterval): String = stringResource(
    when (interval) {
        TelemetryRefreshInterval.QUARTER_SECOND -> R.string.chain_refresh_250ms
        TelemetryRefreshInterval.HALF_SECOND -> R.string.chain_refresh_500ms
        TelemetryRefreshInterval.ONE_SECOND -> R.string.chain_refresh_1s
        TelemetryRefreshInterval.TWO_SECONDS -> R.string.chain_refresh_2s
        TelemetryRefreshInterval.FIVE_SECONDS -> R.string.chain_refresh_5s
    },
)

@Composable
private fun powerModeLabel(mode: TelemetryPowerMode): String = stringResource(
    when (mode) {
        TelemetryPowerMode.STANDARD -> R.string.chain_power_standard
        TelemetryPowerMode.LOW_POWER -> R.string.chain_power_low
    },
)

@Composable
private fun derivedWindowLabel(window: ChainDerivedWindow): String = stringResource(
    when (window) {
        ChainDerivedWindow.QUARTER_SECOND -> R.string.chain_duration_250ms
        ChainDerivedWindow.HALF_SECOND -> R.string.chain_duration_500ms
        ChainDerivedWindow.ONE_SECOND -> R.string.chain_duration_1s
        ChainDerivedWindow.TWO_SECONDS -> R.string.chain_duration_2s
        ChainDerivedWindow.FIVE_SECONDS -> R.string.chain_duration_5s
        ChainDerivedWindow.TEN_SECONDS -> R.string.chain_duration_10s
        ChainDerivedWindow.THIRTY_SECONDS -> R.string.chain_duration_30s
        ChainDerivedWindow.ONE_MINUTE -> R.string.chain_duration_1m
    },
)

@Composable
private fun historyLengthLabel(length: ChainHistoryLength): String = stringResource(
    when (length) {
        ChainHistoryLength.FIFTEEN_SECONDS -> R.string.chain_duration_15s
        ChainHistoryLength.THIRTY_SECONDS -> R.string.chain_duration_30s
        ChainHistoryLength.ONE_MINUTE -> R.string.chain_duration_1m
        ChainHistoryLength.TWO_MINUTES -> R.string.chain_duration_2m
        ChainHistoryLength.FIVE_MINUTES -> R.string.chain_duration_5m
    },
)

@Composable
private fun ChainSectionHeading(text: String, pinned: Boolean) {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (pinned) Icon(Icons.Filled.PushPin, contentDescription = null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.semantics { heading() })
        }
        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/**
 * One metric of a group's card: its name and value, then one line of evidence. Compact shows the
 * confidence or the reason a value is missing; the other views add the source and window. Opened, the
 * row lists source, method, window and time, each on its own line.
 */
@Composable
private fun ChainMetricRow(
    metricId: TelemetryMetricId,
    evidence: TelemetryEvidence?,
    /** The value was not read during this playback; see [ChainPageState.kept]. */
    kept: Boolean,
    /** The readings are another track's: they only keep the row's room, see [ChainPageState.CHANGING]. */
    ofOtherTrack: Boolean,
    viewMode: ChainMetricViewMode,
    unitDisplayMode: ChainUnitDisplayMode,
    nowElapsedRealtimeMs: Long,
    history: List<ChainHistoryPoint>,
    expectedCadenceMs: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val label = telemetryMetricLabel(context, metricId)
    val toggleState = evidenceToggleState(expanded)
    val reading = evidence?.reading
    val value = if (evidence == null) {
        stringResource(R.string.chain_sampling_starting_short)
    } else {
        chainMetricDisplayValue(metricId, reading, rememberedTelemetryReading(reading, unitDisplayMode))
    }
    val numeric = reading is TelemetryReading.Integer || reading is TelemetryReading.Decimal
    val largeText = LocalDensity.current.fontScale >= ChainLargeTextFontScale
    val chartableUnit = (reading as? TelemetryReading.Integer)?.unit ?: (reading as? TelemetryReading.Decimal)?.unit
    val chartDescription = chartableUnit?.takeIf { viewMode == ChainMetricViewMode.CHART }?.let {
        chartSummary(context, label, history, it, expectedCadenceMs, unitDisplayMode)
    }
    val chartEvidenceSummary = chartDescription?.let { chainChartEvidenceSummary(context, history, expectedCadenceMs) }

    Column(
        modifier = modifier
            .testTag("vesqen.chain.metric.${metricId.value}")
            .clickable(onClickLabel = stringResource(R.string.chain_evidence_details), role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { stateDescription = toggleState }
            .heightIn(min = 48.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // Unscaled numbers are the long ones; they always get a line of their own.
        val stacked = largeText || (numeric && unitDisplayMode == ChainUnitDisplayMode.RAW)
        val valueStyle = when {
            reading == null -> MaterialTheme.typography.bodyMedium
            // A decoder's or device's name is long: in large text the smaller style keeps a common one
            // on one line.
            largeText && !numeric -> VesqenDataStyle
            // #35: tabular digits keep the width steady; monospace spread "96  kHz" apart.
            else -> MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum")
        }
        ChainReadingLine(
            stacked = stacked,
            steady = numeric,
            label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
            value = {
                Text(
                    text = value,
                    style = valueStyle,
                    // Full ink is for this playback's values. The summary shows "—" instead of kept
                    // ones; here they stay readable, in grey until they are read again (#492).
                    color = if (reading != null && !kept) MaterialTheme.colorScheme.onSurface else muted,
                    modifier = Modifier.testTag("vesqen.chain.metric-value.${metricId.value}")
                        .then(if (ofOtherTrack) Modifier.heldAs("—", valueStyle, muted, atEnd = !stacked) else Modifier),
                )
            },
            marker = { FirstLineBox(MaterialTheme.typography.bodyMedium) { ExpandMarker(expanded) } },
        )
        Column(Modifier.heldBlank(ofOtherTrack), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val showProvenance = viewMode != ChainMetricViewMode.COMPACT
            if (evidence == null) {
                // Not read yet: the line its evidence will take, so the first reading moves no row.
                Text(stringResource(R.string.chain_sampling_starting_short), Modifier.heldBlank(true), style = evidenceStyle())
            } else {
                // A missing value is named once, above; this line says why (#493).
                val claim = if (evidence is TelemetryEvidence.Unavailable) {
                    telemetryEvidenceMethod(context, evidence)
                } else {
                    telemetryConfidenceLabel(context, evidence)
                }
                val provenance = if (showProvenance && !expanded) {
                    listOfNotNull(evidence.source?.let { telemetryEvidenceSource(context, evidence) }, telemetryEvidenceWindow(context, evidence))
                } else {
                    emptyList()
                }
                ChainEvidenceLine(evidence.confidence, (listOfNotNull(claim) + provenance).joinToString(" · "))
                if (expanded) evidenceDetails(context, evidence, nowElapsedRealtimeMs).forEach {
                    Text(it, style = evidenceStyle(), color = muted)
                }
            }
            if (showProvenance || expanded) (reading as? TelemetryReading.UsbInventory)?.let { ChainUsbInventoryDetails(it.value) }
            if (chartDescription != null) {
                ChainMetricChart(
                    points = history,
                    description = listOfNotNull(
                        chartDescription,
                        chartEvidenceSummary?.accessibilityDescription,
                    ).joinToString(" "),
                    color = MaterialTheme.colorScheme.primary,
                    expectedCadenceMs = expectedCadenceMs,
                    modifier = Modifier.testTag("vesqen.chain.chart.${metricId.value}"),
                )
                Text(
                    text = stringResource(
                        R.string.chain_chart_span,
                        telemetryHistorySpan(context, history),
                    ),
                    style = evidenceStyle(),
                    color = muted,
                )
                chartEvidenceSummary?.let { summary ->
                    ChainChartEvidenceSummary(
                        summary = summary,
                        modifier = Modifier.testTag("vesqen.chain.chart-evidence.${metricId.value}"),
                    )
                }
            } else if (viewMode == ChainMetricViewMode.CHART && chartableUnit != null) {
                Text(
                    text = stringResource(R.string.chain_chart_collecting),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
    }
}

/**
 * A metric's name with its value and the [marker] at the end of the line. [steady] values change while
 * they are read: they keep a fixed column, so a new digit can neither rewrap the name nor move the
 * rows below. Other values drop under the name, with the full width, when the two do not fit, as does
 * every value when [stacked].
 */
@Composable
private fun ChainReadingLine(
    stacked: Boolean,
    steady: Boolean,
    label: @Composable () -> Unit,
    value: @Composable () -> Unit,
    marker: @Composable () -> Unit,
) {
    Layout(contents = listOf(label, value, marker)) { (labels, values, markers), constraints ->
        val markerPlaceable = markers.first().measure(Constraints())
        val width = constraints.maxWidth - markerPlaceable.width - VesqenSpacing.xs.roundToPx()
        val gap = 12.dp.roundToPx()
        val column = (width * SteadyValueShare).roundToInt()
        val natural = values.first().maxIntrinsicWidth(Constraints.Infinity)
        val beside = !stacked &&
            (steady || natural <= column || labels.first().maxIntrinsicWidth(Constraints.Infinity) + gap + natural <= width)
        val valueWidth = if (!beside) constraints.maxWidth else if (steady) column else natural
        val valuePlaceable = values.first().measure(Constraints(maxWidth = valueWidth))
        val labelPlaceable = labels.first().measure(
            Constraints(maxWidth = if (beside) (width - gap - valueWidth).coerceAtLeast(0) else width),
        )
        val valueTop = if (beside) {
            (labelPlaceable[FirstBaseline] - valuePlaceable[FirstBaseline]).coerceAtLeast(0)
        } else {
            labelPlaceable.height + 2.dp.roundToPx()
        }
        val height = maxOf(labelPlaceable.height, valueTop + valuePlaceable.height, markerPlaceable.height)
        layout(constraints.maxWidth, height) {
            labelPlaceable.placeRelative(0, 0)
            valuePlaceable.placeRelative(if (beside) width - valuePlaceable.width else 0, valueTop)
            markerPlaceable.placeRelative(constraints.maxWidth - markerPlaceable.width, 0)
        }
    }
}

/** Room for "1,411.2 kbps" beside a name at the narrowest width that does not stack. */
private const val SteadyValueShare = .42f

private data class ChainChartEvidenceProfile(
    val confidence: TelemetryConfidence,
    val sourceId: String?,
    val windowDurationMs: Long?,
)

private data class ChainChartEvidenceSummaryContent(
    val title: String,
    val profiles: List<String>,
) {
    val accessibilityDescription: String = (listOf(title) + profiles).joinToString(". ")
}

private fun chainChartEvidenceSummary(
    context: android.content.Context,
    points: List<ChainHistoryPoint>,
    expectedCadenceMs: Long,
): ChainChartEvidenceSummaryContent? {
    val segments = segmentChartHistory(points, expectedCadenceMs)
    if (segments.isEmpty()) return null
    val profiles = segments.groupBy { segment ->
        segment.first().let { point ->
            ChainChartEvidenceProfile(
                confidence = point.confidence,
                sourceId = point.sourceId,
                windowDurationMs = point.windowDurationMs,
            )
        }
    }
    val segmentCount = context.resources.getQuantityString(
        R.plurals.chain_chart_evidence_segment_count,
        segments.size,
        segments.size,
    )
    return ChainChartEvidenceSummaryContent(
        title = context.getString(R.string.chain_chart_evidence_title, segmentCount),
        profiles = profiles.map { (profile, matchingSegments) ->
            val confidence = telemetryConfidenceLabel(context, profile.confidence)
            val source = profile.sourceId?.let { sourceId ->
                telemetrySourceLabelResource(sourceId)?.let(context::getString) ?: sourceId
            } ?: context.getString(R.string.chain_source_not_available)
            val window = profile.windowDurationMs?.let { durationMs ->
                context.getString(
                    R.string.chain_window_value,
                    formatSeconds(context, durationMs / 1_000.0),
                )
            } ?: context.getString(R.string.chain_chart_evidence_instant)
            val sampleCount = matchingSegments.sumOf { it.size }
            val sampleCountLabel = context.resources.getQuantityString(
                R.plurals.chain_chart_sample_count,
                sampleCount,
                sampleCount,
            )
            val matchingSegmentCountLabel = context.resources.getQuantityString(
                R.plurals.chain_chart_evidence_segment_count,
                matchingSegments.size,
                matchingSegments.size,
            )
            context.getString(
                R.string.chain_chart_evidence_profile,
                confidence,
                source,
                window,
                sampleCountLabel,
                matchingSegmentCountLabel,
            )
        },
    )
}

@Composable
private fun ChainChartEvidenceSummary(
    summary: ChainChartEvidenceSummaryContent,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
    ) {
        Text(
            text = summary.title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        summary.profiles.forEach { profile ->
            Text(
                text = profile,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChainUsbInventoryDetails(inventory: UsbInventoryReading) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val unnamedDevice = stringResource(R.string.chain_usb_unnamed_device)
    val unnamedEndpoint = stringResource(R.string.chain_usb_unnamed_endpoint)
    val permissionGranted = stringResource(R.string.chain_usb_permission_granted)
    val permissionNotGranted = stringResource(R.string.chain_usb_permission_not_granted)
    val anyValue = stringResource(R.string.chain_usb_any_value)
    val unavailable = stringResource(R.string.unavailable)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.chain_usb_independent_observations),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.chain_usb_host_devices),
            style = MaterialTheme.typography.labelLarge,
        )
        if (inventory.hostDevices.isEmpty()) {
            Text(
                text = stringResource(R.string.chain_usb_none_reported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            inventory.hostDevices.forEachIndexed { deviceIndex, device ->
                val name = listOfNotNull(device.manufacturerName, device.productName)
                    .filter(String::isNotBlank)
                    .joinToString(" ")
                    .ifBlank { unnamedDevice }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vesqen.chain.usb.host.$deviceIndex"),
                    verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            R.string.chain_usb_host_identity,
                            formatUsbDescriptor(device.vendorId, 4),
                            formatUsbDescriptor(device.productId, 4),
                            if (device.permissionGranted) permissionGranted else permissionNotGranted,
                        ),
                        style = VesqenDataStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("vesqen.chain.usb.host.$deviceIndex.identity"),
                    )
                    if (device.audioInterfaces.isEmpty()) {
                        Text(
                            text = stringResource(R.string.chain_usb_no_audio_interfaces),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        device.audioInterfaces.forEachIndexed { interfaceIndex, audioInterface ->
                            Text(
                                text = stringResource(
                                    R.string.chain_usb_audio_interface,
                                    interfaceIndex + 1,
                                    formatUsbDescriptor(audioInterface.interfaceClass, 2),
                                    formatUsbDescriptor(audioInterface.interfaceSubclass, 2),
                                    formatUsbDescriptor(audioInterface.interfaceProtocol, 2),
                                ),
                                style = VesqenDataStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag(
                                    "vesqen.chain.usb.host.$deviceIndex.interface.$interfaceIndex",
                                ),
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.chain_usb_audio_endpoints),
            style = MaterialTheme.typography.labelLarge,
        )
        if (inventory.audioOutputEndpoints.isEmpty()) {
            Text(
                text = stringResource(R.string.chain_usb_none_reported),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            inventory.audioOutputEndpoints.forEach { endpoint ->
                val endpointName = endpoint.productName
                    ?.takeIf(String::isNotBlank)
                    ?: unnamedEndpoint
                // The unit goes with each rate, never after "any reported value" or "Unavailable".
                val sampleRates = if (endpoint.arbitrarySampleRate) {
                    anyValue
                } else {
                    endpoint.sampleRatesHz.joinToString { resources.getString(R.string.chain_unit_hz, it.toString()) }
                        .ifBlank { unavailable }
                }
                val channelCounts = if (endpoint.arbitraryChannelCount) {
                    anyValue
                } else {
                    endpoint.channelCounts.joinToString().ifBlank { unavailable }
                }
                val encodings = if (endpoint.arbitraryEncoding) {
                    anyValue
                } else {
                    endpoint.encodings.joinToString().ifBlank { unavailable }
                }
                Text(
                    text = stringResource(R.string.chain_usb_endpoint_value, endpointName, localizedTelemetryText(context, endpoint.type)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(
                        R.string.chain_usb_endpoint_capabilities,
                        sampleRates,
                        channelCounts,
                        encodings,
                    ),
                    style = VesqenDataStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun formatUsbDescriptor(value: Int, minimumDigits: Int): String =
    String.format(Locale.ROOT, "0x%0${minimumDigits}X", value)

@Composable
private fun ChainEvidenceLine(confidence: TelemetryConfidence, text: String) {
    val icon = when (confidence) {
        TelemetryConfidence.MEASURED -> Icons.Filled.Sensors
        TelemetryConfidence.DERIVED -> Icons.Filled.Functions
        TelemetryConfidence.ESTIMATED -> Icons.Filled.Speed
        TelemetryConfidence.UNAVAILABLE -> Icons.AutoMirrored.Filled.HelpOutline
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        FirstLineBox(evidenceStyle()) {
            val size = with(LocalDensity.current) { evidenceStyle().fontSize.toDp() }
            Icon(icon, null, Modifier.size(size), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(text, style = evidenceStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ChainMetricChart(
    points: List<ChainHistoryPoint>,
    description: String,
    color: Color,
    expectedCadenceMs: Long,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .semantics { contentDescription = description },
    ) {
        if (points.isEmpty()) return@Canvas
        val minimum = points.minOf { it.value }
        val maximum = points.maxOf { it.value }
        val span = (maximum - minimum).takeIf { it > 0.0 } ?: 1.0
        val firstElapsedRealtimeMs = points.first().elapsedRealtimeMs
        val lastElapsedRealtimeMs = points.last().elapsedRealtimeMs
        fun x(point: ChainHistoryPoint): Float = size.width * elapsedChartFraction(
            elapsedRealtimeMs = point.elapsedRealtimeMs,
            firstElapsedRealtimeMs = firstElapsedRealtimeMs,
            lastElapsedRealtimeMs = lastElapsedRealtimeMs,
        )
        fun y(point: ChainHistoryPoint): Float =
            size.height - ((point.value - minimum) / span * size.height).toFloat()
        points.forEach { point ->
            drawCircle(color = color, radius = 2.dp.toPx(), center = Offset(x(point), y(point)))
        }
        segmentChartHistory(points, expectedCadenceMs).forEach { segment ->
            segment.zipWithNext().forEach { (first, second) ->
                drawLine(
                    color = color,
                    start = Offset(x(first), y(first)),
                    end = Offset(x(second), y(second)),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

internal fun ChainObservationState.lastSnapshot(): TelemetrySnapshot? = when (this) {
    is ChainObservationState.Content -> snapshot
    is ChainObservationState.Failed -> lastSnapshot
    ChainObservationState.Waiting -> null
}
