package io.github.sumirenokai.vesqen.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.io.IOException
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Reads artwork only through a provider-owned content URI.
 *
 * The cache is process-local and bounded: user artwork is never copied to disk. Artwork is
 * optional presentation data, so a missing provider row or permission change always falls back
 * to the neutral UI placeholder instead of affecting playback. M1 deliberately does not call
 * MediaMetadataRetriever.embeddedPicture: that API allocates the full unbounded APIC byte array
 * before application code can inspect or cap it.
 */
class AlbumArtworkLoader(context: Context) {
    private val contentResolver = context.applicationContext.contentResolver

    /** Memory only: list rows can reuse a warm image without a placeholder/IO round trip. */
    fun peek(track: AudioTrack, targetPx: Int): Bitmap? {
        val cache = imageCache
        val size = targetPx.coerceIn(MIN_ARTWORK_SIZE_PX, MAX_ARTWORK_SIZE_PX)
        return track.albumArtworkUri?.let {
            cache.peek(AlbumArtworkCacheKey.albumThumbnail(it, size, track.artworkRevision))
        } ?: cache.peek(AlbumArtworkCacheKey.mediaThumbnail(track, size))
    }

    fun load(track: AudioTrack, targetPx: Int): Bitmap? {
        // A refresh between the album request and its fallback must not promote either to a new scan.
        val cache = imageCache
        val requestedSize = targetPx.coerceIn(MIN_ARTWORK_SIZE_PX, MAX_ARTWORK_SIZE_PX)
        track.albumArtworkUri?.takeIf(String::isNotBlank)?.let { artworkUri ->
            val albumKey = AlbumArtworkCacheKey.albumThumbnail(
                artworkUri = artworkUri,
                targetPx = requestedSize,
                revision = track.artworkRevision,
            )
            cache.load(albumKey) {
                cache.loadMediaStoreThumbnail(artworkUri, requestedSize)
            }?.let { return it }
        }

        // Some MediaStore implementations can thumbnail the media item even when their album
        // collection does not serve a row thumbnail. Keep this fallback per track rather than
        // sharing it by album: embedded art can legitimately vary between media items.
        return cache.load(
            AlbumArtworkCacheKey.mediaThumbnail(track, requestedSize),
        ) {
            // #249: only a provider thumbnails; a file the whole-storage scan found has its embedded art.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !track.contentUri.startsWith(FILE_URI_PREFIX)) {
                cache.loadMediaStoreThumbnail(track.contentUri, requestedSize)
                    ?: loadEmbeddedArtwork(track, requestedSize)
            } else {
                loadEmbeddedArtwork(track, requestedSize)
            }
        }
    }

    private fun ArtworkCacheGeneration.loadMediaStoreThumbnail(contentUri: String, targetPx: Int): Bitmap? {
        if (contentUri.isBlank()) return null
        // #249: a cover beside a file the whole-storage scan found is itself a file, read directly.
        if (contentUri.startsWith(FILE_URI_PREFIX)) {
            return decodeLegacyArtwork(targetPx) { contentResolver.openInputStream(Uri.parse(contentUri)) }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return loadLegacyProviderArtwork(Uri.parse(contentUri), targetPx)
        }
        return try {
            contentResolver.loadThumbnail(Uri.parse(contentUri), Size(targetPx, targetPx), null)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    /**
     * Android 8/9 has no ContentResolver.loadThumbnail. Decode only the provider-owned album-art
     * stream, first reading its bounds and then choosing a power-of-two sample that caps the
     * decoded longest edge. This preserves the M1 memory boundary without allocating an
     * unbounded embedded APIC byte array.
     */
    private fun ArtworkCacheGeneration.loadLegacyProviderArtwork(uri: Uri, targetPx: Int): Bitmap? {
        val albumArtStreamUri = legacyAlbumArtStreamUri(uri.toString())
        // A MediaStore `albums/{id}` URI is a metadata row, not an image stream. Opening it as a
        // stream crashes inside some old OEM providers before returning to the app. Directly
        // decode non-album URIs (including SAF cover images), but use the standard singular
        // `albumart/{id}` stream for MediaStore album rows.
        if (albumArtStreamUri == null) {
            decodeLegacyArtwork(targetPx) { contentResolver.openInputStream(uri) }?.let { return it }
        }
        val mediaVolume = albumArtStreamUri?.let(::legacyMediaVolume)
        val shouldAttemptAlbumProvider = mediaVolume == null || mediaVolume !in blockedLegacyAlbumVolumes
        if (shouldAttemptAlbumProvider) albumArtStreamUri?.let { streamUri ->
            decodeLegacyArtwork(targetPx) {
                try {
                    contentResolver.openInputStream(Uri.parse(streamUri))
                } catch (denied: SecurityException) {
                    mediaVolume?.let(blockedLegacyAlbumVolumes::add)
                    throw denied
                }
            }?.let { return it }
        }
        // A denial of the volume-wide canonical stream says nothing about the per-album raw path.
        // Older OEM providers can reject `albumart/{id}` while still publishing a valid ALBUM_ART
        // value for each metadata row, so retain that bounded fallback for every album.
        val providerArtworkPath = resolveLegacyAlbumArtworkPath(uri) ?: return null
        return decodeLegacyArtwork(targetPx) { FileInputStream(providerArtworkPath) }
    }

    private fun decodeLegacyArtwork(
        targetPx: Int,
        openStream: () -> InputStream?,
    ): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream()?.use { input ->
            BitmapFactory.decodeStream(input, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateLegacyArtworkSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                targetPx = targetPx,
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        openStream()?.use { input ->
            BitmapFactory.decodeStream(input, null, options)
        }?.let { decoded ->
            val longestEdge = maxOf(decoded.width, decoded.height)
            if (longestEdge <= targetPx) {
                decoded
            } else {
                val scale = targetPx.toFloat() / longestEdge
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                ).also { scaled ->
                    if (scaled !== decoded) decoded.recycle()
                }
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: RuntimeException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    @Suppress("DEPRECATION")
    private fun resolveLegacyAlbumArtworkPath(albumUri: Uri): String? = try {
        contentResolver.query(
            albumUri,
            arrayOf(MediaStore.Audio.Albums.ALBUM_ART),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val pathIndex = cursor.getColumnIndex(MediaStore.Audio.Albums.ALBUM_ART)
            if (pathIndex < 0) null else cursor.getString(pathIndex)?.takeIf(String::isNotBlank)
        }
    } catch (_: SecurityException) {
        null
    } catch (_: RuntimeException) {
        null
    }

    /**
     * Final fallback on every Android version when MediaStore or an OEM provider withholds its
     * thumbnail. The container reader is stream-based and enforces a shared image-size boundary.
     */
    private fun loadEmbeddedArtwork(track: AudioTrack, targetPx: Int): Bitmap? = try {
        contentResolver.openAssetFileDescriptor(Uri.parse(track.contentUri), "r")?.use { descriptor ->
            descriptor.createInputStream().use { input ->
                extractBoundedEmbeddedArtwork(
                    input = input,
                    declaredLength = descriptor.length.takeIf { it > 0 } ?: track.fileSizeBytes.takeIf { it > 0 },
                )?.let { picture ->
                    decodeArtworkBytes(picture, 0, picture.size, targetPx)
                }
            }
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    } catch (_: RuntimeException) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun decodeArtworkBytes(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        targetPx: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, offset, length, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateLegacyArtworkSampleSize(bounds.outWidth, bounds.outHeight, targetPx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, offset, length, options) ?: return null
        val longestEdge = maxOf(decoded.width, decoded.height)
        if (longestEdge <= targetPx) return decoded
        val scale = targetPx.toFloat() / longestEdge
        return Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * scale).toInt().coerceAtLeast(1),
            (decoded.height * scale).toInt().coerceAtLeast(1),
            true,
        ).also { scaled ->
            if (scaled !== decoded) decoded.recycle()
        }
    }

    companion object {
        private const val MIN_ARTWORK_SIZE_PX = 32
        private const val MAX_ARTWORK_SIZE_PX = 512
        @Volatile
        internal var imageCache = ArtworkCacheGeneration()
            private set
        private val cacheEpoch = MutableStateFlow(0L)
        internal val imageCacheRevision = cacheEpoch.asStateFlow()
        private val mutableTintCacheRevision = MutableStateFlow(0L)
        internal val tintCacheRevision = mutableTintCacheRevision.asStateFlow()

        // Refreshes can retry image loads. Surviving catalog rows keep their artwork revision and hue.
        internal fun clearForLibraryRefresh() = clearBitmapCaches()

        /** Clears only process memory; original artwork remains owned by MediaStore or the file. */
        fun clearMemoryCache() {
            clearBitmapCaches()
            mutableTintCacheRevision.update { it + 1 }
        }

        @Synchronized
        private fun clearBitmapCaches() {
            val previous = imageCache
            imageCache = ArtworkCacheGeneration()
            previous.releaseBitmaps()
            cacheEpoch.update { it + 1 }
        }
    }
}

/** Old provider reads can finish, but can only register, publish and remove tasks in their own scan. */
internal class ArtworkCacheGeneration {
    @Volatile
    private var bitmaps: LruCache<String, Bitmap>? = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val unavailable = LruCache<String, Boolean>(256)
    private val inFlight = HashMap<String, FutureTask<Bitmap?>>()
    val blockedLegacyAlbumVolumes = ConcurrentHashMap.newKeySet<String>()

    // A stalled provider must not keep an entire obsolete bitmap cache alive.
    fun releaseBitmaps() {
        bitmaps = null
    }

    fun peek(key: String): Bitmap? = bitmaps?.get(key)

    fun load(key: String, loader: () -> Bitmap?): Bitmap? {
        var owner = false
        val task = synchronized(inFlight) {
            peek(key)?.let { return it }
            if (unavailable.get(key) != null) return null
            inFlight.getOrPut(key) {
                owner = true
                FutureTask {
                    loader().also { bitmap ->
                        bitmap?.prepareToDraw()
                        if (bitmap == null) unavailable.put(key, true) else bitmaps?.put(key, bitmap)
                    }
                }
            }
        }
        // Provider I/O, decoding, drawing preparation and waiting must not block unrelated keys.
        if (owner) task.run()
        return try {
            task.get()
        } catch (_: ExecutionException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            null
        } finally {
            if (owner) synchronized(inFlight) { inFlight.remove(key) }
        }
    }
}

internal const val MAX_EMBEDDED_ART_BYTES = 8 * 1024 * 1024
internal const val MAX_FLAC_METADATA_BYTES = 32 * 1024 * 1024
private const val MAX_FLAC_PICTURE_OVERHEAD_BYTES = 128 * 1024
private const val MAX_FLAC_MIME_BYTES = 1_024
private const val MAX_FLAC_DESCRIPTION_BYTES = 64 * 1024

/**
 * Extracts one bounded FLAC PICTURE block. The caller owns the returned byte array; malformed or
 * adversarial lengths fail closed without reading audio frames or allocating their declared size.
 */
internal fun extractBoundedFlacPicture(
    input: InputStream,
    maxPictureBytes: Int = MAX_EMBEDDED_ART_BYTES,
    maxMetadataBytes: Int = MAX_FLAC_METADATA_BYTES,
): ByteArray? {
    if (maxPictureBytes <= 0 || maxMetadataBytes <= 0) return null
    val magic = input.readArtworkExact(4) ?: return null
    if (!magic.contentEquals(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))) {
        return null
    }

    var scannedBytes = 4L
    while (scannedBytes <= maxMetadataBytes.toLong()) {
        val header = input.readArtworkExact(4) ?: return null
        scannedBytes += header.size
        val isLast = (header[0].toInt() and 0x80) != 0
        val blockType = header[0].toInt() and 0x7f
        val blockLength = ((header[1].toInt() and 0xff) shl 16) or
            ((header[2].toInt() and 0xff) shl 8) or
            (header[3].toInt() and 0xff)
        scannedBytes += blockLength.toLong()
        if (scannedBytes > maxMetadataBytes.toLong()) return null

        if (blockType == 6) {
            if (blockLength.toLong() > maxPictureBytes.toLong() + MAX_FLAC_PICTURE_OVERHEAD_BYTES) return null
            val block = input.readArtworkExact(blockLength) ?: return null
            extractFlacPictureBlock(block, maxPictureBytes)?.let { return it }
        } else if (!input.skipArtworkExactly(blockLength.toLong())) {
            return null
        }
        if (isLast) return null
    }
    return null
}

internal fun extractFlacPictureBlock(block: ByteArray, maxPictureBytes: Int): ByteArray? {
    var cursor = 0
    fun readInt(): Int? {
        val value = decodeBigEndianInt(block, cursor) ?: return null
        cursor += 4
        return value
    }
    fun skipBounded(length: Int, maximum: Int): Boolean {
        if (length < 0 || length > maximum) return false
        val next = cursor.toLong() + length.toLong()
        if (next > block.size.toLong()) return false
        cursor = next.toInt()
        return true
    }

    readInt() ?: return null // picture type
    val mimeLength = readInt() ?: return null
    if (!skipBounded(mimeLength, MAX_FLAC_MIME_BYTES)) return null
    val descriptionLength = readInt() ?: return null
    if (!skipBounded(descriptionLength, MAX_FLAC_DESCRIPTION_BYTES)) return null
    repeat(4) { readInt() ?: return null } // width, height, depth, indexed colours
    val pictureLength = readInt() ?: return null
    if (pictureLength <= 0 || pictureLength > maxPictureBytes) return null
    val pictureEnd = cursor.toLong() + pictureLength.toLong()
    if (pictureEnd > block.size.toLong()) return null
    return block.copyOfRange(cursor, pictureEnd.toInt())
}

internal fun decodeSynchsafeInt(bytes: ByteArray, offset: Int): Int? {
    if (offset < 0 || offset + 4 > bytes.size) return null
    var result = 0
    repeat(4) { index ->
        val value = bytes[offset + index].toInt() and 0xff
        if ((value and 0x80) != 0) return null
        result = (result shl 7) or value
    }
    return result
}

internal fun decodeBigEndianInt(bytes: ByteArray, offset: Int): Int? {
    if (offset < 0 || offset + 4 > bytes.size) return null
    var result = 0L
    repeat(4) { index ->
        result = (result shl 8) or (bytes[offset + index].toLong() and 0xff)
    }
    return result.takeIf { it <= Int.MAX_VALUE }?.toInt()
}

internal fun findId3ApicImageOffset(frame: ByteArray): Int? {
    if (frame.size < 4) return null
    val textEncoding = frame[0].toInt() and 0xff
    var cursor = 1
    while (cursor < frame.size && frame[cursor] != 0.toByte()) cursor++
    if (cursor >= frame.size) return null
    cursor++ // MIME terminator
    if (cursor >= frame.size) return null
    cursor++ // picture type
    return id3DescriptionEnd(frame, cursor, textEncoding)?.takeIf { it < frame.size }
}

/**
 * Where an ID3 picture description that starts at [start] ends, after its terminator; null if it
 * has none. UTF-16 text (encodings 1 and 2) ends with a zero code unit, so the terminator is looked
 * for two bytes at a time: `41 00 00 00` is "A" and its terminator, not a terminator one byte early (#219).
 */
internal fun id3DescriptionEnd(frame: ByteArray, start: Int, textEncoding: Int): Int? {
    val unitBytes = if (textEncoding == 1 || textEncoding == 2) 2 else 1
    var cursor = start
    while (cursor + unitBytes <= frame.size) {
        if ((0 until unitBytes).all { frame[cursor + it] == 0.toByte() }) return cursor + unitBytes
        cursor += unitBytes
    }
    return null
}

internal fun calculateLegacyArtworkSampleSize(width: Int, height: Int, targetPx: Int): Int {
    if (width <= 0 || height <= 0 || targetPx <= 0) return 1
    val decodedEdgeLimit = targetPx.toLong() * 2L
    val longestEdge = maxOf(width, height).toLong()
    var sampleSize = 1
    while (longestEdge / sampleSize > decodedEdgeLimit && sampleSize <= Int.MAX_VALUE / 2) {
        sampleSize *= 2
    }
    return sampleSize
}

/**
 * Android 8/9 MediaProvider exposes album artwork streams from the singular `albumart`
 * collection, while album metadata is queried from the plural `albums` collection. Several OEM
 * providers, including older Huawei builds, reject `openInputStream()` on the metadata URI even
 * though the matching artwork stream exists. Keep the volume segment so adopted storage volumes
 * are not silently redirected to the primary external volume.
 */
internal fun legacyAlbumArtStreamUri(albumMetadataUri: String): String? {
    val prefix = "content://media/"
    if (!albumMetadataUri.startsWith(prefix)) return null
    val segments = albumMetadataUri.removePrefix(prefix).trim('/').split('/')
    if (segments.size != 4 || segments[1] != "audio" || segments[2] != "albums") return null
    val albumId = segments[3].toLongOrNull()?.takeIf { it > 0 } ?: return null
    return "$prefix${segments[0]}/audio/albumart/$albumId"
}

private fun legacyMediaVolume(mediaUri: String): String? {
    val prefix = "content://media/"
    if (!mediaUri.startsWith(prefix)) return null
    return mediaUri.removePrefix(prefix).substringBefore('/').takeIf(String::isNotBlank)
}

internal object AlbumArtworkCacheKey {
    fun albumThumbnail(artworkUri: String, targetPx: Int, revision: Long): String = listOf(
        "album",
        artworkUri,
        targetPx,
        revision,
    ).joinToString(separator = "|")

    fun mediaThumbnail(track: AudioTrack, targetPx: Int): String = listOf(
        "media",
        track.contentUri,
        track.dateModifiedSeconds,
        targetPx,
        track.artworkRevision,
    ).joinToString(separator = "|")
}

private const val FILE_URI_PREFIX = "file://"
