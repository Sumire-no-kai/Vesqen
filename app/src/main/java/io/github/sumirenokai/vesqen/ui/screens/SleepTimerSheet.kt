package io.github.sumirenokai.vesqen.ui.screens

import android.content.Context
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.playback.PlaybackSnapshot
import io.github.sumirenokai.vesqen.playback.SleepTimerMode
import io.github.sumirenokai.vesqen.playback.SleepTimerState
import io.github.sumirenokai.vesqen.ui.components.PaperCard
import io.github.sumirenokai.vesqen.ui.components.PaperDivider
import io.github.sumirenokai.vesqen.ui.components.SheetWithoutNavigationBand
import io.github.sumirenokai.vesqen.ui.components.underSheetHandle
import io.github.sumirenokai.vesqen.ui.theme.VesqenSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The sleep timer's commands. Each returns whether the playback service carried it out (#326). */
class SleepTimerActions(
    val start: suspend (durationMs: Long, finishCurrentTrack: Boolean) -> Boolean = { _, _ -> false },
    val pauseAfterTrack: suspend (queueEntryId: String?) -> Boolean = { false },
    val cancel: suspend () -> Boolean = { false },
)

private val SleepTimerMinutes = listOf(15, 30, 45, 60)
internal val SleepTimerCustomMinutes = 1..720
private const val MINUTE_MS = 60_000L

/** The minutes a listener reads: 29:30 left is still "30 minutes", and the last minute stays 1. */
internal fun sleepTimerMinutes(remainingMs: Long): Int = ((remainingMs + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(1)

/** Minutes left, which change once a minute rather than on every playback tick. */
@Composable
private fun rememberSleepTimerMinutes(timer: SleepTimerState): Int {
    val minutes by produceState(sleepTimerMinutes(timer.remainingMs(SystemClock.elapsedRealtime())), timer) {
        while (true) {
            val remaining = timer.remainingMs(SystemClock.elapsedRealtime())
            value = sleepTimerMinutes(remaining)
            if (remaining <= 0) break
            delay((remaining - 1) % MINUTE_MS + 1)
        }
    }
    return minutes
}

/** When an active timer pauses the music. */
@Composable
internal fun sleepTimerStatus(timer: SleepTimerState): String = when {
    timer.mode == SleepTimerMode.END_OF_TRACK -> stringResource(R.string.sleep_timer_status_after_track)
    timer.waitingForTrackEnd -> stringResource(R.string.sleep_timer_status_waiting)
    else -> {
        val minutes = rememberSleepTimerMinutes(timer)
        pluralStringResource(sleepTimerStatusPlural(timer.finishCurrentTrack), minutes, minutes)
    }
}

private fun sleepTimerStatusPlural(finishCurrentTrack: Boolean): Int =
    if (finishCurrentTrack) R.plurals.sleep_timer_status_minutes_finish else R.plurals.sleep_timer_status_minutes

/**
 * "After this track" ends without a pause when the listener moves on to another one. The service then
 * reports only that the timer is off, before or after the new track, so this compares the track the
 * timer was set for with the one that plays once it is off.
 */
internal class AfterTrackTimerWatch {
    private var revision: Long? = null
    private var entryId: String? = null

    /** True once for a timer that another track ended while the music plays on. */
    fun endedByTrackChange(snapshot: PlaybackSnapshot): Boolean {
        val timer = snapshot.sleepTimer
        if (timer.mode == SleepTimerMode.END_OF_TRACK) {
            if (timer.revision != revision) {
                revision = timer.revision
                entryId = snapshot.queueEntryId
            }
            return false
        }
        val watched = entryId ?: return false
        val changed = snapshot.queueEntryId != watched
        // A pause is the timer's work done, or the listener's own.
        if (changed || !snapshot.showsPauseAction || timer.mode != SleepTimerMode.OFF) forget()
        return changed && snapshot.showsPauseAction && timer.mode == SleepTimerMode.OFF
    }

    fun forget() {
        entryId = null
    }
}

private class SleepTimerPreferences(context: Context) {
    private val stored = context.getSharedPreferences("sleep-timer", Context.MODE_PRIVATE)

    var finishTrack: Boolean
        get() = stored.getBoolean("finish-track", false)
        set(value) = stored.edit { putBoolean("finish-track", value) }

    var customMinutes: Int
        get() = stored.getInt("custom-minutes", 90).coerceIn(SleepTimerCustomMinutes)
        set(value) = stored.edit { putInt("custom-minutes", value) }
}

/**
 * Sets, changes and turns off the sleep timer (#326). A choice closes the sheet only after the service
 * has applied it, and [onApplied] says what will happen; a refusal keeps the sheet open and says so.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepTimerSheet(
    snapshot: PlaybackSnapshot,
    actions: SleepTimerActions,
    onApplied: (message: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val timer = snapshot.sleepTimer
    val active = timer.mode != SleepTimerMode.OFF
    val context = LocalContext.current
    val resources = LocalResources.current
    val preferences = remember(context) { SleepTimerPreferences(context) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var askCustom by rememberSaveable { mutableStateOf(false) }
    var finishPreferred by remember { mutableStateOf(preferences.finishTrack) }
    val countingDown = timer.mode == SleepTimerMode.COUNTDOWN
    val finishTrack = if (countingDown) timer.finishCurrentTrack else finishPreferred
    // Said up front: the service would refuse every choice, and trying again would not help.
    val needsPlayback = snapshot.canSetSleepTimer && snapshot.sleepTimerNeedsPlayback && timer.mode == SleepTimerMode.OFF
    val enabled = snapshot.canSetSleepTimer && !needsPlayback && !busy

    fun request(message: String?, command: suspend () -> Boolean) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            val applied = try {
                command()
            } finally {
                busy = false
            }
            failed = !applied
            if (applied && message != null) onApplied(message)
        }
    }

    fun start(minutes: Int) = request(
        resources.getQuantityString(sleepTimerStatusPlural(finishTrack), minutes, minutes),
    ) { actions.start(minutes * MINUTE_MS, finishTrack) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("vesqen.sleep-timer"),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        SheetWithoutNavigationBand()
        Column(Modifier.underSheetHandle().fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = VesqenSpacing.lg, end = VesqenSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.sleep_timer),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, stringResource(R.string.close))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = VesqenSpacing.lg, end = VesqenSpacing.lg, bottom = VesqenSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(VesqenSpacing.md),
            ) {
                if (active) {
                    // The button moves under the text when large text leaves no room beside it.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = sleepTimerStatus(timer),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("vesqen.sleep-timer.status"),
                        )
                        TextButton(
                            onClick = { request(resources.getString(R.string.sleep_timer_off_notice), actions.cancel) },
                            enabled = enabled,
                            // Flush with the status above it when the two take a line each.
                            contentPadding = PaddingValues(0.dp),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.sleep-timer.off"),
                        ) { Text(stringResource(R.string.sleep_timer_turn_off)) }
                    }
                }
                if (needsPlayback) {
                    SleepTimerNote(R.string.sleep_timer_needs_playback, "vesqen.sleep-timer.needs-playback")
                } else if (failed) {
                    SleepTimerNote(R.string.sleep_timer_failed, "vesqen.sleep-timer.failed", error = true)
                }
                if (!snapshot.canSetSleepTimer) SleepTimerNote(R.string.playback_controls_connecting, "vesqen.sleep-timer.connecting")
                PaperCard {
                    SleepTimerRow(stringResource(R.string.sleep_timer_after_track), "after-track", enabled) {
                        request(resources.getString(R.string.sleep_timer_status_after_track)) {
                            actions.pauseAfterTrack(snapshot.queueEntryId)
                        }
                    }
                    SleepTimerMinutes.forEach { minutes ->
                        PaperDivider()
                        SleepTimerRow(pluralStringResource(R.plurals.sleep_timer_minutes, minutes, minutes), "$minutes", enabled) {
                            start(minutes)
                        }
                    }
                    PaperDivider()
                    SleepTimerRow(stringResource(R.string.sleep_timer_custom), "custom", enabled) { askCustom = true }
                }
                PaperCard {
                    SettingsSwitchRow(
                        title = stringResource(R.string.sleep_timer_finish_track),
                        checked = finishTrack,
                        onCheckedChange = { finish ->
                            if (!countingDown) {
                                finishPreferred = finish
                                preferences.finishTrack = finish
                            } else {
                                // The countdown goes on from where it is; only its ending changes.
                                request(message = null) {
                                    val remaining = timer.remainingMs(SystemClock.elapsedRealtime())
                                    actions.start(remaining, finish).also { applied ->
                                        if (applied) {
                                            finishPreferred = finish
                                            preferences.finishTrack = finish
                                        }
                                    }
                                }
                            }
                        },
                        // Without a countdown this only stores a preference and needs no service. Past its
                        // time, a countdown already waits for this track to end.
                        enabled = !busy && (!countingDown || (enabled && !timer.waitingForTrackEnd)),
                        modifier = Modifier.testTag("vesqen.sleep-timer.finish-track"),
                    )
                }
            }
        }
    }
    if (askCustom) {
        CustomSleepTimerDialog(
            initialMinutes = preferences.customMinutes,
            onDismiss = { askCustom = false },
            onStart = { minutes ->
                askCustom = false
                preferences.customMinutes = minutes
                start(minutes)
            },
        )
    }
}

@Composable
private fun SleepTimerNote(@StringRes text: Int, tag: String, error: Boolean = false) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(tag).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun SleepTimerRow(label: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = VesqenSpacing.md, vertical = VesqenSpacing.xs)
            .testTag("vesqen.sleep-timer.$tag"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f),
        )
    }
}

/** Null for anything the timer does not take: no digits, nothing, or a time out of range. */
internal fun customSleepTimerMinutes(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in SleepTimerCustomMinutes }

@Composable
private fun CustomSleepTimerDialog(initialMinutes: Int, onDismiss: () -> Unit, onStart: (Int) -> Unit) {
    // Selected and focused, so the first digit replaces the suggestion.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        val suggestion = initialMinutes.toString()
        mutableStateOf(TextFieldValue(suggestion, TextRange(0, suggestion.length)))
    }
    val minutes = customSleepTimerMinutes(field.text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sleep_timer_custom)) },
        text = {
            // The dialog is its own window, and nothing in it can take the focus before the window has it.
            val focusRequester = remember { FocusRequester() }
            val windowFocused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(windowFocused) { if (windowFocused) focusRequester.requestFocus() }
            OutlinedTextField(
                value = field,
                onValueChange = { typed ->
                    val digits = typed.text.filter(Char::isDigit).take(3)
                    field = if (digits == typed.text) typed else TextFieldValue(digits, TextRange(digits.length))
                },
                label = { Text(stringResource(R.string.sleep_timer_minutes_label)) },
                supportingText = {
                    Text(stringResource(R.string.sleep_timer_minutes_range, SleepTimerCustomMinutes.first, SleepTimerCustomMinutes.last))
                },
                isError = field.text.isNotEmpty() && minutes == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { minutes?.let(onStart) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester).testTag("vesqen.sleep-timer.custom.minutes"),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { minutes?.let(onStart) },
                enabled = minutes != null,
                modifier = Modifier.heightIn(min = 48.dp).testTag("vesqen.sleep-timer.custom.start"),
            ) { Text(stringResource(R.string.sleep_timer_start)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel)) }
        },
    )
}
