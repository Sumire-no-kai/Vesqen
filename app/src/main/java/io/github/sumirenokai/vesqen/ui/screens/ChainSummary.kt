package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.chain.AppSegmentAssessment
import io.github.sumirenokai.vesqen.chain.AppSegmentCheck
import io.github.sumirenokai.vesqen.chain.AppSegmentCondition
import io.github.sumirenokai.vesqen.chain.AppSegmentMetricIds
import io.github.sumirenokai.vesqen.chain.AppSegmentStatus
import io.github.sumirenokai.vesqen.chain.SegmentReason
import io.github.sumirenokai.vesqen.chain.SourceCompression
import io.github.sumirenokai.vesqen.chain.assessAppSegment
import io.github.sumirenokai.vesqen.library.dsdRateLabel
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.UsbOutputPhase
import io.github.sumirenokai.vesqen.playback.UsbOutputStatus
import io.github.sumirenokai.vesqen.telemetry.TelemetryEvidence
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetric
import io.github.sumirenokai.vesqen.telemetry.TelemetryReading
import io.github.sumirenokai.vesqen.telemetry.TelemetryUnavailableReason
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricCatalog as Metrics
import io.github.sumirenokai.vesqen.telemetry.TelemetryMetricId
import io.github.sumirenokai.vesqen.telemetry.TelemetryPowerMode
import io.github.sumirenokai.vesqen.telemetry.TelemetryRefreshInterval
import io.github.sumirenokai.vesqen.telemetry.TelemetrySnapshot
import io.github.sumirenokai.vesqen.ui.chain.ChainObservationState
import io.github.sumirenokai.vesqen.ui.chain.ChainUnitDisplayMode
import io.github.sumirenokai.vesqen.ui.chain.OutputRouteKind
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecIsNominallyLossless
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecIsUnnamed
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecName
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecNeedsPermission
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecSettingsSummary
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecSummary
import io.github.sumirenokai.vesqen.ui.chain.bluetoothCodecUnavailableText
import io.github.sumirenokai.vesqen.ui.chain.describesLastPlayback
import io.github.sumirenokai.vesqen.ui.chain.effectiveTelemetryRefreshInterval
import io.github.sumirenokai.vesqen.ui.chain.formatTelemetryReading
import io.github.sumirenokai.vesqen.ui.chain.isTelemetrySnapshotStale
import io.github.sumirenokai.vesqen.ui.chain.missingMetricCount
import io.github.sumirenokai.vesqen.ui.chain.outputRoute
import io.github.sumirenokai.vesqen.ui.chain.telemetryConfidenceLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetryConfidenceLabelResource
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceAge
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceMethod
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceSource
import io.github.sumirenokai.vesqen.ui.chain.telemetryEvidenceWindow
import io.github.sumirenokai.vesqen.ui.chain.telemetryMetricLabel
import io.github.sumirenokai.vesqen.ui.chain.telemetrySnapshotMaxAgeMs
import io.github.sumirenokai.vesqen.ui.components.BluetoothCodecPermissionButton
import io.github.sumirenokai.vesqen.ui.components.FirstLineBox
import io.github.sumirenokai.vesqen.ui.components.OutputStatusChip
import io.github.sumirenokai.vesqen.ui.components.PageWidth
import io.github.sumirenokai.vesqen.ui.components.hairlineBorder
import io.github.sumirenokai.vesqen.ui.theme.LargestFirstAutoSize
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenIcons
import io.github.sumirenokai.vesqen.ui.theme.VesqenRadii
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import io.github.sumirenokai.vesqen.ui.theme.pageTitle
import io.github.sumirenokai.vesqen.ui.theme.rememberVesqenMotionPolicy

/** The five stations of B's "current playback path" (spec §5), in signal order. */
internal enum class ChainStation(@StringRes val label: Int, val tag: String) {
    SOURCE(R.string.chain_station_source, "source"),
    DECODER(R.string.chain_station_decoder, "decoder"),
    PROCESSING(R.string.chain_station_processing, "processing"),
    AUDIO_TRACK(R.string.chain_station_audio_track, "audio-track"),
    ROUTE(R.string.chain_station_route, "route"),
}

/** On Vesqen's own USB output there is no AudioTrack: its station shows what goes to the DAC. */
private val DirectHandoffFacts = listOf(Metrics.USB_DIRECT_WIRE_SAMPLE_RATE, Metrics.USB_DIRECT_WIRE_BIT_DEPTH)

private fun Map<TelemetryMetricId, TelemetryMetric>.ownOutputPlays(): Boolean =
    this[Metrics.USB_DIRECT_WIRE_SAMPLE_RATE]?.evidence.let { it != null && it !is TelemetryEvidence.Unavailable }

/** Facts each station shows; processing summarises its flags instead (see [ChainProcessingFact]). */
internal val ChainStationFacts: Map<ChainStation, List<TelemetryMetricId>> = mapOf(
    ChainStation.SOURCE to listOf(Metrics.SOURCE_CODEC_LABEL, Metrics.SOURCE_SAMPLE_RATE, Metrics.SOURCE_BIT_DEPTH),
    ChainStation.DECODER to listOf(Metrics.DECODER_NAME, Metrics.DECODER_PATH),
    ChainStation.PROCESSING to emptyList(),
    ChainStation.AUDIO_TRACK to listOf(Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.PLAYBACK_AUDIO_TRACK_ENCODING),
    ChainStation.ROUTE to listOf(Metrics.ROUTE_SELECTED_SYSTEM_NAME),
)

/**
 * B §5 pinned readings: what is playing, what Vesqen hands Android, where Android sends it and
 * whether playback kept up. Each card sums up facts the path below shows in full; CPU and power
 * stay in the advanced dashboard (owner decision, 2026-10-16).
 */
internal enum class ChainPinnedReading(@StringRes val label: Int, val tag: String) {
    SOURCE(R.string.chain_station_source, "source"),
    HANDOFF(R.string.chain_pinned_handoff, "handoff"),
    OUTPUT(R.string.chain_pinned_output, "output"),
    UNDERRUNS(R.string.chain_pinned_underruns, "underruns"),
}

private val ChainPinnedMetricIds = setOf(
    Metrics.SOURCE_CODEC_LABEL,
    Metrics.SOURCE_BIT_DEPTH,
    Metrics.SOURCE_SAMPLE_RATE,
    Metrics.SOURCE_AVERAGE_BITRATE,
    Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE,
    Metrics.PLAYBACK_AUDIO_TRACK_ENCODING,
    Metrics.ROUTE_SELECTED_SYSTEM_TYPE,
    Metrics.ROUTE_ANTICIPATED_TYPE,
    Metrics.ROUTE_SELECTED_SYSTEM_NAME,
    Metrics.PLAYBACK_UNDERRUN_COUNT,
    Metrics.USB_DIRECT_WIRE_SAMPLE_RATE,
    Metrics.USB_DIRECT_WIRE_BIT_DEPTH,
    Metrics.USB_DIRECT_PROTOCOL,
    Metrics.USB_DIRECT_SYNC_TYPE,
    Metrics.USB_DIRECT_UNDERRUNS,
    Metrics.USB_DIRECT_FAILED_PACKETS,
    Metrics.USB_DIRECT_LOST_FRAMES,
)

/** The codec Android reports for a Bluetooth route (#73), stated in the system's part. */
private val BluetoothCodecMetricIds = setOf(
    Metrics.ROUTE_BLUETOOTH_CODEC,
    Metrics.ROUTE_BLUETOOTH_CONFIGURATION,
    Metrics.ROUTE_BLUETOOTH_CONFIGURED_BITRATE,
)

/** Everything the summary reads. Chain observes exactly these, and only while it is visible. */
internal val ChainSummaryMetricIds: Set<TelemetryMetricId> =
    Metrics.defaultIds + ChainStationFacts.values.flatten() + ChainPinnedMetricIds + AppSegmentMetricIds +
        BluetoothCodecMetricIds

/** The processing conditions of the segment verdict and the flag each one reads, in station order. */
private val ProcessingFlags = listOf(
    AppSegmentCondition.SPEED to Metrics.PROCESSING_SPEED,
    AppSegmentCondition.PITCH to Metrics.PROCESSING_PITCH,
    AppSegmentCondition.PLAYER_VOLUME to Metrics.PROCESSING_PLAYER_VOLUME,
    AppSegmentCondition.SKIP_SILENCE to Metrics.PROCESSING_SKIP_SILENCE,
    AppSegmentCondition.REPLAY_GAIN to Metrics.PROCESSING_REPLAY_GAIN_ACTIVE,
    AppSegmentCondition.EQUALIZER to Metrics.PROCESSING_EQUALIZER_ACTIVE,
    AppSegmentCondition.LOUDNESS to Metrics.PROCESSING_LOUDNESS_ACTIVE,
    AppSegmentCondition.CROSSFADE to Metrics.PROCESSING_CROSSFADE_ACTIVE,
    AppSegmentCondition.APP_DSP to Metrics.PROCESSING_APP_DSP_ACTIVE,
    AppSegmentCondition.DSD_CONVERSION to Metrics.PROCESSING_DSD_CONVERSION_ACTIVE,
)

/**
 * The metrics the summary shows for [metrics], which its notice counts; the rest of
 * [ChainSummaryMetricIds] feeds the verdict or appears only in the dashboard. The source card shows the
 * bit rate only without a bit depth, the output card the anticipated route only without a selected
 * type, and the Bluetooth facts appear only on a Bluetooth route.
 */
internal fun chainSummaryShownMetricIds(metrics: Map<TelemetryMetricId, TelemetryMetric>): Set<TelemetryMetricId> {
    fun read(id: TelemetryMetricId) = metrics[id]?.evidence?.reading != null
    return buildSet {
        if (metrics.ownOutputPlays()) {
            addAll(ChainStationFacts.getValue(ChainStation.SOURCE))
            addAll(ChainStationFacts.getValue(ChainStation.DECODER))
            addAll(DirectHandoffFacts)
            addAll(listOf(Metrics.USB_DIRECT_PROTOCOL, Metrics.USB_DIRECT_SYNC_TYPE, Metrics.USB_DIRECT_UNDERRUNS, Metrics.USB_DIRECT_FAILED_PACKETS, Metrics.USB_DIRECT_LOST_FRAMES))
            ProcessingFlags.mapTo(this) { it.second }
            if (!read(Metrics.SOURCE_BIT_DEPTH)) add(Metrics.SOURCE_AVERAGE_BITRATE)
            return@buildSet
        }
        addAll(ChainStationFacts.values.flatten())
        ProcessingFlags.mapTo(this) { it.second }
        add(Metrics.ROUTE_SELECTED_SYSTEM_TYPE)
        add(Metrics.PLAYBACK_UNDERRUN_COUNT)
        if (!read(Metrics.SOURCE_BIT_DEPTH)) add(Metrics.SOURCE_AVERAGE_BITRATE)
        if (!read(Metrics.ROUTE_SELECTED_SYSTEM_TYPE)) add(Metrics.ROUTE_ANTICIPATED_TYPE)
        if (outputRoute(metrics)?.kind == OutputRouteKind.BLUETOOTH) addAll(BluetoothCodecMetricIds)
    }
}

/**
 * What Chain may say about its readings. The page says it once, above the track (#492), and only
 * [CURRENT] uses live wording.
 */
internal enum class ChainPageState {
    /** No reading of this session yet. */
    SAMPLING,

    /** Playing, with readings taken since the sound came on and as recent as the refresh interval promises. */
    CURRENT,

    /**
     * This playback's own readings, but there is no sound for a moment, as while buffering or without
     * audio focus, or it has only just come back and nothing has been read since.
     */
    INTERRUPTED,

    /** Meant to be playing, but the kept readings are older than that, or the observation broke off. */
    OUT_OF_DATE,

    /** Nothing is playing; the readings are from the last playback. */
    LAST_PLAYBACK,

    /** Play was pressed after a pause, but the readings are still those of [LAST_PLAYBACK]. */
    RESUMING,

    /** Nothing is playing and this session has not played: only the file's own facts are known. */
    NOT_PLAYED,

    /** Play was pressed, but the readings are still those of [NOT_PLAYED]. */
    STARTING,

    /**
     * The track has changed and the readings are still the one before's. They give the page its
     * layout, so nothing moves until the first reading, and no value of them is shown.
     */
    CHANGING,

    /** [CHANGING] while paused, after a track that had not played: the cards were as in [NOT_PLAYED]. */
    CHANGING_UNPLAYED,
    ;

    val paused: Boolean get() = this == LAST_PLAYBACK || this == NOT_PLAYED

    /** The readings were not taken during this playback, so no value of them may pass for its own. */
    val kept: Boolean get() = paused || this == RESUMING || this == STARTING || otherTrack

    /** No playback of this session has left a reading, so the cards are the label and "—". */
    val unplayed: Boolean get() = this == NOT_PLAYED || this == STARTING || this == CHANGING_UNPLAYED

    /** The readings are the track's before this one. */
    val otherTrack: Boolean get() = this == CHANGING || this == CHANGING_UNPLAYED

    /** Over in about one refresh interval, so what the page withholds meanwhile keeps its room. */
    val passing: Boolean get() = this == INTERRUPTED || otherTrack
}

/** Facts only a playback leaves behind. A restored queue knows its file's format, but none of these. */
private val PlaybackEvidenceIds = setOf(
    Metrics.DECODER_NAME,
    Metrics.DECODER_PATH,
    Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE,
    Metrics.PLAYBACK_AUDIO_TRACK_ENCODING,
    Metrics.USB_DIRECT_WIRE_SAMPLE_RATE,
)

internal fun chainPageState(
    observation: ChainObservationState,
    playback: PlaybackSnapshot,
    nowElapsedRealtimeMs: Long,
    refreshInterval: TelemetryRefreshInterval,
    powerMode: TelemetryPowerMode,
): ChainPageState {
    val snapshot = observation.lastSnapshot() ?: return ChainPageState.SAMPLING
    val played = snapshot.metrics.any { it.id in PlaybackEvidenceIds && it.evidence.reading != null }
    // A sample taken while paused stays young enough for a moment after Play, and a page that opens may
    // first get a replay of one, so its age alone does not tell which playback it belongs to.
    fun takenSince(elapsedRealtimeMs: Long?) =
        elapsedRealtimeMs != null && snapshot.playerCapturedAtElapsedRealtimeMs >= elapsedRealtimeMs
    return when {
        playback.entrySinceElapsedRealtimeMs != null && !takenSince(playback.entrySinceElapsedRealtimeMs) ->
            if (played || playback.showsPauseAction) ChainPageState.CHANGING else ChainPageState.CHANGING_UNPLAYED
        describesLastPlayback(snapshot, playback) && !playback.showsPauseAction ->
            if (played) ChainPageState.LAST_PLAYBACK else ChainPageState.NOT_PLAYED
        observation is ChainObservationState.Failed ||
            isTelemetrySnapshotStale(snapshot, nowElapsedRealtimeMs, refreshInterval, powerMode) -> ChainPageState.OUT_OF_DATE
        // While the controller reconnects, nothing says whether the track still plays.
        !playback.isControllerReady -> ChainPageState.INTERRUPTED
        snapshot.playbackSessionId == null || !takenSince(playback.playbackStartedAtElapsedRealtimeMs) ->
            if (played) ChainPageState.RESUMING else ChainPageState.STARTING
        playback.isPlaying && takenSince(playback.soundingSinceElapsedRealtimeMs) -> ChainPageState.CURRENT
        else -> ChainPageState.INTERRUPTED
    }
}

/** B · Paper & Sound Chain summary: claim, two-segment path with evidence, pinned metrics. */
@Composable
internal fun ChainSummaryScreen(
    playback: PlaybackSnapshot,
    observationState: ChainObservationState,
    nowElapsedRealtimeMs: Long,
    refreshInterval: TelemetryRefreshInterval,
    powerMode: TelemetryPowerMode,
    unitDisplayMode: ChainUnitDisplayMode,
    onOpenAdvanced: () -> Unit,
    onUseSystemOutput: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val telemetry = observationState.lastSnapshot()
    val state = chainPageState(observationState, playback, nowElapsedRealtimeMs, refreshInterval, powerMode)
    val metrics = remember(telemetry) { telemetry?.metrics.orEmpty().associateBy(TelemetryMetric::id) }
    val maxAgeMs = telemetrySnapshotMaxAgeMs(refreshInterval, powerMode)
    // PRD F6.5.1: a verdict about Vesqen's own segment, re-evaluated as time advances. It is never
    // an output declaration, and an old snapshot yields EXPIRED rather than a stale verdict.
    val playing = state == ChainPageState.CURRENT || state == ChainPageState.OUT_OF_DATE
    val assessment = remember(telemetry, nowElapsedRealtimeMs, maxAgeMs, playing) {
        telemetry?.takeIf { playing }?.let { assessAppSegment(it, nowElapsedRealtimeMs.coerceAtLeast(0), maxAgeMs) }
    }
    // B §5: the dot flows only while fresh samples describe current playback, not while output switches.
    val live = state == ChainPageState.CURRENT && playback.usbOutputStatus.phase != UsbOutputPhase.APPLYING
    var expanded by rememberSaveable { mutableStateOf<ChainStation?>(null) }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = PageWidth.cards)
                .fillMaxWidth()
                .testTag("vesqen.chain.summary-list"),
            contentPadding = PaddingValues(
                start = VesqenSpacing.lg,
                top = VesqenSpacing.md,
                end = VesqenSpacing.lg,
                bottom = VesqenSpacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.lg),
        ) {
            // One item for both: a notice inserted as an item of its own would land above the top of a
            // list that is not scrolled, out of sight.
            item(key = "current-source") {
                Column(verticalArrangement = Arrangement.spacedBy(VesqenSpacing.md)) {
                    val notice = chainNeedsNotice(observationState, state)
                    if (notice) ChainObservationNotice(observationState, state, onRetry)
                    ChainNowPlaying(playback, state, notice, telemetry, remember(metrics) { chainSummaryShownMetricIds(metrics) })
                }
            }
            item(key = "output-status") { ChainDeclarationCard(playback, onUseSystemOutput) }
            // The headline readings sit under the claim; the path below is the detail (owner, 2026-10-16).
            item(key = "pinned") {
                ChainPinnedMetrics(
                    playback = playback,
                    metrics = metrics,
                    unitDisplayMode = unitDisplayMode,
                    state = state,
                    // Lower power stretches the cadence; the label says what the readings actually do.
                    refreshInterval = effectiveTelemetryRefreshInterval(refreshInterval, powerMode),
                )
            }
            item(key = "path") {
                ChainPath(
                    playback = playback,
                    metrics = metrics,
                    assessment = assessment,
                    state = state,
                    live = live,
                    unitDisplayMode = unitDisplayMode,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                    expanded = expanded,
                    onToggle = { station -> expanded = if (expanded == station) null else station },
                )
            }
            item(key = "boundary") {
                Text(
                    text = stringResource(R.string.chain_core_boundary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "advanced") { ChainAdvancedEntry(onOpenAdvanced) }
        }
    }
}

/**
 * Current track, shared by the summary and the advanced dashboard. The line under its title and artist is
 * the page's one statement about playback and the readings (#492), and it stays in place when playback
 * pauses or resumes. Beside a [notice] ([chainNeedsNotice]) it says only whether the track plays.
 */
@Composable
internal fun ChainNowPlaying(
    playback: PlaybackSnapshot,
    state: ChainPageState,
    notice: Boolean,
    snapshot: TelemetrySnapshot? = null,
    /** The metrics the page shows; the partial state counts only these. */
    shownMetricIds: Set<TelemetryMetricId> = emptySet(),
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = playback.title.ifBlank { stringResource(R.string.unknown_title) },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("vesqen.chain.current-source"),
            )
            if (playback.artist.isNotBlank()) {
                Text(
                    text = playback.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        when (state) {
            ChainPageState.CURRENT -> {
                val missing = snapshot?.let { missingMetricCount(it, shownMetricIds) } ?: 0
                if (missing > 0) {
                    ChainStatusLine(
                        text = stringResource(R.string.chain_partial_title) + " ($missing)",
                        explanation = pluralStringResource(R.plurals.chain_partial_body, missing, missing),
                        tag = "vesqen.chain.partial",
                    )
                } else {
                    ChainStatusLine(
                        text = stringResource(R.string.chain_live_title),
                        explanation = stringResource(R.string.chain_live_body),
                        tag = "vesqen.chain.live",
                        live = true,
                    )
                }
            }
            ChainPageState.LAST_PLAYBACK -> ChainStatusLine(stringResource(R.string.chain_idle_title), tag = "vesqen.chain.idle")
            ChainPageState.NOT_PLAYED -> ChainStatusLine(stringResource(R.string.chain_not_played_title), tag = "vesqen.chain.not-played")
            // In the same place, so resuming never moves the page: a notice would push it down.
            ChainPageState.INTERRUPTED, ChainPageState.RESUMING, ChainPageState.STARTING ->
                ChainStatusLine(stringResource(R.string.chain_sampling_starting_short), tag = "vesqen.chain.awaiting")
            ChainPageState.SAMPLING, ChainPageState.CHANGING, ChainPageState.CHANGING_UNPLAYED, ChainPageState.OUT_OF_DATE ->
                if (notice) {
                    Text(
                        text = stringResource(if (playback.showsPauseAction) R.string.chain_current_playing else R.string.paused),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    ChainStatusLine(
                        stringResource(if (playback.showsPauseAction) R.string.chain_sampling_starting_short else R.string.paused),
                        tag = "vesqen.chain.awaiting",
                    )
                }
        }
    }
}

/** The page's state in one line; its explanation is for screen readers, which read both as one stop. */
@Composable
private fun ChainStatusLine(text: String, tag: String, explanation: String? = null, live: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clearAndSetSemantics {
                this.text = AnnotatedString(text)
                explanation?.let { contentDescription = "$text\n$it" }
            },
        horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs),
    ) {
        FirstLineBox(MaterialTheme.typography.bodySmall) { ChainLiveDot(live) }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** B §5 output declaration card; strict failures offer the explicit fallback. */
@Composable
internal fun ChainDeclarationCard(playback: PlaybackSnapshot, onUseSystemOutput: (() -> Unit)?) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("vesqen.chain.summary"),
        shape = RoundedCornerShape(VesqenRadii.surface),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalVesqenColors.current.hairline),
    ) {
        Column(Modifier.padding(VesqenSpacing.md), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
            playback.declaration?.let { OutputStatusChip(declaration = it) }
            Text(text = outputClaimTitle(playback), style = MaterialTheme.typography.headlineMedium)
            Text(
                text = outputClaimBody(playback),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (playback.usbOutputStatus.phase == UsbOutputPhase.FAILED && onUseSystemOutput != null) {
                OutlinedButton(
                    onClick = onUseSystemOutput,
                    enabled = playback.canSetUsbOutputMode,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("vesqen.chain.use-system"),
                    border = hairlineBorder(),
                ) { Text(stringResource(if (playback.usbOutputStatus.systemOutputBlocked) R.string.retry else R.string.player_use_system_output)) }
            }
        }
    }
}

@Composable
private fun ChainPath(
    playback: PlaybackSnapshot,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    assessment: AppSegmentAssessment?,
    state: ChainPageState,
    live: Boolean,
    unitDisplayMode: ChainUnitDisplayMode,
    nowElapsedRealtimeMs: Long,
    expanded: ChainStation?,
    onToggle: (ChainStation) -> Unit,
) {
    val hairline = LocalVesqenColors.current.hairline
    val ink = MaterialTheme.colorScheme.onSurface
    val reduceMotion = rememberVesqenMotionPolicy().reduceMotion
    // The flowing dot (B §5, §7) shows live observation; it stops when playback or sampling does.
    // Its progress is read only while drawing, so each frame redraws the dot without recomposing the path.
    val flowState = if (live && !reduceMotion) {
        rememberInfiniteTransition(label = "vesqen.chain.path-flow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2_800, easing = PathFlowEasing), RepeatMode.Restart),
            label = "vesqen.chain.path-flow.progress",
        )
    } else null
    val nodeCenter = nodeCenter()
    var lastRowHeight by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().testTag("vesqen.chain.path")) {
        ChainHeading(
            title = stringResource(
                when (state) {
                    ChainPageState.CURRENT -> R.string.chain_current_path
                    ChainPageState.LAST_PLAYBACK, ChainPageState.RESUMING -> R.string.chain_last_path
                    else -> R.string.chain_path
                },
            ),
            note = if (state == ChainPageState.OUT_OF_DATE) stringResource(R.string.chain_data_out_of_date) else null,
            modifier = Modifier.padding(bottom = VesqenSpacing.xs),
        )
        Column(
            Modifier.drawWithContent {
                drawContent()
                val flow = flowState?.value
                if (flow != null) {
                    val top = nodeCenter.toPx()
                    val bottom = (size.height - lastRowHeight + nodeCenter.toPx()).coerceAtLeast(top)
                    val alpha = when {
                        flow < .12f -> flow / .12f
                        flow > .88f -> (1f - flow) / .12f
                        else -> 1f
                    }
                    drawCircle(ink.copy(alpha = alpha), radius = 2.5.dp.toPx(), center = Offset(RailCenter.toPx(), top + (bottom - top) * flow))
                }
            },
        ) {
            ChainSegmentLabel(
                title = stringResource(R.string.chain_segment_app),
                body = appSegmentVerdict(assessment, state),
                held = state.passing,
                tag = "vesqen.chain.segment.app",
                hairline = hairline,
            )
            val stations = if (metrics.ownOutputPlays()) ChainStation.entries.filter { it != ChainStation.ROUTE } else ChainStation.entries
            stations.forEach { station ->
                if (station == ChainStation.ROUTE) {
                    val codec = metrics[Metrics.ROUTE_BLUETOOTH_CODEC]?.evidence
                    ChainSegmentLabel(
                        title = stringResource(R.string.chain_segment_system),
                        body = systemSegmentText(assessment, metrics),
                        held = state.passing,
                        tag = "vesqen.chain.segment.system",
                        hairline = hairline,
                        // The permission is the phone's, not the track's, so its button outlasts a track change.
                        footer = if ((assessment != null || state.passing && playback.showsPauseAction) && outputRoute(metrics)?.kind == OutputRouteKind.BLUETOOTH &&
                            bluetoothCodecNeedsPermission(codec)
                        ) {
                            { BluetoothCodecPermissionButton() }
                        } else {
                            null
                        },
                    )
                }
                ChainStationRow(
                    station = station,
                    metrics = metrics,
                    assessment = assessment,
                    state = state,
                    unitDisplayMode = unitDisplayMode,
                    nowElapsedRealtimeMs = nowElapsedRealtimeMs,
                    expanded = expanded == station,
                    onToggle = { onToggle(station) },
                    hairline = hairline,
                    last = station == stations.last(),
                    modifier = if (station == stations.last()) Modifier.onSizeChanged { lastRowHeight = it.height } else Modifier,
                )
            }
        }
    }
}

private val RailWidth = 24.dp
private val RailCenter = 4.5.dp
private val StationTop = VesqenSpacing.xxs
private val MarkerSize = 20.dp

/** The middle of the first line of a station's title, where its node sits. */
@Composable
private fun nodeCenter(): Dp {
    val titleLine = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    return StationTop + maxOf(titleLine, MarkerSize) / 2
}

/** A station's press state reaches this far past its text on the left, towards the rail. */
private val StationInset = VesqenSpacing.xs

/** Wide enough for the longest short label in every language, and it grows with the text. */
private val FactLabelWidth = 96.sp

/** A segment heading on the rail: no node, just the line passing beside it. [held] as for [ChainClaim]. */
@Composable
private fun ChainSegmentLabel(
    title: String,
    body: String?,
    held: Boolean,
    tag: String,
    hairline: Color,
    footer: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                drawLine(hairline, Offset(RailCenter.toPx(), 0f), Offset(RailCenter.toPx(), size.height), 1.dp.toPx())
            }
            .semantics(mergeDescendants = true) {}
            .testTag(tag),
    ) {
        Spacer(Modifier.width(RailWidth))
        Column(Modifier.weight(1f).padding(bottom = VesqenSpacing.sm), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChainClaim(body, held, MaterialTheme.typography.bodyMedium)
            footer?.invoke()
        }
    }
}

/**
 * A line the page may state only about current readings. While [held], the line stated before keeps its
 * room, with [text] in it or nothing, so the path does not move for the moment it has to wait.
 */
@Composable
private fun ChainClaim(text: String?, held: Boolean, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurface) {
    // Not state: it only remembers what this place last laid out.
    val stated = remember { arrayOfNulls<String>(1) }
    if (!held) stated[0] = text
    val laidOut = (if (held) stated[0] else null) ?: text ?: return
    Text(laidOut, if (laidOut == text) Modifier else Modifier.heldAs(text.orEmpty(), style, color), color = color, style = style)
}

/**
 * One station: its title, then one line per fact, the short label beside the value (#493). The whole
 * station opens as one, so it carries one marker and reads as one stop: title, confidence, facts.
 * The title speaks for the facts' confidence only when they all share it ([sharedConfidenceLabel]).
 */
@Composable
private fun ChainStationRow(
    station: ChainStation,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    assessment: AppSegmentAssessment?,
    state: ChainPageState,
    unitDisplayMode: ChainUnitDisplayMode,
    nowElapsedRealtimeMs: Long,
    expanded: Boolean,
    onToggle: () -> Unit,
    hairline: Color,
    last: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val index = ChainStation.entries.indexOf(station) + 1
    val directHandoff = station == ChainStation.AUDIO_TRACK && metrics.ownOutputPlays()
    val label = if (directHandoff) R.string.chain_pinned_handoff_direct else station.label
    val facts = if (directHandoff) DirectHandoffFacts else ChainStationFacts.getValue(station)
    val evidence = (if (station == ChainStation.PROCESSING) ProcessingFlags.map { it.second } else facts).map { metrics[it]?.evidence }
    val sharedConfidence = sharedConfidenceLabel(evidence)
    // Before the first reading there is nothing to open.
    val opens = evidence.any { it != null }
    val nodeCenter = nodeCenter()
    val toggleState = evidenceToggleState(expanded)
    val openAction = stringResource(R.string.chain_evidence_details)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val x = RailCenter.toPx()
                // The line runs through every station and ends at the route's node.
                drawLine(hairline, Offset(x, 0f), Offset(x, if (last) nodeCenter.toPx() else size.height), 1.dp.toPx())
            }
            .testTag("vesqen.chain.path.${station.tag}"),
    ) {
        Box(Modifier.width(RailWidth - StationInset).padding(top = nodeCenter - RailCenter)) {
            Box(
                Modifier
                    .size(9.dp)
                    .then(if (expanded) Modifier.background(ink, CircleShape) else Modifier.background(MaterialTheme.colorScheme.background, CircleShape))
                    .border(1.5.dp, ink.copy(alpha = if (expanded) 1f else .55f), CircleShape),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = VesqenSpacing.xs)
                .clip(RoundedCornerShape(VesqenRadii.control))
                .then(if (opens) Modifier.clickable(onClickLabel = openAction, role = Role.Button, onClick = onToggle) else Modifier)
                .semantics(mergeDescendants = true) {
                    heading()
                    if (opens) stateDescription = toggleState
                }
                .testTag("vesqen.chain.station.${station.tag}")
                .heightIn(min = 48.dp)
                .padding(start = StationInset, top = StationTop, end = VesqenSpacing.xxs, bottom = VesqenSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
                // The confidence moves under the title when large text leaves no room beside it.
                FlowRow(
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${index.toString().padStart(2, '0')} · ${stringResource(label)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    sharedConfidence?.let {
                        Text(
                            text = stringResource(it),
                            style = evidenceStyle(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("vesqen.chain.station-evidence.${station.tag}").heldBlank(state.otherTrack),
                        )
                    }
                }
                FirstLineBox(MaterialTheme.typography.labelMedium) {
                    if (opens) ExpandMarker(expanded) else Spacer(Modifier.size(MarkerSize))
                }
            }
            if (station == ChainStation.PROCESSING) {
                ChainProcessingFact(assessment, state, metrics, unitDisplayMode, sharedConfidence, nowElapsedRealtimeMs, expanded)
            } else {
                facts.forEach { id ->
                    ChainFact(id, metrics[id]?.evidence, state.otherTrack, unitDisplayMode, sharedConfidence, nowElapsedRealtimeMs, expanded)
                }
                if (station == ChainStation.SOURCE) DsdConversionNote(metrics, Modifier.heldBlank(state.otherTrack))
            }
        }
    }
}

@Composable
internal fun ExpandMarker(expanded: Boolean) {
    Icon(
        imageVector = if (expanded) VesqenIcons.ChevronUp else VesqenIcons.ChevronDown,
        contentDescription = null,
        modifier = Modifier.size(MarkerSize),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The confidence label that holds for every one of [evidence], or null when they differ or one is
 * missing; then each fact names its own. Source, method and observation time never move up: they
 * stay with the fact they belong to.
 */
@StringRes
internal fun sharedConfidenceLabel(evidence: List<TelemetryEvidence?>): Int? =
    evidence.map { fact -> fact?.takeUnless { it is TelemetryEvidence.Unavailable }?.let(::telemetryConfidenceLabelResource) }
        .distinct()
        .singleOrNull()

/** What stands under a value: why it is missing, or its confidence when nothing above speaks for it. */
private fun evidenceNote(context: Context, evidence: TelemetryEvidence?, sharedConfidence: Int?): String? = when {
    evidence == null -> null
    evidence is TelemetryEvidence.Unavailable -> telemetryEvidenceMethod(context, evidence)
    sharedConfidence == null -> telemetryConfidenceLabel(context, evidence)
    else -> null
}

/** What opening a reading adds: where it came from, how it was worked out, over what window, and when. */
internal fun evidenceDetails(context: Context, evidence: TelemetryEvidence, nowElapsedRealtimeMs: Long): List<String> {
    fun line(@StringRes label: Int, value: String) = "${context.getString(label)} · $value"
    return listOfNotNull(
        line(R.string.chain_metric_source, telemetryEvidenceSource(context, evidence)),
        // A missing reading's reason already stands under it.
        telemetryEvidenceMethod(context, evidence)?.takeUnless { evidence is TelemetryEvidence.Unavailable }
            ?.let { line(R.string.chain_metric_method, it) },
        telemetryEvidenceWindow(context, evidence),
        line(R.string.chain_metric_updated, telemetryEvidenceAge(context, evidence, nowElapsedRealtimeMs)),
    )
}

/** The path's name for a fact. The station's title names the stage, so the label does not repeat it. */
@StringRes
private fun pathFactLabel(id: TelemetryMetricId): Int = when (id) {
    Metrics.SOURCE_CODEC_LABEL -> R.string.chain_fact_codec
    Metrics.SOURCE_SAMPLE_RATE, Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.USB_DIRECT_WIRE_SAMPLE_RATE -> R.string.chain_fact_sample_rate
    Metrics.SOURCE_BIT_DEPTH, Metrics.USB_DIRECT_WIRE_BIT_DEPTH -> R.string.chain_fact_bit_depth
    Metrics.DECODER_NAME -> R.string.chain_fact_name
    Metrics.DECODER_PATH -> R.string.chain_metric_decoder_path
    Metrics.PLAYBACK_AUDIO_TRACK_ENCODING -> R.string.chain_fact_encoding
    Metrics.ROUTE_SELECTED_SYSTEM_NAME -> R.string.chain_fact_selected_route
    else -> R.string.chain_metric_unknown
}

/**
 * #249: beside a DSD file's format, the source station says Vesqen converted it, while the
 * processing station counts the conversion as a change. Shown only while the conversion is measured.
 */
@Composable
private fun DsdConversionNote(metrics: Map<TelemetryMetricId, TelemetryMetric>, modifier: Modifier = Modifier) {
    val converted = (metrics[Metrics.PROCESSING_DSD_CONVERSION_ACTIVE]?.evidence?.reading as? TelemetryReading.Flag)?.value
    if (converted != true) return
    val rate = (metrics[Metrics.SOURCE_SAMPLE_RATE]?.evidence?.reading as? TelemetryReading.Integer)?.value
    Text(
        text = stringResource(R.string.chain_dsd_converted, dsdRateLabel(rate)),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag("vesqen.chain.source.dsd-converted"),
    )
}

/**
 * One fact: its short label beside its value, or above it when the text is large. A missing value
 * says "Unavailable" once, with the reason under it. A value [ofOtherTrack] only keeps its room.
 */
@Composable
private fun ChainFact(
    id: TelemetryMetricId,
    evidence: TelemetryEvidence?,
    ofOtherTrack: Boolean,
    unitDisplayMode: ChainUnitDisplayMode,
    sharedConfidence: Int?,
    nowElapsedRealtimeMs: Long,
    expanded: Boolean,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val valueStyle = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
    ChainFactLayout(
        modifier = Modifier.fillMaxWidth().testTag("vesqen.chain.core.${id.value}"),
        label = { Text(stringResource(pathFactLabel(id)), style = MaterialTheme.typography.bodySmall, color = muted) },
        value = {
            Text(
                text = if (evidence == null) {
                    stringResource(R.string.chain_sampling_starting_short)
                } else {
                    rememberedTelemetryReading(evidence.reading, unitDisplayMode)
                },
                style = valueStyle,
                color = if (evidence?.reading == null) muted else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("vesqen.chain.core-value.${id.value}")
                    .then(if (ofOtherTrack) Modifier.heldAs("—", valueStyle, muted) else Modifier),
            )
        },
        below = {
            Column(Modifier.heldBlank(ofOtherTrack)) {
                val note = evidenceNote(context, evidence, sharedConfidence)
                note?.let {
                    Text(it, Modifier.testTag("vesqen.chain.core-evidence.${id.value}"), style = evidenceStyle(), color = muted)
                }
                EvidenceReveal(expanded && evidence != null) {
                    Column(Modifier.padding(top = if (note != null) 2.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        evidence?.let { evidenceDetails(context, it, nowElapsedRealtimeMs) }.orEmpty().forEach {
                            Text(it, style = evidenceStyle(), color = muted)
                        }
                    }
                }
            }
        },
    )
}

/**
 * The labels of a station's facts share a column, and each value starts beside its label. A value
 * that does not fit there, or any value in large text, moves under its label with the full width.
 */
@Composable
private fun ChainFactLayout(
    label: @Composable () -> Unit,
    value: @Composable () -> Unit,
    below: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val largeText = LocalDensity.current.fontScale >= ChainLargeTextFontScale
    Layout(contents = listOf(label, value, below), modifier = modifier) { (labels, values, belows), constraints ->
        val width = constraints.maxWidth
        val column = FactLabelWidth.roundToPx() + VesqenSpacing.xs.roundToPx()
        val beside = !largeText && values.first().maxIntrinsicWidth(Constraints.Infinity) <= width - column
        val start = if (beside) column else 0
        val textWidth = Constraints(maxWidth = width - start)
        val labelPlaceable = labels.first().measure(Constraints(maxWidth = if (beside) FactLabelWidth.roundToPx() else width))
        val valuePlaceable = values.first().measure(textWidth)
        val belowPlaceable = belows.first().measure(textWidth)
        // Side by side, both stand on one baseline; the taller text decides where the line starts.
        val baseline = maxOf(labelPlaceable[FirstBaseline], valuePlaceable[FirstBaseline])
        val labelTop = if (beside) baseline - labelPlaceable[FirstBaseline] else 0
        val valueTop = if (beside) baseline - valuePlaceable[FirstBaseline] else labelPlaceable.height
        // The gap opens with what stands there, so evidence that unfolds starts without a jump.
        val belowTop = valueTop + valuePlaceable.height + minOf(2.dp.roundToPx(), belowPlaceable.height)
        layout(width, maxOf(labelTop + labelPlaceable.height, belowTop + belowPlaceable.height)) {
            labelPlaceable.placeRelative(0, labelTop)
            valuePlaceable.placeRelative(start, valueTop)
            belowPlaceable.placeRelative(start, belowTop)
        }
    }
}

private val PathFlowEasing = CubicBezierEasing(.45f, 0f, .55f, 1f)
private val EvidenceEasing = CubicBezierEasing(.22f, 1f, .36f, 1f)
private val EvidenceDrop = 4.dp

/**
 * B §7: opened evidence fades in and drops into place while its room unfolds. The room of the station
 * that closes folds in the same time, so the path glides instead of jumping when another one opens.
 */
@Composable
private fun EvidenceReveal(visible: Boolean, content: @Composable () -> Unit) {
    val motion = rememberVesqenMotionPolicy()
    val drop = with(LocalDensity.current) { EvidenceDrop.roundToPx() }
    val millis = motion.evidenceExpandMillis
    AnimatedVisibility(
        visible = visible,
        enter = if (motion.reduceMotion) {
            fadeIn(tween(millis))
        } else {
            expandVertically(tween(millis, easing = EvidenceEasing), expandFrom = Alignment.Top) +
                fadeIn(tween(millis, easing = EvidenceEasing)) +
                slideInVertically(tween(millis, easing = EvidenceEasing)) { -drop }
        },
        exit = if (motion.reduceMotion) {
            fadeOut(tween(millis))
        } else {
            shrinkVertically(tween(millis, easing = EvidenceEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(millis / 2))
        },
        label = "vesqen.chain.evidence",
    ) { content() }
}

/** What TalkBack says about a fact whose evidence opens on tap, as the Now liner notes say it. */
@Composable
internal fun evidenceToggleState(expanded: Boolean): String =
    stringResource(if (expanded) R.string.now_notes_expanded else R.string.now_notes_collapsed)

/**
 * App processing: the processing part of the segment verdict, never a separate claim. Opened, it lists
 * the flags it was read from; flags with the same evidence stand together above it, the others apart.
 */
@Composable
private fun ChainProcessingFact(
    assessment: AppSegmentAssessment?,
    state: ChainPageState,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    unitDisplayMode: ChainUnitDisplayMode,
    sharedConfidence: Int?,
    nowElapsedRealtimeMs: Long,
    expanded: Boolean,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val conditions = ProcessingFlags.map { it.first }
    val checks = assessment?.checks.orEmpty().filter { it.condition in conditions }
    val changed = checks.filter { it.status == AppSegmentStatus.MODIFIED }.map { it.condition }
    val summary = when {
        assessment == null || state != ChainPageState.CURRENT -> unjudgedText(state)
        changed.isNotEmpty() -> stringResource(R.string.chain_processing_changed, conditionList(changed))
        checks.all { it.status == AppSegmentStatus.UNCHANGED } -> stringResource(R.string.chain_processing_none)
        else -> stringResource(R.string.chain_segment_unknown, segmentReasonText(checks))
    }
    val note = processingNote(ProcessingFlags.map { metrics[it.second]?.evidence }, sharedConfidence, state)
    Column {
        Column(verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs)) {
            ChainClaim(summary, state.passing, MaterialTheme.typography.bodyMedium)
            ChainClaim(note?.let { stringResource(it) }, state.passing, evidenceStyle(), muted)
        }
        EvidenceReveal(expanded) {
            ProcessingFlagList(metrics, state, unitDisplayMode, sharedConfidence, nowElapsedRealtimeMs)
        }
    }
}

@Composable
private fun ProcessingFlagList(
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    state: ChainPageState,
    unitDisplayMode: ChainUnitDisplayMode,
    sharedConfidence: Int?,
    nowElapsedRealtimeMs: Long,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(top = VesqenSpacing.xxs).heldBlank(state.otherTrack), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs)) {
        ProcessingFlags.map { it.second }.groupBy { id ->
            metrics[id]?.evidence?.let { evidence ->
                listOfNotNull(evidenceNote(context, evidence, sharedConfidence)) + evidenceDetails(context, evidence, nowElapsedRealtimeMs)
            }
        }.forEach { (details, ids) ->
            Column(Modifier.padding(top = VesqenSpacing.xxs)) {
                ids.forEach { id ->
                    Text(
                        text = telemetryMetricLabel(context, id) + " · " + rememberedTelemetryReading(metrics[id]?.evidence?.reading, unitDisplayMode),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("vesqen.chain.processing.${id.value}"),
                    )
                }
                details?.forEach { Text(it, style = evidenceStyle(), color = muted) }
            }
        }
    }
}

/**
 * What the closed processing station adds to its summary. Flags differ only when some could be read:
 * flags that are all missing have nothing to tell apart, so they say so once, unless the summary does
 * already: a current verdict names the missing data, and a page that waits for readings says that.
 */
@StringRes
internal fun processingNote(flags: List<TelemetryEvidence?>, sharedConfidence: Int?, state: ChainPageState): Int? = when {
    sharedConfidence != null -> null
    flags.any { it?.reading != null } ->
        R.string.chain_evidence_varies.takeIf { state == ChainPageState.CURRENT || state == ChainPageState.OUT_OF_DATE }
    state.paused || state == ChainPageState.OUT_OF_DATE -> R.string.unavailable
    else -> null
}

@Composable
private fun appSegmentVerdict(assessment: AppSegmentAssessment?, state: ChainPageState): String = when {
    assessment == null || state != ChainPageState.CURRENT -> unjudgedText(state)
    // The own output's strict sink has no Media3 fade-in, and zero padding is stated (owner, 2026-11-10).
    assessment.status == AppSegmentStatus.UNCHANGED && assessment.ownOutput -> {
        val verdict = stringResource(
            when (assessment.sourceCompression) {
                SourceCompression.LOSSLESS -> R.string.chain_segment_unchanged_lossless_direct
                SourceCompression.LOSSY -> R.string.chain_segment_unchanged_lossy_direct
                SourceCompression.UNKNOWN -> R.string.chain_segment_unchanged_direct
            },
        )
        assessment.zeroPadding?.let { padding ->
            stringResource(
                R.string.chain_segment_with_note,
                verdict,
                stringResource(R.string.chain_segment_zero_padded, padding.sourceBits, padding.wireBits),
            )
        } ?: verdict
    }
    assessment.status == AppSegmentStatus.UNCHANGED -> stringResource(
        when (assessment.sourceCompression) {
            SourceCompression.LOSSLESS -> R.string.chain_segment_unchanged_lossless
            SourceCompression.LOSSY -> R.string.chain_segment_unchanged_lossy
            SourceCompression.UNKNOWN -> R.string.chain_segment_unchanged
        },
    )
    assessment.status == AppSegmentStatus.MODIFIED -> stringResource(
        R.string.chain_segment_modified,
        conditionList(assessment.checks.filter { it.status == AppSegmentStatus.MODIFIED }.map { it.condition }),
    )
    else -> stringResource(R.string.chain_segment_unknown, segmentReasonText(assessment.checks))
}

/** Why there is no verdict: nothing is playing, the readings are old, or new ones are on their way. */
@Composable
private fun unjudgedText(state: ChainPageState): String = when {
    state.paused -> stringResource(R.string.chain_segment_idle)
    state == ChainPageState.OUT_OF_DATE ->
        stringResource(R.string.chain_segment_unknown, stringResource(R.string.chain_segment_reason_stale))
    else -> stringResource(R.string.chain_segment_waiting)
}

/**
 * PRD F6.5.1: only Bluetooth adds a statement about the system's part. Elsewhere the label just
 * marks where Vesqen's part ends; the declaration card above says what the system does. With a
 * codec report (F6.5.2, #73) it names the codec; it never claims the Bluetooth part is lossless.
 */
@Composable
private fun systemSegmentText(assessment: AppSegmentAssessment?, metrics: Map<TelemetryMetricId, TelemetryMetric>): String? {
    if (assessment == null || outputRoute(metrics)?.kind != OutputRouteKind.BLUETOOTH) return null
    val context = LocalContext.current
    val codec = metrics[Metrics.ROUTE_BLUETOOTH_CODEC]?.evidence
    // No confidence label here, so the LDAC tier's estimated kbps stays in the card and the notes.
    val summary = bluetoothCodecSummary(
        context,
        codec,
        metrics[Metrics.ROUTE_BLUETOOTH_CONFIGURATION]?.evidence,
        includeNominalBitrate = false,
    )
    return when {
        summary == null -> listOfNotNull(
            stringResource(R.string.chain_segment_bluetooth),
            stringResource(R.string.chain_segment_bluetooth_reconnect)
                .takeIf { (codec as? TelemetryEvidence.Unavailable)?.reason == TelemetryUnavailableReason.SOURCE_DID_NOT_REPORT },
        ).joinToString("\n")
        bluetoothCodecIsNominallyLossless(codec) -> stringResource(R.string.chain_segment_bluetooth_reported, summary) +
            "\n" + stringResource(R.string.chain_segment_bluetooth_nominally_lossless)
        else -> stringResource(R.string.chain_segment_bluetooth_reported, summary)
    }
}

@Composable
private fun conditionList(conditions: List<AppSegmentCondition>): String =
    conditions.map { stringResource(conditionLabel(it)) }.joinToString(stringResource(R.string.chain_segment_list_separator))

/** The most useful reason among unresolved checks: a settling transition explains the others. */
@Composable
private fun segmentReasonText(checks: List<AppSegmentCheck>): String {
    val reasons = checks.filter { it.status == AppSegmentStatus.UNKNOWN }
        .flatMap { listOfNotNull(it.reason) + it.issues.map { issue -> issue.reason } }
        .toSet()
    return stringResource(
        when {
            SegmentReason.TRANSITION_IN_PROGRESS in reasons -> R.string.chain_segment_reason_transition
            SegmentReason.EXPIRED in reasons || SegmentReason.INVALID_TIME in reasons -> R.string.chain_segment_reason_stale
            SegmentReason.DECODER_MAY_CHANGE_FORMAT in reasons -> R.string.chain_segment_reason_decoder
            SegmentReason.UNSUPPORTED_VALUE in reasons -> R.string.chain_segment_reason_unsupported
            else -> R.string.chain_segment_reason_missing
        },
    )
}

@StringRes
internal fun conditionLabel(condition: AppSegmentCondition): Int = when (condition) {
    AppSegmentCondition.SPEED -> R.string.chain_condition_speed
    AppSegmentCondition.PITCH -> R.string.chain_condition_pitch
    AppSegmentCondition.PLAYER_VOLUME -> R.string.chain_condition_player_volume
    AppSegmentCondition.SKIP_SILENCE -> R.string.chain_condition_skip_silence
    AppSegmentCondition.REPLAY_GAIN -> R.string.chain_condition_replay_gain
    AppSegmentCondition.EQUALIZER -> R.string.chain_condition_equalizer
    AppSegmentCondition.LOUDNESS -> R.string.chain_condition_loudness
    AppSegmentCondition.CROSSFADE -> R.string.chain_condition_crossfade
    AppSegmentCondition.APP_DSP -> R.string.chain_condition_app_dsp
    AppSegmentCondition.SAMPLE_RATE -> R.string.chain_condition_sample_rate
    AppSegmentCondition.CHANNELS -> R.string.chain_condition_channels
    AppSegmentCondition.PCM_PRECISION -> R.string.chain_condition_pcm_precision
    AppSegmentCondition.TRACK_TRANSITION -> R.string.chain_condition_track_transition
    AppSegmentCondition.DSD_CONVERSION -> R.string.chain_condition_dsd_conversion
}

/** A section title of the summary, with [note] at its end when there is something to say about the section. */
@Composable
private fun ChainHeading(title: String, note: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/**
 * B §5 pinned metrics, refreshed only while Chain is visible (the observation follows it). The
 * heading states the cadence only while the readings really follow it.
 *
 * The cards hold their height when playback pauses or resumes, so the page does not jump (owner,
 * 2026-10-16): a paused row keeps the lines it had while playing, empty, until the first reading after
 * Play. From then on the values stay through buffering and a lost audio focus, so the cards do not
 * flicker. A detail line no card of the row uses, such as that of the speaker and the underruns, is
 * left out in both states, and before the first playback there is no height to hold, so the cards are
 * just the label and "—" (#492).
 */
@Composable
private fun ChainPinnedMetrics(
    playback: PlaybackSnapshot,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    unitDisplayMode: ChainUnitDisplayMode,
    state: ChainPageState,
    refreshInterval: TelemetryRefreshInterval,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().testTag("vesqen.chain.pinned"), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xs)) {
        ChainHeading(
            title = stringResource(R.string.chain_pinned_metrics),
            note = when (state) {
                ChainPageState.CURRENT -> stringResource(R.string.chain_pinned_refresh, refreshIntervalLabel(refreshInterval))
                ChainPageState.OUT_OF_DATE -> stringResource(R.string.chain_data_out_of_date)
                else -> null
            },
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 300.dp && LocalDensity.current.fontScale < ChainLargeTextFontScale) 2 else 1
            Column(verticalArrangement = Arrangement.spacedBy(VesqenSpacing.sm)) {
                ChainPinnedReading.entries.chunked(columns).forEach { row ->
                    val contents = row.map { pinnedContent(context, it, metrics, playback.usbOutputStatus, unitDisplayMode) }
                    // Before the first reading the row keeps room for the details it nearly always has.
                    val detailLine = if (state == ChainPageState.SAMPLING) {
                        ChainPinnedReading.SOURCE in row || ChainPinnedReading.HANDOFF in row
                    } else {
                        !state.unplayed && contents.any { it.detail != null }
                    }
                    // A label or an evidence line that takes two lines must not leave its neighbour shorter.
                    Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(VesqenSpacing.sm)) {
                        row.zip(contents) { reading, content ->
                            ChainPinnedCard(reading, content, state, detailLine, Modifier.weight(1f).fillMaxHeight())
                        }
                        if (row.size < columns) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * One pinned card: a short [value] in the large digits and the remaining facts in [detail]. [evidence]
 * holds what the card read, so its confidence is that of the weakest fact it shows.
 */
private class PinnedContent(
    val value: String?,
    val detail: String?,
    val evidence: List<TelemetryEvidence?>,
    /** Replaces the card's usual title, as on Vesqen's own USB output, where nothing goes to Android. */
    @StringRes val label: Int? = null,
)

private fun pinnedContent(
    context: Context,
    reading: ChainPinnedReading,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    usbOutputStatus: UsbOutputStatus,
    unitDisplayMode: ChainUnitDisplayMode,
): PinnedContent {
    fun evidence(id: TelemetryMetricId) = metrics[id]?.evidence
    fun text(id: TelemetryMetricId) = evidence(id)?.takeUnless { it is TelemetryEvidence.Unavailable }
        ?.let { formatTelemetryReading(context, it.reading, unitDisplayMode) }
    // While Vesqen's own USB output holds the DAC, the AudioTrack facts describe nothing that plays:
    // the cards read what the own output sends and counts instead.
    if (text(Metrics.USB_DIRECT_WIRE_SAMPLE_RATE) != null) {
        when (reading) {
            ChainPinnedReading.HANDOFF -> return PinnedContent(
                value = text(Metrics.USB_DIRECT_WIRE_SAMPLE_RATE),
                detail = text(Metrics.USB_DIRECT_WIRE_BIT_DEPTH),
                evidence = listOf(Metrics.USB_DIRECT_WIRE_SAMPLE_RATE, Metrics.USB_DIRECT_WIRE_BIT_DEPTH).map(::evidence),
                label = R.string.chain_pinned_handoff_direct,
            )
            ChainPinnedReading.OUTPUT -> return PinnedContent(
                value = usbOutputStatus.deviceName ?: context.getString(R.string.chain_pinned_output_wired),
                detail = listOf(Metrics.USB_DIRECT_PROTOCOL, Metrics.USB_DIRECT_SYNC_TYPE).mapNotNull(::text).joinToString(" · ").ifEmpty { null },
                evidence = listOf(Metrics.USB_DIRECT_PROTOCOL, Metrics.USB_DIRECT_SYNC_TYPE).map(::evidence),
            )
            ChainPinnedReading.UNDERRUNS -> return PinnedContent(
                value = text(Metrics.USB_DIRECT_UNDERRUNS),
                detail = context.getString(R.string.chain_usb_continuity,
                    text(Metrics.USB_DIRECT_FAILED_PACKETS) ?: "—", text(Metrics.USB_DIRECT_LOST_FRAMES) ?: "—"),
                evidence = listOf(Metrics.USB_DIRECT_UNDERRUNS, Metrics.USB_DIRECT_FAILED_PACKETS,
                    Metrics.USB_DIRECT_LOST_FRAMES).map(::evidence),
            )
            ChainPinnedReading.SOURCE -> Unit
        }
    }
    return when (reading) {
        ChainPinnedReading.SOURCE -> {
            // As in the Now notes: a lossless file is described by its bit depth, a lossy one by its bit rate.
            val lossless = text(Metrics.SOURCE_BIT_DEPTH) != null
            val details = listOf(if (lossless) Metrics.SOURCE_BIT_DEPTH else Metrics.SOURCE_AVERAGE_BITRATE, Metrics.SOURCE_SAMPLE_RATE)
            PinnedContent(
                value = text(Metrics.SOURCE_CODEC_LABEL),
                detail = details.mapNotNull(::text).joinToString(" · ").ifEmpty { null },
                evidence = (listOf(Metrics.SOURCE_CODEC_LABEL) + details).map(::evidence),
            )
        }
        ChainPinnedReading.HANDOFF -> PinnedContent(
            value = text(Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE),
            detail = text(Metrics.PLAYBACK_AUDIO_TRACK_ENCODING),
            evidence = listOf(Metrics.PLAYBACK_AUDIO_TRACK_SAMPLE_RATE, Metrics.PLAYBACK_AUDIO_TRACK_ENCODING).map(::evidence),
        )
        ChainPinnedReading.OUTPUT -> outputContent(context, metrics, usbOutputStatus, unitDisplayMode)
        ChainPinnedReading.UNDERRUNS -> PinnedContent(
            value = text(Metrics.PLAYBACK_UNDERRUN_COUNT),
            detail = null,
            evidence = listOf(evidence(Metrics.PLAYBACK_UNDERRUN_COUNT)),
        )
    }
}

/**
 * Where Android sends the audio: the reported Bluetooth codec, the strict USB format, or just the
 * kind of route. Android shares no format after its mixer, so the other routes have no detail.
 */
private fun outputContent(
    context: Context,
    metrics: Map<TelemetryMetricId, TelemetryMetric>,
    usbOutputStatus: UsbOutputStatus,
    unitDisplayMode: ChainUnitDisplayMode,
): PinnedContent {
    val route = outputRoute(metrics)
    return when (route?.kind) {
        OutputRouteKind.BLUETOOTH -> {
            val codec = metrics[Metrics.ROUTE_BLUETOOTH_CODEC]?.evidence
            val configuration = metrics[Metrics.ROUTE_BLUETOOTH_CONFIGURATION]?.evidence
            // The LDAC kbps is an estimate; with its evidence the card says so (PRD F6.5.2, #136 R5).
            val bitrate = metrics[Metrics.ROUTE_BLUETOOTH_CONFIGURED_BITRATE]?.evidence
            val name = bluetoothCodecName(codec)
            val bluetooth = context.getString(R.string.chain_pinned_output_bluetooth)
            when {
                name != null -> PinnedContent(
                    name,
                    bluetoothCodecSettingsSummary(context, configuration),
                    listOf(route.evidence, codec, configuration, bitrate),
                )
                bluetoothCodecIsUnnamed(codec, configuration) -> PinnedContent(
                    bluetooth,
                    bluetoothCodecSummary(context, codec, configuration),
                    listOf(route.evidence, configuration, bitrate),
                )
                else -> PinnedContent(bluetooth, bluetoothCodecUnavailableText(context, codec), listOf(route.evidence))
            }
        }
        OutputRouteKind.WIRED -> PinnedContent(
            value = context.getString(R.string.chain_pinned_output_wired),
            detail = usbOutputStatus.takeIf { it.phase == UsbOutputPhase.ACTIVE }?.sinkFormat?.displayName
                ?.let { context.getString(R.string.now_notes_output_format_bit_perfect, it) },
            evidence = listOf(route.evidence),
        )
        OutputRouteKind.SPEAKER -> PinnedContent(context.getString(R.string.chain_pinned_output_speaker), null, listOf(route.evidence))
        // Another kind of route, or none known: the route's own name.
        OutputRouteKind.OTHER, null -> {
            val name = metrics[Metrics.ROUTE_SELECTED_SYSTEM_NAME]?.evidence
            PinnedContent(
                value = name?.takeUnless { it is TelemetryEvidence.Unavailable }?.let { formatTelemetryReading(context, it.reading, unitDisplayMode) },
                detail = null,
                evidence = listOf(name),
            )
        }
    }
}

@Composable
private fun ChainPinnedCard(
    reading: ChainPinnedReading,
    content: PinnedContent,
    state: ChainPageState,
    detailLine: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val read = content.evidence.filterNotNull()
    // Autosize changes only the font size, so the line height must follow it (em), and the box
    // is sized for the largest value at this font scale. Smaller values then shrink to fit the
    // width instead of reflowing the card at digit and unit boundaries.
    val valueHeight = with(LocalDensity.current) { PinnedValueSize.toDp() * PinnedValueLineHeight }
    Surface(
        modifier = modifier
            .semantics(mergeDescendants = true) {}
            .testTag("vesqen.chain.pinned.${reading.tag}"),
        shape = RoundedCornerShape(VesqenRadii.surface),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalVesqenColors.current.hairline),
    ) {
        Column(Modifier.padding(VesqenSpacing.md), verticalArrangement = Arrangement.spacedBy(VesqenSpacing.xxs)) {
            Text(
                text = stringResource(content.label ?: reading.label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = content.value?.takeUnless { state.kept } ?: "—",
                // B §5: the page-title serif, the one serif that carries digits (owner, 2026-10-16).
                style = MaterialTheme.typography.displayLarge.pageTitle().copy(
                    color = onSurface,
                    fontFeatureSettings = "tnum",
                    lineHeight = PinnedValueLineHeight.em,
                ),
                maxLines = 1,
                softWrap = false,
                autoSize = PinnedValueAutoSize,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(valueHeight)
                    .testTag("vesqen.chain.pinned-value.${reading.tag}"),
            )
            // The line under the track already says nothing is playing (owner, 2026-10-16), or that the
            // readings of this playback are still on their way.
            if (detailLine) Text(
                text = content.detail ?: PinnedDetailStandIn,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("vesqen.chain.pinned-detail.${reading.tag}")
                    .heldBlank(content.detail == null || state.kept || state == ChainPageState.SAMPLING),
            )
            if (!state.unplayed) Text(
                text = when {
                    // Held blank: the room of the evidence nearly every reading has.
                    state == ChainPageState.SAMPLING -> stringResource(R.string.chain_confidence_measured)
                    read.isEmpty() -> stringResource(R.string.chain_sampling_starting_short)
                    // The weakest fact shown decides; one the card leaves out (an MP3 has no bit depth) does not.
                    else -> telemetryConfidenceLabel(
                        context,
                        read.filterNot { it is TelemetryEvidence.Unavailable }.ifEmpty { read }.maxBy { it.confidence.ordinal }.confidence,
                    )
                },
                // Two lines where a language needs them: a cut line lost "not verified". Balanced, so that
                // the negation is not split.
                style = evidenceStyle().copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("vesqen.chain.pinned-evidence.${reading.tag}").heldBlank(state.kept || state == ChainPageState.SAMPLING),
            )
        }
    }
}

/**
 * Holds the detail line of a card without one. The source's and the handoff's details, for which the line
 * waits, are units and encodings in every language, and with Huawei's fonts an empty line stands 2 dp
 * taller than a line of Latin text.
 */
private const val PinnedDetailStandIn = "kHz"

/**
 * Neither draws nor announces the line, but leaves it laid out. An empty string would not hold the
 * height: Chinese and Japanese text stands about 3 dp taller than an empty line of the same style.
 */
internal fun Modifier.heldBlank(blank: Boolean): Modifier = if (blank) drawWithContent {}.clearAndSetSemantics {} else this

/**
 * Leaves the text laid out but draws and announces [placeholder] instead, at the end of its line when
 * [atEnd]. Drawn rather than set as text, because another text would change the size and move the page.
 */
@Composable
internal fun Modifier.heldAs(placeholder: String, style: TextStyle, color: Color, atEnd: Boolean = false): Modifier {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val drawn = remember(measurer, placeholder, style, color) { measurer.measure(placeholder, style.copy(color = color), softWrap = false) }
    return clearAndSetSemantics { text = AnnotatedString(placeholder) }.drawWithContent {
        val right = atEnd != (layoutDirection == LayoutDirection.Rtl)
        drawText(drawn, topLeft = Offset(if (right) size.width - drawn.size.width else 0f, 0f))
    }
}

/**
 * B §5: confidence and age at 12 sp. The theme's labelSmall is the eyebrow style, whose wide
 * letter spacing breaks up Chinese text, so the evidence line uses plain small body text.
 */
@Composable
internal fun evidenceStyle() = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp)

/** B §5: pinned values are 34 px serif digits; their box is sized for that. */
private val PinnedValueSize = 34.sp
private const val PinnedValueLineHeight = 1.15f

/**
 * A line of this serif is about 1.44 em tall, so no value above about 27 sp fits the box, and the
 * cards have shown 27 sp since B §5 landed; the owner kept that size (2026-10-18). Starting the size
 * search there lays a value out once when it fits, instead of five or six times in the frame that
 * opens Chain (#50).
 */
internal val PinnedValueAutoSize = LargestFirstAutoSize(minFontSize = 12.sp, maxFontSize = 27.sp, stepSize = 1.sp)

/** B §5: a full-width row between two hairlines. */
@Composable
private fun ChainAdvancedEntry(onOpenAdvanced: () -> Unit) {
    val hairline = LocalVesqenColors.current.hairline
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .drawBehind {
                drawLine(hairline, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                drawLine(hairline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            .clickable(role = Role.Button, onClick = onOpenAdvanced)
            .testTag("vesqen.chain.open-advanced"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.chain_open_advanced), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(VesqenIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The breathing ink dot of B's live-observation hint (§5, §7). */
@Composable
internal fun ChainLiveDot(live: Boolean) {
    val reduceMotion = rememberVesqenMotionPolicy().reduceMotion
    val alpha = if (live && !reduceMotion) {
        rememberInfiniteTransition(label = "vesqen.chain.live-dot").animateFloat(
            initialValue = 1f,
            targetValue = .3f,
            animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
            label = "vesqen.chain.live-dot.alpha",
        ).value
    } else 1f
    Box(
        Modifier
            .size(6.dp)
            .alpha(if (live) alpha else .45f)
            .background(MaterialTheme.colorScheme.onSurface, CircleShape),
    )
}
