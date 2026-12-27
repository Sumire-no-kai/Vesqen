package io.github.sumirenokai.vesqen.library

import android.graphics.Bitmap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AlbumArtworkCacheLifecycleTest {
    @Test
    fun `a pending success or miss cannot publish after a scan`() {
        listOf(bitmap(), null).forEach { oldResult ->
            val worker = Executors.newSingleThreadExecutor()
            val ready = CountDownLatch(1)
            val publish = CountDownLatch(1)
            AlbumArtworkLoader.clearMemoryCache()
            val previous = AlbumArtworkLoader.imageCache
            try {
                val stale = worker.submit<Bitmap?> {
                    previous.load("cover") {
                        ready.countDown()
                        publish.await()
                        oldResult
                    }
                }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                AlbumArtworkLoader.clearForLibraryRefresh()
                publish.countDown()
                assertSame(oldResult, stale.get(5, TimeUnit.SECONDS))

                val current = AlbumArtworkLoader.imageCache
                assertNull(current.peek("cover"))
                val fresh = bitmap()
                assertSame(fresh, current.load("cover") { fresh })
                assertSame(fresh, current.peek("cover"))
            } finally {
                publish.countDown()
                worker.shutdownNow()
                AlbumArtworkLoader.clearMemoryCache()
            }
        }
    }

    @Test
    fun `an old success or miss registering after invalidation cannot own or remove a new request`() {
        listOf(bitmap(), null).forEach { oldResult ->
            val workers = Executors.newFixedThreadPool(2)
            val registered = CountDownLatch(1)
            val finishOld = CountDownLatch(1)
            val startedNew = CountDownLatch(1)
            val finishNew = CountDownLatch(1)
            // Pause between taking the generation and registering its first request.
            val previous = AlbumArtworkLoader.imageCache
            AlbumArtworkLoader.clearMemoryCache()
            val current = AlbumArtworkLoader.imageCache
            val fresh = bitmap()
            try {
                val stale = workers.submit<Bitmap?> {
                    previous.load("cover") {
                        registered.countDown()
                        finishOld.await()
                        oldResult
                    }
                }
                assertTrue(registered.await(5, TimeUnit.SECONDS))
                val owner = workers.submit<Bitmap?> {
                    current.load("cover") {
                        startedNew.countDown()
                        finishNew.await()
                        fresh
                    }
                }
                assertTrue(startedNew.await(5, TimeUnit.SECONDS))
                finishOld.countDown()
                assertSame(oldResult, stale.get(5, TimeUnit.SECONDS))

                // An interrupted waiter must join the pending task and leave it intact, never decode.
                val waiter = workers.submit<Boolean> {
                    Thread.currentThread().interrupt()
                    var decoded = false
                    val result = current.load("cover") {
                        decoded = true
                        oldResult
                    }
                    Thread.interrupted() && !decoded && result == null
                }
                assertTrue(waiter.get(5, TimeUnit.SECONDS))
                finishNew.countDown()
                assertSame(fresh, owner.get(5, TimeUnit.SECONDS))
                assertSame(fresh, current.load("cover") { null })
            } finally {
                finishOld.countDown()
                finishNew.countDown()
                workers.shutdownNow()
                AlbumArtworkLoader.clearMemoryCache()
            }
        }
    }

    @Test
    fun `a miss and a denied volume last only for the current access state`() {
        val cache = AlbumArtworkLoader.imageCache
        cache.blockedLegacyAlbumVolumes.add("external")
        assertNull(cache.load("missing") { null })
        assertNull(cache.load("missing") { bitmap() })
        AlbumArtworkLoader.clearMemoryCache()
        val restored = AlbumArtworkLoader.imageCache
        assertTrue(restored.blockedLegacyAlbumVolumes.isEmpty())
        val fresh = bitmap()
        assertSame(fresh, restored.load("missing") { fresh })
        AlbumArtworkLoader.clearMemoryCache()
    }

    @Test
    fun `ordinary scans preserve cover tints while access changes invalidate them`() {
        val tintRevision = AlbumArtworkLoader.tintCacheRevision.value
        val imageRevision = AlbumArtworkLoader.imageCacheRevision.value

        AlbumArtworkLoader.clearForLibraryRefresh()
        assertEquals(tintRevision, AlbumArtworkLoader.tintCacheRevision.value)
        assertEquals(imageRevision + 1, AlbumArtworkLoader.imageCacheRevision.value)

        AlbumArtworkLoader.clearMemoryCache()
        assertEquals(tintRevision + 1, AlbumArtworkLoader.tintCacheRevision.value)
        assertEquals(imageRevision + 2, AlbumArtworkLoader.imageCacheRevision.value)
    }

    private fun bitmap() = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
