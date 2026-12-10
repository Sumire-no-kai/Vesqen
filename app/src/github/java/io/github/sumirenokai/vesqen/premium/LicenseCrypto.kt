package io.github.sumirenokai.vesqen.premium

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

internal object LicenseCrypto {
    private val spkiHeader = byteArrayOf(
        0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x02, 0x01,
        0x06, 0x08, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00, 0x04,
    )

    fun publicKey(spki: ByteArray): PublicKey? {
        if (spki.size != 91 || !spki.copyOfRange(0, spkiHeader.size).contentEquals(spkiHeader)) return null
        return try {
            KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(spki))
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    fun verify(key: PublicKey, domain: String, payload: ByteArray, rawSignature: ByteArray): Boolean {
        val signature = rawToDer(rawSignature) ?: return false
        return try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(domain.toByteArray(Charsets.UTF_8))
                update(payload)
                verify(signature)
            }
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    fun derToRaw(der: ByteArray): ByteArray? {
        if (der.size !in 8..72 || der[0] != 0x30.toByte() || der[1].toInt() != der.size - 2) return null
        val raw = ByteArray(64)
        var offset = 2
        for (destination in listOf(0, 32)) {
            if (offset + 2 >= der.size || der[offset++] != 2.toByte()) return null
            val length = der[offset++].toInt()
            if (length !in 1..33 || offset + length > der.size || der[offset] < 0) return null
            val padded = length > 1 && der[offset] == 0.toByte()
            if (padded && der[offset + 1] >= 0) return null
            val width = if (padded) length - 1 else length
            if (width > 32) return null
            der.copyInto(raw, destination + 32 - width, offset + length - width, offset + length)
            offset += length
        }
        return raw.takeIf { offset == der.size }
    }

    private fun rawToDer(raw: ByteArray): ByteArray? {
        if (raw.size != 64) return null
        val integers = listOf(0, 32).map { offset ->
            val end = offset + 32
            var start = offset
            while (start < end - 1 && raw[start] == 0.toByte()) start++
            val padding = if (raw[start] < 0) 1 else 0
            val length = end - start + padding
            ByteArray(2 + length).apply {
                this[0] = 2
                this[1] = length.toByte()
                raw.copyInto(this, 2 + padding, start, end)
            }
        }
        return byteArrayOf(0x30, (integers[0].size + integers[1].size).toByte()) + integers[0] + integers[1]
    }

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    fun canonicalBase64(text: String): ByteArray? = try {
        Base64.getDecoder().decode(text).takeIf { Base64.getEncoder().encodeToString(it) == text }
    } catch (_: IllegalArgumentException) {
        null
    }

    fun decodeLicense(text: String): ByteArray? {
        if (text.length != 167) return null
        return try {
            Base64.getUrlDecoder().decode(text).takeIf { Base64.getUrlEncoder().withoutPadding().encodeToString(it) == text }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}
