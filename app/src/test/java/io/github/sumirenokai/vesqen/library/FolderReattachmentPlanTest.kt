package io.github.sumirenokai.vesqen.library

import org.junit.Assert.assertEquals
import org.junit.Test

/** #164: which listed folder row takes over an old row's user data. */
class FolderReattachmentPlanTest {
    /** An old row last seen by scan 1, holding user data unless [data] is false. */
    private fun old(id: Long, name: String, size: Long, modified: Long, data: Boolean = true, hidden: Boolean = false) =
        FolderTrackIdentity(
            id, name, size, modified, holdsUserState = data, seenEpoch = 1, hidden = hidden,
            contentUri = "content://tree/$id",
        )

    /** A row listed by scan 3. An earlier completed scan has cleared [pendingInsert] on older copies. */
    private fun listed(
        id: Long,
        name: String,
        size: Long,
        modified: Long,
        pendingInsert: Long? = SCAN,
        data: Boolean = false,
    ) = FolderTrackIdentity(
        id, name, size, modified, holdsUserState = data, seenEpoch = SCAN, pendingInsertEpoch = pendingInsert,
        contentUri = "content://tree/$id",
    )

    private fun planFolderReattachments(missing: List<FolderTrackIdentity>, listed: List<FolderTrackIdentity>) =
        planFolderReattachments(missing, listed, scanEpoch = SCAN)

    private val none = emptyList<Pair<Long, Long>>()

    @Test
    fun `a moved file is found by name, size and time, a renamed one by size and time`() {
        val plan = planFolderReattachments(
            missing = listOf(old(1, "Aira.flac", 1_000, 100), old(2, "02 Tide.flac", 2_000, 200)),
            listed = listOf(listed(11, "Aira.flac", 1_000, 100), listed(12, "Tide (remaster).flac", 2_000, 200)),
        )
        assertEquals(setOf(1L to 11L, 2L to 12L), plan.toSet())
    }

    @Test
    fun `an uncompressed twin with another modified time takes nothing`() {
        // Two CD rips with the same sector count share size and duration, not their time.
        assertEquals(none, planFolderReattachments(listOf(old(1, "07.wav", 30_000_044, 100)), listOf(listed(11, "05.wav", 30_000_044, 175))))
    }

    @Test
    fun `a file that sat beside the old row all along keeps its own row`() {
        val original = old(1, "Aira.flac", 1_000, 100)
        val copy = listed(11, "Aira.flac", 1_000, 100, pendingInsert = null)
        assertEquals(none, planFolderReattachments(listOf(original), listOf(copy)))
        assertEquals(none, planFolderReattachments(listOf(original.copy(hidden = true)), listOf(copy)))
        // A stopped scan already saw the two files together.
        val pendingCopy = copy.copy(pendingInsertEpoch = 1)
        assertEquals(none, planFolderReattachments(listOf(original), listOf(pendingCopy)))
        // The copy's volume may be absent during the scan that hides the original.
        assertEquals(none, planFolderReattachments(listOf(original.copy(hidden = true)), listOf(pendingCopy)))
    }

    @Test
    fun `a pending insert can reconnect a moved file or a previously hidden one`() {
        val original = old(1, "Aira.flac", 1_000, 100)
        val moved = listed(11, "Aira.flac", 1_000, 100, pendingInsert = 2)
        assertEquals(listOf(1L to 11L), planFolderReattachments(listOf(original), listOf(moved)))
        assertEquals(listOf(1L to 11L), planFolderReattachments(listOf(original.copy(hidden = true)), listOf(moved)))
    }

    @Test
    fun `an older split needs the same unique document and a newer row`() {
        val original = old(5, "Song.wav", 1_000, 100, hidden = true)
        val same = listed(9, "Song.wav", 1_000, 100, pendingInsert = null).copy(contentUri = original.contentUri)
        assertEquals(listOf(5L to 9L), planFolderReattachments(listOf(original), listOf(same)))
        assertEquals(none, planFolderReattachments(listOf(original), listOf(same.copy(trackId = 2))))
        assertEquals(none, planFolderReattachments(listOf(original), listOf(same.copy(fileName = "Other.wav"))))
        val twin = listed(10, "Song.wav", 1_000, 100)
        assertEquals(none, planFolderReattachments(listOf(original), listOf(same, twin)))
    }

    @Test
    fun `an ambiguous key on either side pairs nothing`() {
        val aira = old(1, "Aira.flac", 1_000, 100)
        // Two listed copies.
        assertEquals(none, planFolderReattachments(listOf(aira), listOf(listed(11, "x.flac", 1_000, 100), listed(12, "y.flac", 1_000, 100))))
        // A listed copy with user data of its own still counts.
        assertEquals(none, planFolderReattachments(listOf(aira), listOf(listed(11, "x.flac", 1_000, 100), listed(12, "y.flac", 1_000, 100, data = true))))
        // Two old rows for one listed file, one of them without user data.
        assertEquals(none, planFolderReattachments(listOf(aira, old(2, "Aira.flac", 1_000, 100, data = false)), listOf(listed(11, "Aira.flac", 1_000, 100))))
    }

    @Test
    fun `a key the first pass shared stays ambiguous in the second`() {
        val plan = planFolderReattachments(
            missing = listOf(old(1, "a.flac", 1_000, 100), old(2, "b.flac", 1_000, 100)),
            listed = listOf(listed(11, "a.flac", 1_000, 100), listed(12, "c.flac", 1_000, 100)),
        )
        // a.flac pairs by name; b.flac and c.flac share (size, time) with the pair above, so they don't.
        assertEquals(listOf(1L to 11L), plan)
    }

    @Test
    fun `unknown size or time never pairs`() {
        assertEquals(none, planFolderReattachments(
            listOf(old(1, "a.flac", 0, 100), old(2, "b.flac", 1_000, 0)),
            listOf(listed(11, "a.flac", 0, 100), listed(12, "b.flac", 1_000, 0)),
        ))
    }

    @Test
    fun `a new row that played before the scan completed still pairs`() {
        // Its data is merged into the old row, which keeps its catalog ID.
        assertEquals(listOf(1L to 11L), planFolderReattachments(listOf(old(1, "a.flac", 1_000, 100)), listOf(listed(11, "a.flac", 1_000, 100, data = true))))
    }

    private companion object {
        const val SCAN = 3L
    }
}
