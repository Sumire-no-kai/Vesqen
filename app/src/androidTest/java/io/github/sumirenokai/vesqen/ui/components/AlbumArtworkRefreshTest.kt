package io.github.sumirenokai.vesqen.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sumirenokai.vesqen.library.AlbumArtworkLoader
import io.github.sumirenokai.vesqen.library.AudioTrack
import io.github.sumirenokai.vesqen.ui.theme.VesqenTheme
import java.io.File
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class AlbumArtworkRefreshTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun refreshRetriesOnlyMissingImagesAndAccessChangesDiscardDisplayedImages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cover = File.createTempFile("album-artwork", ".png", context.cacheDir)
        val uri = Uri.fromFile(cover).toString()
        val track = mutableStateOf(AudioTrack(1, uri, "Song", "Artist", "Album", 1000, albumArtworkUri = uri))
        val image = compose.onAllNodesWithTag("loaded", useUnmergedTree = true)
        val fallback = compose.onAllNodesWithTag("vesqen.album-artwork.fallback", useUnmergedTree = true)
        val size = 48.dp
        fun writeImage() = cover.outputStream().use {
            check(Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        try {
            // Prime a real miss before composition so the first load cannot race the new image.
            assertNull(AlbumArtworkLoader(context).load(track.value, with(compose.density) { size.roundToPx() }))
            compose.setContent {
                VesqenTheme(darkTheme = false) {
                    AlbumArtwork(
                        modifier = Modifier.size(size),
                        targetSize = size,
                        track = track.value,
                        loadedArtworkModifier = Modifier.testTag("loaded"),
                    )
                }
            }
            fallback.assertCountEquals(1)
            writeImage()
            AlbumArtworkLoader.clearForLibraryRefresh()
            compose.waitUntil(5_000) { image.fetchSemanticsNodes().size == 1 }

            // Simulate lost and restored access without changing the app's system permissions.
            cover.writeBytes(byteArrayOf())
            AlbumArtworkLoader.clearForLibraryRefresh()
            image.assertCountEquals(1)
            AlbumArtworkLoader.clearMemoryCache()
            compose.waitUntil(5_000) { fallback.fetchSemanticsNodes().size == 1 }
            writeImage()
            AlbumArtworkLoader.clearMemoryCache()
            compose.waitUntil(5_000) { image.fetchSemanticsNodes().size == 1 }

            cover.writeBytes(byteArrayOf())
            compose.runOnIdle { track.value = track.value.copy(artworkRevision = 1) }
            compose.waitUntil(5_000) { fallback.fetchSemanticsNodes().size == 1 }
        } finally {
            cover.delete()
            AlbumArtworkLoader.clearMemoryCache()
        }
    }
}
