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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import io.github.sumirenokai.vesqen.ui.theme.LocalVesqenColors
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
 * of over them, so each step shows at once on the highlighted line.
 */
@Composable
internal fun LyricsTimingControls(timing: LyricsTiming, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.lyrics_timing)
    val advanceMs = timing.advanceMs
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("vesqen.now.lyrics-timing")
            .semantics { paneTitle = title }
            .verticalScroll(rememberScrollState()),
    ) {
        HorizontalDivider(thickness = 1.dp, color = LocalVesqenColors.current.hairline)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = VesqenSpacing.xxs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = advanceMs?.let { lyricsTimingStatus(it) }.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .testTag("vesqen.now.lyrics-timing.status")
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            TextButton(
                onClick = { timing.onAdjust(LyricsAdjustmentAction.RESET) },
                enabled = advanceMs != null && advanceMs != 0L,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.now.lyrics-timing.reset"),
            ) { Text(stringResource(R.string.lyrics_timing_reset)) }
            IconButton(onClick = timing.onClose, modifier = Modifier.size(48.dp).testTag("vesqen.now.lyrics-timing.close")) {
                Icon(Icons.Filled.Close, stringResource(R.string.close))
            }
        }
        timing.failure?.let { failure ->
            Text(
                text = stringResource(failure),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(bottom = VesqenSpacing.xs)
                    .testTag("vesqen.now.lyrics-timing.failure")
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        EqualButtons(Modifier.fillMaxWidth()) {
            LyricsTimingStep(R.string.lyrics_timing_advance, "advance", advanceMs != null) {
                timing.onAdjust(LyricsAdjustmentAction.ADVANCE)
            }
            LyricsTimingStep(R.string.lyrics_timing_delay, "delay", advanceMs != null) {
                timing.onAdjust(LyricsAdjustmentAction.DELAY)
            }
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
