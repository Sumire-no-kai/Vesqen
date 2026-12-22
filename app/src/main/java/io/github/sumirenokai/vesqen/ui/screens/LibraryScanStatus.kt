package io.github.sumirenokai.vesqen.ui.screens

import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.FolderGrantRenewalResult
import io.github.sumirenokai.vesqen.library.LibraryScanFailureReason
import io.github.sumirenokai.vesqen.library.LibraryScanProgress
import io.github.sumirenokai.vesqen.library.LibraryScanStage
import io.github.sumirenokai.vesqen.library.LibraryScanState
import io.github.sumirenokai.vesqen.library.LibrarySource
import io.github.sumirenokai.vesqen.library.LibrarySourceId
import io.github.sumirenokai.vesqen.library.LibrarySourceKind
import io.github.sumirenokai.vesqen.library.LibrarySourceScanResult
import io.github.sumirenokai.vesqen.library.UnsupportedAudioFormat
import io.github.sumirenokai.vesqen.ui.LibraryScanNotice

private val DeviceScanId = LibrarySourceId.forScan(LibrarySourceId.DEVICE)
private val StorageScanId = LibrarySourceId.forScan(LibrarySourceId.STORAGE)

/** The catalog names its two built-in sources in English; only a folder's name is the user's own. */
@Composable
private fun scanSourceName(progress: LibraryScanProgress): String = when (progress.sourceId) {
    DeviceScanId -> stringResource(R.string.library_device_source)
    StorageScanId -> stringResource(R.string.library_full_scan_source)
    else -> progress.sourceName
}

@Composable
internal fun librarySourceName(source: LibrarySource): String = when (source.kind) {
    LibrarySourceKind.DEVICE -> stringResource(R.string.library_device_source)
    LibrarySourceKind.STORAGE -> stringResource(R.string.library_full_scan_source)
    LibrarySourceKind.FOLDER -> source.displayName
}

/**
 * What the scan is really doing (#325). The count is this run's and this source's: Android gives no
 * total, and the same file can be found through two sources, so it is neither a share nor a sum.
 */
@Composable
internal fun scanProgressText(progress: LibraryScanProgress, isPaused: Boolean): String {
    val name = scanSourceName(progress)
    val count = progress.scannedTrackCount
    return when {
        // After a restart the count of the paused run is no longer known.
        isPaused && count == 0 -> stringResource(R.string.library_scan_paused_source, name)
        isPaused -> pluralStringResource(R.plurals.library_scan_paused, count, name, count)
        progress.pauseRequested -> stringResource(R.string.library_scan_pausing)
        progress.stage == LibraryScanStage.RECONCILING -> stringResource(R.string.library_scan_updating)
        count == 0 -> stringResource(R.string.library_scanning_source, name)
        else -> pluralStringResource(R.plurals.library_scanning_count, count, name, count)
    }
}

/** This run's result for [source], which gives the reason its saved state alone does not. */
internal fun List<LibrarySourceScanResult>.resultFor(source: LibrarySource): LibrarySourceScanResult? {
    val id = LibrarySourceId.forScan(source.id)
    return firstOrNull { it.sourceId == id }
}

@StringRes
internal fun scanFailureText(reason: LibraryScanFailureReason?): Int = when (reason) {
    LibraryScanFailureReason.PERMISSION_REQUIRED -> R.string.library_source_no_permission
    LibraryScanFailureReason.PROVIDER_NOT_READY -> R.string.library_source_not_ready
    LibraryScanFailureReason.SOURCE_CHANGED, LibraryScanFailureReason.READ_FAILED, null -> R.string.library_source_scan_failed
}

@Composable
internal fun sourceStatusText(source: LibrarySource, result: LibrarySourceScanResult?): String = when {
    !source.isAvailable -> stringResource(R.string.library_folder_access_needs_renewal)
    source.volumeUnavailable -> stringResource(R.string.unavailable)
    source.scanState == LibraryScanState.PAUSED -> stringResource(R.string.library_source_paused)
    source.scanState == LibraryScanState.INTERRUPTED -> stringResource(R.string.library_source_interrupted)
    source.scanState == LibraryScanState.FAILED -> stringResource(scanFailureText(result?.failureReason))
    else -> pluralStringResource(R.plurals.library_source_track_count, source.trackCount, source.trackCount)
}

/** Null without skipped files. Covers, lyrics and CUE sheets are not counted: they are not songs left out. */
@Composable
internal fun skippedAudioText(result: LibrarySourceScanResult?): String? {
    val count = result?.skippedUnsupportedAudioCount?.takeIf { it > 0 } ?: return null
    return pluralStringResource(R.plurals.library_scan_skipped, count, count, formatNames(result.skippedUnsupportedAudio.filterValues { it > 0 }.keys))
}

@Composable
internal fun scanNoticeText(notice: LibraryScanNotice): String = when {
    !notice.complete -> stringResource(R.string.library_scan_incomplete)
    notice.skipped.isEmpty() -> stringResource(R.string.library_scan_complete)
    else -> stringResource(R.string.library_scan_complete_skipped, formatNames(notice.skipped))
}

@Composable
private fun formatNames(formats: Set<UnsupportedAudioFormat>): String =
    ListFormatter.getInstance(LocalConfiguration.current.locales[0]).format(
        formats.sorted().map { format ->
            when (format) {
                UnsupportedAudioFormat.APE -> "APE"
                UnsupportedAudioFormat.WAVPACK -> "WavPack"
            }
        },
    )

/** Null when the folder can be read again; the scan that follows says the rest. */
@StringRes
internal fun folderRenewalFailureText(result: FolderGrantRenewalResult): Int? = when (result) {
    FolderGrantRenewalResult.RENEWED -> null
    FolderGrantRenewalResult.WRONG_FOLDER -> R.string.library_folder_renew_wrong
    FolderGrantRenewalResult.SOURCE_NOT_FOUND -> R.string.library_folder_renew_gone
    FolderGrantRenewalResult.PERMISSION_DENIED, FolderGrantRenewalResult.UNSUPPORTED -> R.string.library_folder_renew_denied
}
