package io.github.sumirenokai.vesqen.library

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Grouping and order rules. The ICU name order itself is checked on a device (LibraryNameOrderTest). */
class LibraryBrowseTest {
    private val names: Comparator<String> = String.CASE_INSENSITIVE_ORDER

    private val tracks = listOf(
        track(1, "Second", "Mori", "Quiet", trackNumber = 2, genre = "Ambient", playCount = 4),
        track(2, "First", "Mori", "Quiet", trackNumber = 1, genre = "Ambient", playCount = 8),
        track(3, "Elsewhere", "Nari", "Open", trackNumber = 1, genre = "Jazz", playCount = 2),
    )

    @Test
    fun `album browsing keeps disc and track order`() {
        val quiet = buildLibraryCollections(LibraryBrowseMode.ALBUMS, tracks, emptyList(), names)
            .first { it.title == "Quiet" }

        assertEquals(listOf(2L, 1L), quiet.tracks.map(AudioTrack::id))
    }

    @Test
    fun `playlist browsing preserves explicit playlist order`() {
        val playlist = LibraryPlaylist(7, "Night", listOf(3, 1), 1, 2)

        val collection = buildLibraryCollections(LibraryBrowseMode.PLAYLISTS, tracks, listOf(playlist), names).single()

        assertEquals(listOf(3L, 1L), collection.tracks.map(AudioTrack::id))
    }

    @Test
    fun `artist sort orders artists by name, not by their album count`() {
        val many = (1..10).map { album ->
            track(100L + album, "Song $album", "Zed", "Album $album", trackNumber = 1, genre = "Pop", playCount = 0)
        }
        val few = listOf(
            track(200, "One", "Amy", "First", trackNumber = 1, genre = "Pop", playCount = 0),
            track(201, "Two", "Amy", "Second", trackNumber = 1, genre = "Pop", playCount = 0),
        )
        val artists = buildLibraryCollections(LibraryBrowseMode.ARTISTS, many + few, emptyList(), names)

        // Their subtitles are album counts, "10" and "2"; compared as text "10" came first.
        assertEquals(listOf("Amy", "Zed"), sortLibraryCollections(artists, LibrarySortOrder.ARTIST, names).map(LibraryCollection::title))
        // Albums still sort by their artist.
        val albums = buildLibraryCollections(LibraryBrowseMode.ALBUMS, many + few, emptyList(), names)
        assertEquals("Amy", sortLibraryCollections(albums, LibrarySortOrder.ARTIST, names).first().subtitle)
    }

    @Test
    fun `most played sorting is deterministic`() {
        assertEquals(
            listOf(2L, 1L, 3L),
            sortLibraryTracks(tracks, LibrarySortOrder.MOST_PLAYED, names).map(AudioTrack::id),
        )
    }

    @Test
    fun `collection sorting uses aggregate listening history`() {
        val albums = buildLibraryCollections(LibraryBrowseMode.ALBUMS, tracks, emptyList(), names)

        assertEquals(
            listOf("Quiet", "Open"),
            sortLibraryCollections(albums, LibrarySortOrder.MOST_PLAYED, names).map(LibraryCollection::title),
        )
    }

    @Test
    fun `numeric sorts read each member once on the 20k fixture and in skewed groups`() {
        val random = Random(20261227)
        var reads = 0
        fun collection(group: Int, count: Int): LibraryCollection {
            val members = List(count) { index ->
                tracks.first().copy(
                    playCount = random.nextInt(1000),
                    dateModifiedSeconds = (index % 9).toLong(),
                    lastPlayedAtMs = (group % 17).toLong(),
                )
            }
            val counted = object : AbstractList<AudioTrack>() {
                override val size get() = members.size
                override fun get(index: Int): AudioTrack {
                    reads++
                    return members[index]
                }
            }
            return LibraryCollection("key$group", "title$group", "", counted)
        }
        val uniform = List(400) { collection(it, 50) }
        val skewed = List(100) { collection(it, if (it == 0) 19_901 else 1) }
        for (fixture in listOf(uniform, skewed)) {
            for (order in LibrarySortOrder.entries) {
                val expected = when (order) {
                    LibrarySortOrder.RECENTLY_ADDED -> compareByDescending<LibraryCollection> {
                        it.tracks.maxOfOrNull(AudioTrack::dateModifiedSeconds) ?: 0L
                    }
                    LibrarySortOrder.RECENTLY_PLAYED -> compareByDescending<LibraryCollection> {
                        it.tracks.maxOfOrNull(AudioTrack::lastPlayedAtMs) ?: 0L
                    }
                    LibrarySortOrder.MOST_PLAYED -> compareByDescending<LibraryCollection> {
                        it.tracks.sumOf(AudioTrack::playCount)
                    }
                    else -> compareBy<LibraryCollection> { it.title }
                }.thenBy { it.title }
                val reference = fixture.sortedWith(expected)
                val numeric = order == LibrarySortOrder.RECENTLY_ADDED ||
                    order == LibrarySortOrder.RECENTLY_PLAYED || order == LibrarySortOrder.MOST_PLAYED
                reads = 0
                val sorted = sortLibraryCollections(fixture, order, naturalOrder())
                assertEquals(order.name, if (numeric) 20_000 else 0, reads)
                assertEquals(order.name, reference.map { it.key }, sorted.map { it.key })
            }
        }
    }

    @Test
    fun `missing dates and empty groups tie at zero with stable name ties and extreme histories`() {
        val extreme = tracks.first().copy(
            playCount = Int.MAX_VALUE, lastPlayedAtMs = Long.MAX_VALUE, dateModifiedSeconds = Long.MAX_VALUE,
        )
        val groups = listOf(
            LibraryCollection("empty", "Same", "", emptyList()),
            LibraryCollection("missing", "same", "", listOf(tracks.first().copy(playCount = 0))),
            LibraryCollection("high", "Zulu", "", listOf(extreme)),
            LibraryCollection("alpha", "Alpha", "", emptyList()),
        )
        for (order in LibrarySortOrder.entries) {
            val expected = when (order) {
                LibrarySortOrder.ALBUM, LibrarySortOrder.ARTIST, LibrarySortOrder.TITLE ->
                    listOf("alpha", "empty", "missing", "high")
                else -> listOf("high", "alpha", "empty", "missing")
            }
            assertEquals(order.name, expected, sortLibraryCollections(groups, order, names).map { it.key })
        }
    }

    @Test
    fun `same-named albums by different artists stay apart without an album artist`() {
        val hits = listOf(
            track(20, "One", "Artist A", "Greatest Hits", trackNumber = 1, genre = "Pop", playCount = 0),
            track(21, "Two", "Artist B", "Greatest Hits", trackNumber = 1, genre = "Pop", playCount = 0),
        )

        val albums = buildLibraryCollections(LibraryBrowseMode.ALBUMS, hits, emptyList(), names)

        assertEquals(listOf(listOf(20L), listOf(21L)), albums.map { album -> album.tracks.map(AudioTrack::id) }.sortedBy { it.first() })
        assertEquals(setOf("Artist A", "Artist B"), albums.map(LibraryCollection::subtitle).toSet())
    }

    @Test
    fun `a compilation without an album artist stays one album`() {
        val compilation = listOf("Artist A", "Artist B", "Artist C").mapIndexed { index, artist ->
            track(30L + index, "Song $index", artist, "Summer Mix", trackNumber = index + 1, genre = "Pop", playCount = 0)
                .copy(folderName = "Music/Compilations/Summer Mix")
        }

        val album = buildLibraryCollections(LibraryBrowseMode.ALBUMS, compilation, emptyList(), names).single()

        assertEquals(listOf(30L, 31L, 32L), album.tracks.map(AudioTrack::id))
    }

    @Test
    fun `disc folders of one album without an album artist stay one album`() {
        val discs = listOf(
            track(40, "Second disc", "Mori", "Long Night", trackNumber = 1, genre = "Pop", playCount = 0)
                .copy(discNumber = 2, folderName = "Music/Mori/Long Night/Disc 2"),
            track(41, "First disc", "Mori", "Long Night", trackNumber = 1, genre = "Pop", playCount = 0)
                .copy(discNumber = 1, folderName = "Music/Mori/Long Night/CD1/"),
            track(42, "Loose copy", "Mori", "Long Night", trackNumber = 1, genre = "Pop", playCount = 0)
                .copy(folderName = "Music/Elsewhere/Long Night"),
        )

        val albums = buildLibraryCollections(LibraryBrowseMode.ALBUMS, discs, emptyList(), names)

        assertEquals(2, albums.size)
        assertEquals(listOf(41L, 40L), albums.single { it.tracks.size == 2 }.tracks.map(AudioTrack::id))
    }

    @Test
    fun `disc folders beside each other stay one album without an album artist`() {
        val discs = listOf("Music/Pink Floyd/The Wall (Disc 1)", "Music/Pink Floyd/The Wall (Disc 2)").mapIndexed { index, folder ->
            track(50L + index, "Side $index", "Pink Floyd", "The Wall", trackNumber = 1, genre = "Rock", playCount = 0)
                .copy(discNumber = index + 1, folderName = folder)
        }

        val album = buildLibraryCollections(LibraryBrowseMode.ALBUMS, discs, emptyList(), names).single()

        assertEquals(listOf(50L, 51L), album.tracks.map(AudioTrack::id))
        assertEquals("Music/A/Long Night", albumFolder("Music/A/Long Night CD2"))
        assertEquals("Music/A/Long Night", albumFolder("Music/A/Long Night [Disc 1]"))
        assertEquals("Music/A/Long Night", albumFolder("Music/A/Long Night - CD 1"))
        assertEquals("Music/A/Long Night", albumFolder("Music/A/Long Night/CD1/"))
        assertEquals("Music/A/Long Night", albumFolder("Music/A/Long Night/(Disc 1)"))
        // A name that only ends in letters and a digit is not a disc.
        assertEquals("Music/A/ABCD1", albumFolder("Music/A/ABCD1"))
    }

    @Test
    fun `same-named albums stay apart in the songs list and the artist count`() {
        val hits = listOf(
            track(60, "One", "Mori", "Greatest Hits", trackNumber = 1, genre = "Pop", playCount = 0).copy(folderName = "Music/A/Greatest Hits"),
            track(61, "One", "Mori", "Greatest Hits", trackNumber = 1, genre = "Pop", playCount = 0).copy(folderName = "Music/B/Greatest Hits"),
            track(62, "Two", "Mori", "Greatest Hits", trackNumber = 2, genre = "Pop", playCount = 0).copy(folderName = "Music/A/Greatest Hits"),
        )

        // Sorted by album, one album's tracks follow each other instead of interleaving.
        val order = sortLibraryTracks(hits, LibrarySortOrder.ALBUM, names).map(AudioTrack::id)
        assertEquals(listOf(60L, 62L), order.filter { it != 61L })
        assertEquals(1, kotlin.math.abs(order.indexOf(60L) - order.indexOf(62L)))
        assertEquals("2", buildLibraryCollections(LibraryBrowseMode.ARTISTS, hits, emptyList(), names).single().subtitle)
    }

    @Test
    fun `songs inside a folder or a genre keep the plain order with digits first`() {
        // Like the Songs index, this collection order puts names that start with a digit last.
        val digitsLast = compareBy<String> { it.firstOrNull()?.isDigit() == true }.then(String.CASE_INSENSITIVE_ORDER)
        val files = listOf("Bonus Track", "02 Song", "01 Intro").mapIndexed { index, name ->
            tracks[0].copy(id = 70L + index, title = name, fileName = "$name.flac", folderName = "Music/Album")
        }

        val folder = buildLibraryCollections(LibraryBrowseMode.FOLDERS, files, emptyList(), digitsLast).single()
        val genre = buildLibraryCollections(LibraryBrowseMode.GENRES, files, emptyList(), digitsLast).single()

        assertEquals(listOf("01 Intro.flac", "02 Song.flac", "Bonus Track.flac"), folder.tracks.map(AudioTrack::fileName))
        assertEquals(listOf("01 Intro", "02 Song", "Bonus Track"), genre.tracks.map(AudioTrack::title))
    }

    @Test
    fun `songs without an album stay one group in the album sort`() {
        val untagged = listOf(
            track(80, "x", "Mori", "", trackNumber = 1, genre = "Pop", playCount = 0).copy(folderName = "Music/A"),
            track(81, "y", "Mori", "", trackNumber = 1, genre = "Pop", playCount = 0).copy(folderName = "Music/B"),
            track(82, "z", "Mori", "", trackNumber = 2, genre = "Pop", playCount = 0).copy(folderName = "Music/A"),
        )

        assertEquals(listOf(80L, 81L, 82L), sortLibraryTracks(untagged, LibrarySortOrder.ALBUM, names).map(AudioTrack::id))
    }

    @Test
    fun `the same folder path on two storages is two folders and two albums`() {
        // #218: the phone and an SD card both hold Music/Live, and two added folders are both called Music.
        fun live(id: Long, contentUri: String) =
            track(id, "Song $id", "Mori", "Live", trackNumber = id.toInt(), genre = "Pop", playCount = 0)
                .copy(contentUri = contentUri, folderName = "Music/Live")
        val tree = "content://com.android.externalstorage.documents/tree"
        val songs = listOf(
            live(1, "content://media/external_primary/audio/media/1"),
            live(2, "content://media/external_primary/audio/media/2"),
            live(3, "content://media/1234-abcd/audio/media/1"),
            live(4, "$tree/primary%3AMusic/document/primary%3AMusic%2FLive%2F4.flac"),
            live(5, "$tree/primary%3AMusic/document/primary%3AMusic%2FLive%2F5.flac"),
            live(6, "$tree/1234-ABCD%3AMusic/document/1234-ABCD%3AMusic%2FLive%2F6.flac"),
        )
        val sameFolder = setOf(setOf(1L, 2L), setOf(3L), setOf(4L, 5L), setOf(6L))

        val other = live(7, "content://media/external_primary/audio/media/7").copy(folderName = "Music/Studio")
        val folders = buildLibraryCollections(LibraryBrowseMode.FOLDERS, songs + other, emptyList(), names)
            .filter { it.title == "Live" }
        assertEquals(sameFolder, folders.map { folder -> folder.tracks.map(AudioTrack::id).toSet() }.toSet())
        assertEquals(setOf("Live" to "Music"), folders.map { it.title to it.subtitle }.toSet())
        // Folders that look the same name their storage; one whose name is its own does not.
        assertEquals(
            setOf("media:external_primary", "media:1234-abcd", "tree:com.android.externalstorage.documents/primary%3AMusic",
                "tree:com.android.externalstorage.documents/1234-ABCD%3AMusic"),
            folders.mapNotNull(LibraryCollection::storageKey).toSet(),
        )
        assertEquals(
            null,
            buildLibraryCollections(LibraryBrowseMode.FOLDERS, songs + other, emptyList(), names).single { it.title == "Studio" }.storageKey,
        )
        // Without an album artist, the folder decides the album, so these are four albums too.
        val albums = buildLibraryCollections(LibraryBrowseMode.ALBUMS, songs, emptyList(), names)
        assertEquals(sameFolder, albums.map { album -> album.tracks.map(AudioTrack::id).toSet() }.toSet())
        // Android 9 lists every volume as "external", and other URIs name no storage: as before #218.
        assertEquals(folderStorageKey("content://media/external/audio/media/1"), folderStorageKey("content://media/external/audio/media/2"))
        assertEquals("", folderStorageKey("content://track/1"))
    }

    @Test
    fun `an album artist keeps one album across folders`() {
        val split = listOf(
            tracks[0].copy(albumArtist = "Mori", folderName = "Music/One"),
            tracks[1].copy(albumArtist = "Mori", folderName = "Music/Two"),
        )

        assertEquals(1, buildLibraryCollections(LibraryBrowseMode.ALBUMS, split, emptyList(), names).size)
    }

    @Test
    fun `album collection keys cannot collide through metadata separators`() {
        val ambiguous = listOf(
            tracks.first().copy(id = 10, albumArtist = "a::b", album = "c"),
            tracks.first().copy(id = 11, albumArtist = "a", album = "b::c"),
        )

        val collections = buildLibraryCollections(LibraryBrowseMode.ALBUMS, ambiguous, emptyList(), names)

        assertEquals(2, collections.size)
        assertEquals(2, collections.map(LibraryCollection::key).distinct().size)
    }

    @Test
    fun `collection keys are namespaced by browse mode`() {
        val track = tracks.first().copy(artist = "Ambient", genre = "Ambient")

        val artistKey = buildLibraryCollections(LibraryBrowseMode.ARTISTS, listOf(track), emptyList(), names).single().key
        val genreKey = buildLibraryCollections(LibraryBrowseMode.GENRES, listOf(track), emptyList(), names).single().key

        assertNotEquals(artistKey, genreKey)
    }

    @Test
    fun `a folder is titled by its own name with the path above it as the subtitle`() {
        val folders = buildLibraryCollections(LibraryBrowseMode.FOLDERS, tracks, emptyList(), names)

        assertEquals(listOf("Open", "Quiet"), folders.map(LibraryCollection::title))
        assertEquals(listOf("Music/Nari", "Music/Mori"), folders.map(LibraryCollection::subtitle))
    }

    @Test
    fun `two folders with the same name stay apart`() {
        val copies = listOf(
            tracks[0].copy(folderName = "Music/A/CD1/"),
            tracks[2].copy(folderName = "Music/B/CD1/"),
        )

        val folders = buildLibraryCollections(LibraryBrowseMode.FOLDERS, copies, emptyList(), names)

        assertEquals(listOf("CD1", "CD1"), folders.map(LibraryCollection::title))
        assertEquals(setOf("Music/A", "Music/B"), folders.map(LibraryCollection::subtitle).toSet())
    }

    @Test
    fun `folder paths split at the last slash`() {
        assertEquals("Music/Demo" to "Copper Hours", folderPathParts("Music/Demo/Copper Hours/"))
        // Before Android 10 the folder name has no path in front of it.
        assertEquals("" to "Copper Hours", folderPathParts("Copper Hours"))
        assertEquals("" to "", folderPathParts(""))
    }

    @Test
    fun `a song with several artists is in each of their collections and counts there`() {
        val shared = listOf(
            track(70, "Theme", "塞壬唱片-MSR/Adam Gubman", "Arknights OST", trackNumber = 1, genre = "Game", playCount = 0),
            track(71, "Solo", "Adam Gubman", "Solo", trackNumber = 1, genre = "Game", playCount = 0),
            // No album artist: the folder keeps both Solo songs one album (#170 P3).
            track(72, "Duet", "adam gubman feat. Nari", "Solo", trackNumber = 2, genre = "Game", playCount = 0)
                .copy(folderName = "Music/Adam Gubman/Solo"),
        )

        val artists = buildLibraryCollections(LibraryBrowseMode.ARTISTS, shared, emptyList(), names)

        assertEquals(listOf("Adam Gubman", "Nari", "塞壬唱片-MSR"), artists.map(LibraryCollection::title))
        val adam = artists.first { it.title == "Adam Gubman" }
        assertEquals(setOf(70L, 71L, 72L), adam.tracks.map(AudioTrack::id).toSet())
        assertEquals("2", adam.subtitle)
        assertEquals(listOf(70L), artists.first { it.title == "塞壬唱片-MSR" }.tracks.map(AudioTrack::id))
        assertEquals(listOf(72L), artists.first { it.title == "Nari" }.tracks.map(AudioTrack::id))
        assertEquals(artists.size, artists.map(LibraryCollection::key).distinct().size)
    }

    @Test
    fun `names in different case are one artist shown in the spelling most songs use`() {
        val spellings = listOf(
            track(80, "One", "mori", "A", trackNumber = 1, genre = "Pop", playCount = 0),
            track(81, "Two", "Mori", "B", trackNumber = 1, genre = "Pop", playCount = 0),
            track(82, "Three", "Mori / Nari", "C", trackNumber = 1, genre = "Pop", playCount = 0),
            track(83, "Four", "NARI", "D", trackNumber = 1, genre = "Pop", playCount = 0),
        )

        val artists = buildLibraryCollections(LibraryBrowseMode.ARTISTS, spellings, emptyList(), names)

        // Mori twice against mori once; NARI and Nari once each, where the tie takes the first in code order.
        assertEquals(listOf("Mori", "NARI"), artists.map(LibraryCollection::title))
        assertEquals(listOf(3, 2), artists.map { it.tracks.size })
    }

    @Test
    fun `switched off, artists group by the whole tag as before`() {
        val shared = listOf(
            track(90, "Theme", "Mori/Nari", "Duets", trackNumber = 1, genre = "Pop", playCount = 0),
            track(91, "Solo", "Mori", "Solo", trackNumber = 1, genre = "Pop", playCount = 0),
            track(92, "Again", "mori", "Solo", trackNumber = 2, genre = "Pop", playCount = 0),
        )
        val off = ArtistNames(ArtistSplitSettings(enabled = false))

        val artists = buildLibraryCollections(LibraryBrowseMode.ARTISTS, shared, emptyList(), names, off)

        assertEquals(listOf("Mori", "mori", "Mori/Nari"), artists.map(LibraryCollection::title))
    }

    @Test
    fun `albums keep their artist tag whole while artists split`() {
        val shared = listOf(
            track(95, "Theme", "Mori/Nari", "Duets", trackNumber = 1, genre = "Pop", playCount = 0).copy(albumArtist = "Mori/Nari"),
            track(96, "Reprise", "Mori", "Duets", trackNumber = 2, genre = "Pop", playCount = 0).copy(albumArtist = "Mori/Nari"),
        )

        val album = buildLibraryCollections(LibraryBrowseMode.ALBUMS, shared, emptyList(), names).single()

        assertEquals("Mori/Nari", album.subtitle)
        assertEquals(listOf(95L, 96L), album.tracks.map(AudioTrack::id))
        assertEquals(
            listOf("1", "1"),
            buildLibraryCollections(LibraryBrowseMode.ARTISTS, shared, emptyList(), names).map(LibraryCollection::subtitle),
        )
    }

    private fun track(
        id: Long,
        title: String,
        artist: String,
        album: String,
        trackNumber: Int,
        genre: String,
        playCount: Int,
    ) = AudioTrack(
        id = id,
        contentUri = "content://track/$id",
        title = title,
        artist = artist,
        album = album,
        durationMs = 1_000,
        trackNumber = trackNumber,
        genre = genre,
        folderName = "Music/$artist/$album",
        playCount = playCount,
    )
}
