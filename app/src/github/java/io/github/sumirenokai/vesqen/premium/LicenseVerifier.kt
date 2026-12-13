package io.github.sumirenokai.vesqen.premium

import java.security.MessageDigest
import java.security.PublicKey

internal data class LicenseClaims(
    val purchaseId: String,
    val licenseId: String,
    val fingerprint: ByteArray,
    val issuedDay: Int,
)

internal data class LicenseRevocations(
    val purchases: Set<String> = emptySet(),
    val licenses: Set<String> = emptySet(),
) {
    fun contains(claims: LicenseClaims): Boolean = claims.purchaseId in purchases || claims.licenseId in licenses
}

internal class LicenseVerifier(private val keys: Map<Int, PublicKey>) {
    fun verify(encoded: String): LicenseClaims? {
        val bytes = LicenseCrypto.decodeLicense(encoded) ?: return null
        if (bytes.size != 125 || bytes[0] != 1.toByte() || bytes[2] != 1.toByte()) return null
        val key = keys[bytes[1].toInt() and 255] ?: return null
        if (!LicenseCrypto.verify(key, "vesqen.license.v1\n", bytes.copyOfRange(0, 61), bytes.copyOfRange(61, 125))) return null
        return LicenseClaims(
            purchaseId = LicenseCrypto.hex(bytes.copyOfRange(3, 15)),
            licenseId = LicenseCrypto.hex(bytes.copyOfRange(15, 27)),
            fingerprint = bytes.copyOfRange(27, 59),
            issuedDay = ((bytes[59].toInt() and 255) shl 8) or (bytes[60].toInt() and 255),
        )
    }

    fun verifyRevocations(text: String): SignedRevocations? = verifySignedRevocations(text, keys)

    fun matchesInstallation(claims: LicenseClaims, spki: ByteArray?): Boolean =
        spki != null && MessageDigest.isEqual(claims.fingerprint, LicenseCrypto.sha256(spki))
}
