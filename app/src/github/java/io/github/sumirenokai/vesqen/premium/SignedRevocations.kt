package io.github.sumirenokai.vesqen.premium

import android.content.Context
import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonToken
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.security.PublicKey
import java.util.Base64

internal const val MaxRevocationPayloadBytes = 8 * 1024 * 1024
internal const val MaxRevocationResponseBytes = ((MaxRevocationPayloadBytes + 2) / 3) * 4 + 1024

internal data class SignedRevocations(val generatedAt: Long, val ids: LicenseRevocations)

internal fun verifySignedRevocations(text: String, keys: Map<Int, PublicKey>): SignedRevocations? {
    if (text.length > MaxRevocationResponseBytes) return null
    val envelope = LicenseHttpResponse(200, text).json() ?: return null
    val keyId = envelope.opt("keyId") as? Int ?: return null
    val key = keys[keyId] ?: return null
    val signature = (envelope.opt("signature") as? String)
        ?.takeIf { it.length == 88 }?.let(LicenseCrypto::canonicalBase64) ?: return null
    val encoded = envelope.opt("payload") as? String ?: return null
    val bytes = try {
        Base64.getDecoder().decode(encoded)
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (bytes.size > MaxRevocationPayloadBytes || !LicenseCrypto.verify(key, "vesqen.revocations.v1\n", bytes, signature)) return null
    return try {
        // Parse only authenticated payload bytes, and stream IDs to avoid retaining a JSON tree.
        JsonReader(InputStreamReader(bytes.inputStream(), Charsets.UTF_8.newDecoder())).use(::readList)
    } catch (_: IOException) {
        null
    } catch (_: IllegalStateException) {
        null
    }
}

private fun readList(input: JsonReader): SignedRevocations? {
    var version: Long? = null
    var generatedAt: Long? = null
    var purchases: Set<String>? = null
    var licenses: Set<String>? = null
    val fields = mutableSetOf<String>()
    input.beginObject()
    while (input.hasNext()) {
        val name = input.nextName()
        if (!fields.add(name)) return null
        when (name) {
            "version" -> version = input.readInteger() ?: return null
            "generatedAt" -> generatedAt = input.readInteger() ?: return null
            "purchases" -> purchases = input.readIds() ?: return null
            "licenses" -> licenses = input.readIds() ?: return null
            else -> return null
        }
    }
    input.endObject()
    if (input.peek() != JsonToken.END_DOCUMENT || version != 1L || generatedAt == null || generatedAt <= 0 ||
        purchases == null || licenses == null
    ) return null
    return SignedRevocations(generatedAt, LicenseRevocations(purchases, licenses))
}

private fun JsonReader.readInteger(): Long? = if (peek() == JsonToken.NUMBER) nextString().toLongOrNull() else null

private fun JsonReader.readIds(): Set<String>? {
    val values = mutableSetOf<String>()
    beginArray()
    while (hasNext()) {
        if (peek() != JsonToken.STRING) return null
        val id = nextString()
        if (id.length != 24 || id.any { it !in '0'..'9' && it !in 'a'..'f' } || !values.add(id)) return null
    }
    endArray()
    return values
}

internal fun HttpsLicenseTransport.fetchRevocations(): String? {
    val result = request("/v1/licenses/revocations", body = null, maxResponseBytes = MaxRevocationResponseBytes)
    return result.body.takeIf { result.status == 200 }
}

internal interface RevocationStore {
    fun read(): String?
    fun write(value: String)
}

internal class AndroidRevocationStore(context: Context) : RevocationStore {
    private val file by lazy { AtomicFile(File(context.noBackupFilesDir, "license-revocations.json")) }

    override fun read(): String? = file.readPrivateBytes(MaxRevocationResponseBytes)?.toString(Charsets.UTF_8)

    override fun write(value: String) {
        file.writePrivateBytes(value.toByteArray(Charsets.UTF_8))
        if (read() != value) throw IOException("Revocation list did not persist")
    }
}
