package io.github.sumirenokai.vesqen.premium

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

internal fun testEcKey(): KeyPair = KeyPairGenerator.getInstance("EC").apply {
    initialize(ECGenParameterSpec("secp256r1"))
}.generateKeyPair()

internal class SoftwareInstallation(var pair: KeyPair? = null) : InstallationKey {
    override fun existingPublicKey(): ByteArray? = pair?.public?.encoded
    override fun getOrCreatePublicKey(): ByteArray = (pair ?: testEcKey().also { pair = it }).public.encoded
    override fun sign(message: ByteArray): ByteArray = Signature.getInstance("SHA256withECDSA").run {
        initSign(checkNotNull(pair).private)
        update(message)
        sign()
    }
}

internal class TestLicenseStore(var kept: KeptLicense? = null) : LicenseStore {
    var failWrite = false
    override fun read(): KeptLicense? = kept
    override fun write(license: KeptLicense) {
        if (failWrite) throw java.io.IOException("fixture")
        kept = license
    }
}

internal const val TestCode = "MPD7YR0CNMCSWWM4"
internal const val TestKeyId = 41

internal fun testLicense(signer: KeyPair, spki: ByteArray, purchase: Int = 1, license: Int = 2): String {
    val body = ByteArray(61)
    body[0] = 1
    body[1] = TestKeyId.toByte()
    body[2] = 1
    body.fill(purchase.toByte(), 3, 15)
    body.fill(license.toByte(), 15, 27)
    LicenseCrypto.sha256(spki).copyInto(body, 27)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(body + testSignature(signer, "vesqen.license.v1\n", body))
}

internal fun testSignature(signer: KeyPair, domain: String, body: ByteArray): ByteArray {
    val signature = Signature.getInstance("SHA256withECDSA").run {
        initSign(signer.private)
        update(domain.toByteArray(Charsets.UTF_8))
        update(body)
        sign()
    }
    return checkNotNull(LicenseCrypto.derToRaw(signature))
}
