package io.github.sumirenokai.vesqen.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.lyrics.Lyrics
import io.github.sumirenokai.vesqen.lyrics.LyricsAdjustmentAction
import io.github.sumirenokai.vesqen.lyrics.LyricsAdjustmentResult
import io.github.sumirenokai.vesqen.lyrics.TrackLyrics
import io.github.sumirenokai.vesqen.ui.components.EqualButtons
import io.github.sumirenokai.vesqen.ui.components.SheetWithoutNavigationBand
import io.github.sumirenokai.vesqen.ui.components.underSheetHandle
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
import io.github.sumirenokai.vesqen.ui.theme.VesqenIcons
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs

/** Only lyrics with times can be moved; plain, missing and unreadable ones offer no controls (#324). */
internal fun TrackLyrics?.withTimes(): TrackLyrics.Found? = (this as? TrackLyrics.Found)?.takeIf { it.lyrics is Lyrics.Synced }

/** The open timing controls: what they show for the playing track, and what they send. */
internal class LyricsTiming(
    /** Null while the track's lyrics load, when nothing can be adjusted yet. */
    val advanceMs: Long?,
    @param:StringRes val failure: Int?,
    val onAdjust: (LyricsAdjustmentAction) -> Unit,
    val onClose: () -> Unit,
)

/** What to say when an adjustment was not saved. The timing shown is the saved one in every case. */
@StringRes
internal fun lyricsTimingFailure(result: LyricsAdjustmentResult): Int? = when (result) {
    LyricsAdjustmentResult.APPLIED -> null
    LyricsAdjustmentResult.LYRICS_CHANGED, LyricsAdjustmentResult.UNAVAILABLE -> R.string.lyrics_timing_changed
    LyricsAdjustmentResult.TRACK_CHANGED, LyricsAdjustmentResult.FAILED, LyricsAdjustmentResult.LIMIT_REACHED ->
        R.string.lyrics_timing_failed
}

private class LyricsTimingRequest(val track: AudioTrack, val lyrics: TrackLyrics.Found, val action: LyricsAdjustmentAction)

/**
 * Null while [open] is false. Taps are carried out one after another, each for the track and lyrics that
 * were on screen when it was made, so quick taps add up and none reaches the next track.
 */
@Composable
internal fun rememberLyricsTiming(
    open: Boolean,
    track: AudioTrack?,
    lyrics: TrackLyrics?,
    adjust: suspend (AudioTrack, TrackLyrics.Found, LyricsAdjustmentAction) -> LyricsAdjustmentResult,
    onClose: () -> Unit,
): LyricsTiming? {
    val currentAdjust by rememberUpdatedState(adjust)
    val requests = remember { Channel<LyricsTimingRequest>(Channel.UNLIMITED) }
    var failure by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    LaunchedEffect(requests) {
        for (request in requests) {
            val result = currentAdjust(request.track, request.lyrics, request.action)
            failure = lyricsTimingFailure(result)?.let { request.track.id to it }
        }
    }
    LaunchedEffect(open) { failure = null }
    if (!open || track == null) return null
    val timed = lyrics.withTimes()
    return LyricsTiming(
        advanceMs = timed?.userAdvanceMs,
        failure = failure?.takeIf { (trackId, _) -> trackId == track.id }?.second,
        onAdjust = { action -> if (timed != null) requests.trySend(LyricsTimingRequest(track, timed, action)) },
        onClose = onClose,
    )
}

@Composable
private fun lyricsTimingStatus(advanceMs: Long): String {
    val seconds = String.format(LocalConfiguration.current.locales[0], "%.1f", abs(advanceMs) / 1_000.0)
    return when {
        advanceMs > 0 -> stringResource(R.string.lyrics_timing_earlier, seconds)
        advanceMs < 0 -> stringResource(R.string.lyrics_timing_later, seconds)
        else -> stringResource(R.string.lyrics_timing_none)
    }
}

/**
 * Moves the lyrics against the sound in steps of half a second (#324). It stands under the lyrics instead
 * of over them, so each step shows at once on the highlighted line. Where it does not fit there,
 * [LyricsTimingSheet] takes its place.
 */
@Composable
internal fun LyricsTimingControls(timing: LyricsTiming, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.lyrics_timing)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("vesqen.now.lyrics-timing")
            .semantics { paneTitle = title },
    ) {
        HorizontalDivider(thickness = 1.dp, color = LocalVesqenColors.current.hairline)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = VesqenSpacing.xxs)) {
                LyricsTimingTitle()
                LyricsTimingStatus(timing)
            }
            LyricsTimingReset(timing)
            LyricsTimingClose(timing)
        }
        LyricsTimingFailure(timing)
        LyricsTimingSteps(timing)
    }
}

/**
 * The same controls for a window too short for them under the lyrics, as with large text on a small phone.
 * The two steps come first, so they are in view as soon as the sheet opens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsTimingSheet(timing: LyricsTiming) {
    ModalBottomSheet(
        onDismissRequest = timing.onClose,
        modifier = Modifier.testTag("vesqen.now.lyrics-timing"),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SheetWithoutNavigationBand()
        Column(Modifier.underSheetHandle().fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = VesqenSpacing.lg, end = VesqenSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LyricsTimingTitle(Modifier.weight(1f))
                LyricsTimingClose(timing)
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, bottom = VesqenSpacing.lg),
            ) {
                LyricsTimingSteps(timing)
                Row(Modifier.fillMaxWidth().padding(top = VesqenSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    LyricsTimingStatus(timing, Modifier.weight(1f))
                    LyricsTimingReset(timing)
                }
                LyricsTimingFailure(timing)
            }
        }
    }
}

@Composable
private fun LyricsTimingTitle(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.lyrics_timing),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun LyricsTimingStatus(timing: LyricsTiming, modifier: Modifier = Modifier) {
    Text(
        text = timing.advanceMs?.let { lyricsTimingStatus(it) }.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier
            .testTag("vesqen.now.lyrics-timing.status")
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun LyricsTimingReset(timing: LyricsTiming) {
    TextButton(
        onClick = { timing.onAdjust(LyricsAdjustmentAction.RESET) },
        enabled = timing.advanceMs != null && timing.advanceMs != 0L,
        modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.now.lyrics-timing.reset"),
    ) { Text(stringResource(R.string.lyrics_timing_reset)) }
}

@Composable
private fun LyricsTimingClose(timing: LyricsTiming) {
    IconButton(onClick = timing.onClose, modifier = Modifier.size(48.dp).testTag("vesqen.now.lyrics-timing.close")) {
        Icon(VesqenIcons.Close, stringResource(R.string.close))
    }
}

@Composable
private fun LyricsTimingFailure(timing: LyricsTiming) {
    Text(
        text = stringResource(timing.failure ?: return),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .padding(bottom = VesqenSpacing.xs)
            .testTag("vesqen.now.lyrics-timing.failure")
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun LyricsTimingSteps(timing: LyricsTiming) {
    EqualButtons(Modifier.fillMaxWidth()) {
        LyricsTimingStep(R.string.lyrics_timing_advance, "advance", timing.advanceMs != null) {
            timing.onAdjust(LyricsAdjustmentAction.ADVANCE)
        }
        LyricsTimingStep(R.string.lyrics_timing_delay, "delay", timing.advanceMs != null) {
            timing.onAdjust(LyricsAdjustmentAction.DELAY)
        }
    }
}

@Composable
private fun LyricsTimingStep(@StringRes label: Int, tag: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = VesqenSpacing.xs, vertical = VesqenSpacing.xs),
        modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.now.lyrics-timing.$tag"),
    ) { Text(stringResource(label)) }
}
