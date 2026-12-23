package io.github.sumirenokai.vesqen.ui.screens

import io.github.sumirenokai.vesqen.R
import io.github.sumirenokai.vesqen.library.FolderGrantRenewalResult
import io.github.sumirenokai.vesqen.library.LibraryScanFailureReason
import io.github.sumirenokai.vesqen.library.LibrarySource
import io.github.sumirenokai.vesqen.library.LibrarySourceId
import io.github.sumirenokai.vesqen.library.LibrarySourceKind
import io.github.sumirenokai.vesqen.library.LibrarySourceScanResult
import io.github.sumirenokai.vesqen.library.LibrarySourceScanStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryScanStatusTest {
    @Test fun a_result_belongs_to_its_source_even_when_two_folders_share_a_name() {
        val folders = listOf("tree:a", "tree:b").map { LibrarySource(it, LibrarySourceKind.FOLDER, "Music") }
        val results = folders.map { LibrarySourceScanResult(LibrarySourceId.forScan(it.id), "Music", LibrarySourceScanStatus.COMPLETED) }
        assertEquals(results[1], results.resultFor(folders[1]))
        assertNull(results.take(1).resultFor(folders[1]))
    }

    @Test fun an_unknown_reason_is_not_made_more_precise() {
        assertEquals(R.string.library_source_scan_failed, scanFailureText(null))
        assertEquals(R.string.library_source_scan_failed, scanFailureText(LibraryScanFailureReason.READ_FAILED))
        assertEquals(R.string.library_source_no_permission, scanFailureText(LibraryScanFailureReason.PERMISSION_REQUIRED))
        assertEquals(R.string.library_source_not_ready, scanFailureText(LibraryScanFailureReason.PROVIDER_NOT_READY))
    }

    @Test fun only_a_renewed_folder_needs_no_explanation() {
        assertEquals(
            listOf(FolderGrantRenewalResult.RENEWED),
            FolderGrantRenewalResult.entries.filter { folderRenewalFailureText(it) == null },
        )
    }
}
